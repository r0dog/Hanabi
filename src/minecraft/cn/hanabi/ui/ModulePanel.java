package cn.hanabi.ui;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ModuleManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

final class ModulePanel extends Gui {
    static final int WIDTH = 140, HEIGHT = 260, FIRST_ROW = 36, ROW = 22, CAPACITY = 10;
    final ClientModule.Category category;
    float x, y;
    private float slide;
    private boolean settled;
    private int offset;
    private final java.util.Map<ClientModule, Animation> enabled = new java.util.HashMap<>(), hover = new java.util.HashMap<>();
    private final long start = System.nanoTime();
    private final List<ClientModule> all = new ArrayList<>(), filtered = new ArrayList<>();

    ModulePanel(ClientModule.Category category, ModuleManager modules) {
        this.category = category;
        for (ClientModule module : modules.all())
            if (module.category == category)
                all.add(module);
    }

    static String label(ClientModule module) {
        return I18n.format("hanabi.module." + module.id);
    }

    void filter(String query) {
        filtered.clear();
        for (ClientModule module : all) {
            if ((label(module) + " " + module.id).toLowerCase(Locale.ROOT).contains(query))
                filtered.add(module);
        }
        offset = 0;
    }

    void scroll(int delta) {
        offset = Math.max(0, Math.min(Math.max(0, filtered.size() - CAPACITY), offset + delta));
    }
    boolean contains(float mx, float my) {
        return mx >= x && mx < x + WIDTH && my >= y + slide && my < y + slide + HEIGHT;
    }
    boolean header(float my) {
        return my < y + slide + FIRST_ROW;
    }

    ClientModule row(float my) {
        float local = my - y - slide - FIRST_ROW;
        if (local < 0 || local >= ROW * CAPACITY)
            return null;
        int index = offset + (int) (local / ROW);
        return index < filtered.size() ? filtered.get(index) : null;
    }

    void update(Minecraft mc) {
        if (settled)
            return;
        double t = (System.nanoTime() - start) * 1.e-6 - category.ordinal() * 35;
        slide = mc.getHanabi().animate()
                ? (float) (20 * Math.exp(-Math.max(0, t) / mc.getHanabi().animations().halfLife(60)))
                : 0;
    }

    void grab() {
        y += slide;
        slide = 0;
        settled = true;
    }

    void shadow() {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + slide, 0);
        HanabiUi.rounded(-2, -2, WIDTH + 4, HEIGHT + 4, 6, 0x78000000);
        GlStateManager.popMatrix();
    }

    void draw(Minecraft mc, int mx, int my, boolean blurred) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + slide, 0);
        int alpha = (int)Math.round(mc.getHanabi().clickGui().panelOpacity.get() * 2.55);
        if (!blurred) alpha += (255-alpha)/3;
        HanabiUi.rounded(0, 0, WIDTH, HEIGHT, 4, alpha << 24);
        ControlStyle.CLASSIC.label(mc, I18n.format(category.translationKey), 15, 19.5f, 13, -1, false);
        HanabiUi.icon(mc, category.ordinal(), 110, 12, 15);
        ClientModule over = contains(mx, my) ? row(my) : null;
        for (int i = 0; i < CAPACITY && offset + i < filtered.size(); i++) {
            ClientModule mod = filtered.get(offset + i);
            int line = 40 + i * ROW;
            float hot = hover.computeIfAbsent(mod, k -> new Animation(0)).toward(mc, over == mod ? 1 : 0, 36);
            int ink = ControlStyle.mix(0xffececed, -1, hot);
            if (hot > .002f) HanabiUi.rounded(7, line - 4, WIDTH - 14, 20, 4, Math.round(hot*24) << 24 | 0xffffff);
            float on = enabled.computeIfAbsent(mod, k -> new Animation(mod.isEnabled() ? 1 : 0)).toward(mc, mod.isEnabled() ? 1 : 0, 28);
            if (on > .01f) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(16, line+6, 0);
                GlStateManager.scale(on, on, 1);
                HanabiUi.icon(mc, 6, -4, -4, 8);
                GlStateManager.popMatrix();
            }
            ControlStyle.CLASSIC.label(mc, label(mod), 25, line + 6, 10, ink, false);
            if (!mod.settings().isEmpty())
                UiIcon.CHEVRON.draw(mc, 109, line + 1, 10, ink);
        }
        if (filtered.size() > CAPACITY) {
            int h = ROW * CAPACITY, thumb = h * CAPACITY / filtered.size(),
                bar = FIRST_ROW + (h - thumb) * offset / (filtered.size() - CAPACITY);
            drawRect(129, bar, 130, bar + thumb, 0xdfffffff);
        }
        GlStateManager.popMatrix();
    }
}
