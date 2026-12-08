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
    /** For each zone, whether its action waits for the press to be let go on it. */
    private final List<Boolean> waits = new ArrayList<>();
    private final Map<Object, Animation> motion = new HashMap<>();
    private final Map<Object, GlassTouch> touches = new HashMap<>();
    private float[] clip;
    private boolean armed;
    private float armedX, armedY;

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
            waits.clear();
            paint();
        } finally {
            if (clip != null) endClip();
            Glass.end();
        }
    }

    final void click(int button) {
        if (button != 0) return;
        Glass.event(mc);
        int at = zone(Glass.mx, Glass.my);
        if (at >= 0 && waits.get(at)) {
            // a glass button acts when the press is let go on it
            armed = true;
            armedX = Glass.mx;
            armedY = Glass.my;
            return;
        }
        pressed(at < 0 ? null : actions.get(at));
    }

    final void release(int button) {
        if (button != 0 || !armed) return;
        armed = false;
        Glass.event(mc);
        int at = zone(Glass.mx, Glass.my);
        if (at >= 0 && waits.get(at) && at == zone(armedX, armedY)) pressed(actions.get(at));
    }

    /** The topmost zone at a point, or -1. */
    private int zone(float x, float y) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            float[] z = zones.get(i);
            if (x >= z[0] && x < z[2] && y >= z[1] && y < z[3]) return i;
        }
        return -1;
    }

    // ---------- helpers for painting ----------

    /** Registers what a press on this area does, at once. */
    final void hit(float x, float y, float w, float h, Runnable action) {
        zone(x, y, w, h, action, false);
    }

    /** Registers what a glass button does: its action waits until the press is let go on it. */
    final void tap(float x, float y, float w, float h, Runnable action) {
        zone(x, y, w, h, action, true);
    }

    private void zone(float x, float y, float w, float h, Runnable action, boolean wait) {
        float l = x, t = y, r = x + w, b = y + h;
        if (clip != null) { l = Math.max(l, clip[0]); t = Math.max(t, clip[1]); r = Math.min(r, clip[0] + clip[2]); b = Math.min(b, clip[1] + clip[3]); }
        if (r <= l || b <= t) return;
        zones.add(new float[]{l, t, r, b});
        actions.add(action);
        waits.add(wait);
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

    /** The motion of a glass button that rests at x, y, w, h; over is whether the pointer or the keyboard's focus is on it. */
    final GlassTouch touch(Object key, float x, float y, float w, float h, boolean over) {
        return touches.computeIfAbsent(key, k -> new GlassTouch()).at(x, y, w, h, over, true);
    }

    /** A pill button 50 high. Returns its width. */
    final float button(Object key, float x, float y, String label, boolean light, boolean enabled, Runnable action) {
        int weight = light ? Glass.MEDIUM : Glass.REGULAR;
        float w = Glass.width(mc, label, 15, weight) + 52, opacity = ease("opacity " + key, enabled ? 1 : .4f, 40);
        GlassTouch t = touch(key, x, y, w, 50, enabled && hot(x, y, w, 50));
        if (light) t.lightLens(25, opacity);
        else t.lens(25, opacity, 0, .3f);
        t.push();
        Glass.centered(mc, label, x + w * .5f, y + 25, 15, Glass.alpha(light ? Glass.DARK : Glass.INK, opacity), weight);
        t.pop();
        if (enabled) tap(x, y, w, 50, action);
        return w;
    }

    /** A round icon button 46 across. */
    final void round(Object key, float x, float y, int icon, Runnable action) {
        boolean over = hot(x, y, 46, 46);
        GlassTouch t = touch(key, x, y, 46, 46, over);
        t.lens(23, 1, 0, .3f);
        t.push();
        Glass.icon(mc, icon, x + 13, y + 13, 20, ControlStyle.mix(Glass.MUTED, Glass.INK, ease(key, over ? 1 : 0, 24)));
        t.pop();
        tap(x, y, 46, 46, action);
    }
}
