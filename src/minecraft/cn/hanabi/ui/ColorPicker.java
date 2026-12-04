package cn.hanabi.ui;

import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ColorSetting.Mode;
import cn.hanabi.module.ColorSetting.Paint;
import java.awt.Color;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

final class ColorPicker implements SettingsPage {
    private static final int FIELD = 1, HUE = 2, ALPHA = 3, PERIOD = 4;
    private static final Mode[] MODES = Mode.values();
    private final Minecraft mc;
    private final ColorSetting setting;
    private final Runnable transition;
    private final EditField hex;
    private final Animation tab, glow, swatch = new Animation(0);
    private final Animation[] hovers = {new Animation(0), new Animation(0), new Animation(0)};
    private int x, y, drag, width = 208;
    private int right() { return x + 16 + width; }
    private int paletteWidth() { return width - 52; }
    private boolean second;
    private float hue, saturation, brightness;

    ColorPicker(Minecraft mc, ColorSetting setting, Runnable transition) {
        this.mc = mc;
        this.setting = setting;
        this.transition = transition;
        tab = new Animation(setting.get().mode.ordinal());
        glow = new Animation(setting.get().glow ? 1 : 0);
        hex = new EditField(mc, "", 8);
        load();
    }

    private int active() { return second ? setting.get().second : setting.get().first; }
    private void updateHsv(int c) {
        float[] hsv = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
        if (hsv[1] > 0) hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
    }
    private void load() { updateHsv(active()); hex.replace(ColorSetting.hex(active())); }
    private void color(int c) {
        Paint p = setting.get();
        setting.set(p.mode, second ? p.first : c, second ? c : p.second, p.glow, p.periodMs);
    }
    private static float unit(int value, int range) { return Math.max(0, Math.min(1, value / (float)range)); }

    public void draw(GuiSpace space, int x, int y, int width, int mx, int my) {
        this.width = width;
        this.x = x;
        this.y = y;
        ControlStyle style = ControlStyle.of(mc);
        Paint p = setting.get();
        int dx = mx-x, dy = my-y;
        drawTabs(style, dx, dy);
        if (p.mode == Mode.RAINBOW) {
            style.preview(x+16, y+70, width, 78, p, 0);
            if (style == ControlStyle.CLASSIC) {
                HanabiUi.rounded(x+22, y+126, 69, 16, 5, 0xa0252329);
                style.label(mc, I18n.format("hanabi.live_color"), x+56, y+134, 9, -1, true);
            }
        } else {
            drawPalette(style, p);
        }
        style.label(mc, I18n.format("hanabi.opacity"), x+16, y+164, 10, -1, false);
        int rgb = active() & 0xffffff;
        boolean flat = style == ControlStyle.AZURE;
        UiShape.draw(x+84, y+159, width-68, 10, flat ? 0 : 5, rgb, rgb|0xff000000, style.outline, flat ? 0 : .7f, UiShape.CHECKER);
        float ax = x + 88 + (active() >>> 24) * (width-76) / 255f;
        UiShape.box(ax-1.5f, y+157, 3, 14, flat ? 0 : 1.5f, 0xffeae9e8, 0xff36363b, flat ? 0 : .6f);

        if (p.mode == Mode.RAINBOW) {
            style.label(mc, I18n.format("hanabi.current_color"), x+16, y+189.5f, 10, -1, false);
            int sampled = p.sample(0, System.currentTimeMillis());
            UiShape.box(x+85, y+184, 12, 12, flat ? 0 : 6, sampled | 0xff000000, 0x66ffffff, flat ? 0 : .7f);
            style.label(mc, ColorSetting.hex(sampled), x+103, y+190, 10, 0xffdadde1, false);
        } else {
            style.label(mc, "ARGB", x+16, y+185, 10, -1, false);
            hex.draw(space, x+84, y+179, width-68, 21, "AARRGGBB", mx, my);
        }
        style.label(mc, I18n.format("hanabi.glow"), x+16, y+215, 10, -1, false);
        style.toggle(mc, right()-22, y+209, glow.toward(mc, p.glow ? 1 : 0, 32),
                dx >= width-12 && dx < width+20 && dy >= 204 && dy < 227 ? 1 : 0);
        if (p.mode == Mode.RAINBOW) {
            style.label(mc, I18n.format("hanabi.period", p.periodMs), x+16, y+243, 10, -1, false);
            style.track(flat ? x+18 : x+130, flat ? y+257 : y+243, flat ? width-4 : 90, (p.periodMs-500)/9500f, drag == PERIOD ? 1 : 0);
        }
        if (!flat) style.preview(x+16, y+258, width, 9, p, 0);
    }

