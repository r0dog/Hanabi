package cn.hanabi.ui;

import cn.hanabi.platform.Mouse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * One liquid glass menu page. The page is redrawn from scratch each frame and registers what can be
 * clicked while it draws, so a control's hit area is always exactly where it was painted.
 */
abstract class GlassPage {
    final Minecraft mc;
    GuiScreen host;
    private final List<float[]> zones = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private final Map<Object, Animation> motion = new HashMap<>();
    private float[] clip;

    GlassPage(Minecraft mc) { this.mc = mc; }

    abstract void paint();
    void opened() {}
    void closed() {}
    void tick() {}
    void wheel(double steps) {}
    /** Returns true when the key was used. */
    boolean key(char ch, int code) { return false; }
    /** A left click; action is what was registered under the pointer, or null. */
    void pressed(Runnable action) {
        if (action != null) action.run();
        else if (mc.theWorld == null) GlassBackground.poke(mc);
    }

    final void frame() {
        // Over the menu background, or over the game with the world held back a little.
        if (mc.theWorld == null) GlassBackground.draw(mc, host.width, host.height);
        else net.minecraft.client.gui.Gui.drawRect(0, 0, host.width, host.height, 0x59090b10);
        LiquidGlass.capture();
        Glass.begin(mc);
        try {
            zones.clear();
            actions.clear();
            paint();
        } finally {
            if (clip != null) endClip();
            Glass.end();
        }
    }

    final void click(int button) {
        if (button != 0) return;
        Glass.event(mc);
        Runnable action = null;
        for (int i = zones.size() - 1; i >= 0 && action == null; i--) {
            float[] z = zones.get(i);
            if (Glass.mx >= z[0] && Glass.mx < z[2] && Glass.my >= z[1] && Glass.my < z[3]) action = actions.get(i);
        }
        pressed(action);
    }

    // ---------- helpers for painting ----------

    final void hit(float x, float y, float w, float h, Runnable action) {
        float l = x, t = y, r = x + w, b = y + h;
        if (clip != null) { l = Math.max(l, clip[0]); t = Math.max(t, clip[1]); r = Math.min(r, clip[0] + clip[2]); b = Math.min(b, clip[1] + clip[3]); }
        if (r <= l || b <= t) return;
        zones.add(new float[]{l, t, r, b});
        actions.add(action);
    }

    final boolean hot(float x, float y, float w, float h) {
        if (clip != null && !Glass.over(clip[0], clip[1], clip[2], clip[3])) return false;
        return Glass.over(x, y, w, h);
    }

    final float ease(Object key, float target, float halfLife) {
        return motion.computeIfAbsent(key, k -> new Animation(target)).toward(mc, target, halfLife);
    }

    final void beginClip(float x, float y, float w, float h) {
        clip = new float[]{x, y, w, h};
        Glass.clip(x, y, w, h);
    }

    final void endClip() {
        Glass.unclip();
        clip = null;
    }

    /** How strongly a lens lights up: eased hover or keyboard focus, held back a little while pressed. */
    final float glow(Object key, boolean on, float x, float y, float w, float h) {
        float g = ease(key, on ? 1 : 0, 24);
        return on && Mouse.isButtonDown(0) && Glass.over(x, y, w, h) ? g * .45f : g;
    }

    /** A pill button 50 high. Returns its width. */
    final float button(Object key, float x, float y, String label, boolean light, boolean enabled, Runnable action) {
        int weight = light ? Glass.MEDIUM : Glass.REGULAR;
        float w = Glass.width(mc, label, 15, weight) + 52, opacity = ease("opacity " + key, enabled ? 1 : .4f, 40);
        float g = glow(key, enabled && hot(x, y, w, 50), x, y, w, 50);
        if (light) LiquidGlass.lightLens(x, y, w, 50, 25, opacity, g);
        else LiquidGlass.lens(x, y, w, 50, 25, opacity, g, .3f);
        Glass.centered(mc, label, x + w * .5f, y + 25, 15, Glass.alpha(light ? Glass.DARK : Glass.INK, opacity), weight);
        if (enabled) hit(x, y, w, 50, action);
        return w;
    }

    /** A round icon button 46 across. */
    final void round(Object key, float x, float y, int icon, Runnable action) {
        boolean over = hot(x, y, 46, 46);
        float g = glow(key, over, x, y, 46, 46);
        LiquidGlass.lens(x, y, 46, 46, 23, 1, g, .3f);
        Glass.icon(mc, icon, x + 13, y + 13, 20, ControlStyle.mix(Glass.MUTED, Glass.INK, g));
        hit(x, y, 46, 46, action);
    }
}
