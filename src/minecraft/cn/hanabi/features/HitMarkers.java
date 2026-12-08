package cn.hanabi.features;

import cn.hanabi.module.Setting;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumParticleTypes;

public final class HitMarkers {
    private final Feature feature;
    private final Setting.Slider range;
    private final Map<EntityLivingBase, Attack> pending = new HashMap<>();
    private final ArrayDeque<Marker> visible = new ArrayDeque<>();

    private static final class Attack {
        float health;
        int tick;
        Attack(float health, int tick) { this.health = health; this.tick = tick; }
    }

    private static final class Marker {
        final String text;
        final long start = Minecraft.getSystemTime();
        Marker(String text) { this.text = text; }
    }

    HitMarkers(Feature feature) {
        this.feature = feature;
        range = feature.slider("radius", 4, 64, 32);
    }

    public void attack(Minecraft mc, EntityLivingBase target) {
        if (!feature.isEnabled() || mc.thePlayer.getDistanceSqToEntity(target) > range.get() * range.get()) return;
        // A second click can arrive after the health update but before the next client tick.
        observe(mc, target, pending.remove(target));
        pending.put(target, new Attack(target.getHealth(), mc.thePlayer.ticksExisted));
    }

    void clear() { pending.clear(); visible.clear(); }

    void tick(Minecraft mc) {
        if (!feature.isEnabled()) { clear(); return; }
        Iterator<Map.Entry<EntityLivingBase, Attack>> it = pending.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<EntityLivingBase, Attack> entry = it.next();
            if (observe(mc, entry.getKey(), entry.getValue()) || entry.getKey().isDead) it.remove();
        }
        while (!visible.isEmpty() && Minecraft.getSystemTime() - visible.peekLast().start >= 650) visible.removeLast();
    }

    private boolean observe(Minecraft mc, EntityLivingBase target, Attack attack) {
        if (attack == null || target.worldObj != mc.theWorld || mc.thePlayer.ticksExisted - attack.tick > 10) return true;
        float health = target.getHealth();
        float lost = attack.health - health;
        attack.health = health;
        if (lost <= 0) return false;
        String amount = lost == (int) lost ? Integer.toString((int) lost) : String.format(Locale.ROOT, "%.1f", lost);
        String label = feature.using("hit_caption") ? I18n.format("hanabi.hit.caption", amount) : "−" + amount;
        if (visible.size() == 4) visible.removeLast();
        visible.addFirst(new Marker(label));
        EnumParticleTypes type = feature.using("critical") ? EnumParticleTypes.CRIT
                : feature.using("magic") ? EnumParticleTypes.CRIT_MAGIC : feature.using("heart") ? EnumParticleTypes.HEART : null;
        if (type != null) mc.effectRenderer.emitParticleAtEntity(target, type);
        return true;
    }

    void draw(Minecraft mc, ScaledResolution res) {
        if (!feature.isEnabled() || visible.isEmpty() || mc.gameSettings.hideGUI) return;
        int x = res.getScaledWidth() / 2, y = res.getScaledHeight() / 2, row = 0;
        long now = Minecraft.getSystemTime();
        for (Marker marker : visible) {
            float age = Math.min(1f, (now - marker.start) / 650f);
            int alpha = Math.round(255 * Math.min(1f, (1f - age) * 2));
            if (alpha < 5) continue;
            int color = alpha << 24 | 0xffdcac;
            if (feature.using("hit_cross") && row == 0) {
                int gap = 3 + Math.round(2 * age);
                for (int d = gap; d < gap + 4; d++) {
                    for (int dx = -1; dx <= 1; dx += 2) for (int dy = -1; dy <= 1; dy += 2)
                        Gui.drawRect(x + dx*d, y + dy*d, x + dx*d + 1, y + dy*d + 1, color);
                }
            }
            int top = y - 17 - row++ * 10 - Math.round(age * 8);
            if (cn.hanabi.ui.GlassHud.active(mc)) cn.hanabi.ui.GlassHud.label(mc, marker.text, x, top + 4, 13, color);
            else mc.fontRendererObj.drawStringWithShadow(marker.text, x - mc.fontRendererObj.getStringWidth(marker.text) / 2f, top, color);
        }
    }
}