    private void drawTabs(ControlStyle style, int mx, int my) {
        boolean flat = style == ControlStyle.AZURE;
        float selected = tab.toward(mc, setting.get().mode.ordinal(), 36);
        float segment = (width + 2) / 3f;
        if (flat) {
            AzurePage.Skin.NAVIBAR_NO.draw(mc, x+15, y+39, width+2, 23);
            net.minecraft.client.renderer.GlStateManager.pushMatrix();
            net.minecraft.client.renderer.GlStateManager.translate(segment*selected, 0, 0);
            AzurePage.Skin.NAVIBAR_YES.draw(mc, x+15, y+39, Math.round(segment), 23);
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        } else {
            UiShape.box(x+15, y+39, 210, 23, 7, style.well, style.outline, .7f);
            HanabiUi.rounded(x+17+selected*69, y+41, 68, 19, 5, 0xffded6c7);
        }
        for (Mode mode : MODES) {
            int i = mode.ordinal();
            float hot = hovers[i].toward(mc, mx >= 15+i*segment && mx < 15+(i+1)*segment && my >= 39 && my < 62 ? 1 : 0, 30);
            float weight = Math.max(0, 1-Math.abs(i-selected));
            String label = I18n.format("hanabi.color." + mode.name().toLowerCase(Locale.ROOT));
            style.label(mc, label, flat ? x+15+(i+.5f)*segment : x+51+i*69, y+50.5f, 10, ControlStyle.mix(ControlStyle.mix(0xffb4b6bc, -1, hot*.65f), flat ? -1 : 0xff242426, weight), true);
        }
    }

    private void drawPalette(ControlStyle style, Paint p) {
        int color = Color.HSBtoRGB(hue, 1, 1);
        boolean flat = style == ControlStyle.AZURE;
        UiShape.draw(x+16, y+72, paletteWidth(), 76, flat ? 0 : 4, color, color, 0x88898a8e, flat ? 0 : .7f, UiShape.SATURATION);
        float cx = x+19 + saturation*(paletteWidth()-6), cy = y+75 + (1-brightness)*70;
        UiShape.box(cx-3.7f, cy-3.7f, 7.4f, 7.4f, flat ? 0 : 4, 0, 0xbf16161a, 2);
        UiShape.box(cx-3.2f, cy-3.2f, 6.4f, 6.4f, flat ? 0 : 4, 0, -1, 1.15f);
        UiShape.draw(right()-44, y+72, 13, 76, flat ? 0 : 5, -1, -1, style.outline, flat ? 0 : .7f, UiShape.HUE);
        float hy = y+74 + hue*72;
        UiShape.box(right()-46, hy-2, 17, 4, flat ? 0 : 2, flat ? -1 : color, -1, flat ? 0 : 1);
        float selected = swatch.toward(mc, second ? 1 : 0, 30);
        for (int i = 0; i < (p.mode == Mode.GRADIENT ? 2 : 1); i++) {
            int c = i == 0 ? p.first : p.second;
            UiShape.draw(right()-24, y+72+i*28, 24, 24, style.radius, c, c,
                    ControlStyle.mix(style.outline, style.accent, 1-Math.abs(i-selected)), flat ? 0 : 1.6f, UiShape.CHECKER);
            if (flat && p.mode == Mode.GRADIENT)
                HanabiUi.rounded(right()-24, y+97+i*28, 24 * (1-Math.abs(i-selected)), 2, 0, style.accent);
        }
    }

    public int bodyHeight() { return setting.get().mode == Mode.RAINBOW ? 227 : 191; }
    public boolean focused() { return hex.focused(); }
    public void blur() { finishHex(); }
    public void click(int mx, int my, int button) {
        if (button != 0) return;
        int dx = mx-x, dy = my-y;
        Paint p = setting.get();
        if (p.mode != Mode.RAINBOW && dx >= 84 && dx < 16+width && dy >= 179 && dy < 200) {
            hex.click(mx, x+84);
            return;
        }
        finishHex();
        if (dx >= 15 && dx < 17+width && dy >= 39 && dy < 62) {
            Mode mode = MODES[(dx-15)*3/(width+2)];
            if (mode != p.mode) {
                transition.run();
                setting.set(mode, p.first, p.second, p.glow, p.periodMs);
                if (mode != Mode.GRADIENT) second = false;
                load();
            }
        } else if (p.mode == Mode.GRADIENT && dx >= width-8 && dx < width+16 &&
                ((dy >= 72 && dy < 96) || (dy >= 100 && dy < 124))) {
            second = dy >= 100;
            load();
        } else if (p.mode != Mode.RAINBOW && dx >= 16 && dx <= 16+paletteWidth() && dy >= 72 && dy <= 148) drag = FIELD;
        else if (p.mode != Mode.RAINBOW && dx >= width-30 && dx < width-13 && dy >= 72 && dy <= 148) drag = HUE;
        else if (dx >= 84 && dx <= width+16 && dy >= 157 && dy <= 172) drag = ALPHA;
        else if (dx >= width-12 && dx < width+20 && dy >= 204 && dy < 227)
            setting.set(p.mode, p.first, p.second, !p.glow, p.periodMs);
        else if (p.mode == Mode.RAINBOW && (ControlStyle.of(mc) == ControlStyle.AZURE
                ? dx >= 16 && dx <= width+16 && dy >= 248 && dy < 266
                : dx >= 126 && dx <= 224 && dy >= 232 && dy < 255)) drag = PERIOD;
        move(mx, my);
        if (drag == 0) mc.getHanabi().config().save();
    }

    public void move(int mx, int my) {
        if (drag == 0) return;
        int c = active(), dx = mx-x, dy = my-y;
        Paint p = setting.get();
        if (drag == PERIOD) {
            int period = 500 + Math.round((ControlStyle.of(mc) == ControlStyle.AZURE ? unit(dx-18, width-4) : unit(dx-130, 90))*95)*100;
            if (period != p.periodMs) setting.set(p.mode, p.first, p.second, p.glow, period);
            return;
        }
        if (drag == FIELD) {
            saturation = unit(dx-19, paletteWidth()-6);
            brightness = 1-unit(dy-75, 70);
        }
        if (drag == HUE) hue = unit(dy-74, 72);
        int next = drag == ALPHA ? Math.round(unit(dx-88, width-76)*255) << 24 | (c & 0xffffff)
                : (c & 0xff000000) | (Color.HSBtoRGB(hue, saturation, brightness) & 0xffffff);
        if (next != c) {
            color(next);
            hex.replace(ColorSetting.hex(next));
        }
    }
    private void finishHex() {
        if (hex.focused()) {
            hex.focus(false);
            hex.replace(ColorSetting.hex(active()));
        }
    }
    public boolean key(char ch, int code) {
        if (hex.focused() && code == 28) { finishHex(); return true; }
        if (!hex.key(ch, code)) return false;
        if (hex.text().matches("[0-9a-fA-F]{8}")) {
            color((int)Long.parseLong(hex.text(), 16));
            updateHsv(active());
        }
        return true;
    }
    public void release() { drag = 0; mc.getHanabi().config().save(); }
}
