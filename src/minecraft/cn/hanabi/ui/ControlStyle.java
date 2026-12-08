package cn.hanabi.ui;

import cn.hanabi.module.ColorSetting;
import net.minecraft.client.Minecraft;
import cn.hanabi.font.harfbuzz.HarfBuzzFontRenderer;

enum ControlStyle {
    CLASSIC(0xffe8dfcf, 0xe927282a, 0xff555557, 5),
    AZURE(0xff168cdb, 0xff172333, 0xff344152, 0),
    /** Flat controls for the inside of a liquid glass card. */
    GLASS(0xff9ac9ef, 0x47000000, 0x1cffffff, 8);

    final int accent, well, outline, radius;
    ControlStyle(int accent, int well, int outline, int radius) {
        this.accent = accent;
        this.well = well;
        this.outline = outline;
        this.radius = radius;
    }
    static ControlStyle of(Minecraft mc) {
        return mc.getHanabi().clickGui().glass() ? GLASS : mc.getHanabi().clickGui().azure() ? AZURE : CLASSIC;
    }
    HarfBuzzFontRenderer font(Minecraft mc) {
        return this == GLASS ? Glass.face(mc) : this == AZURE ? mc.getAzureFont() : mc.getHarfBuzzFontRenderer();
    }
    /** centerY is shared with the icon, caret or control in the same row. */
    void label(Minecraft mc, String value, float x, float centerY, float size, int color, boolean center) {
        label(mc, value, x, centerY, size, color, center, false);
    }
    void label(Minecraft mc, String value, float x, float centerY, float size, int color, boolean center, boolean shadow) {
        HarfBuzzFontRenderer f = font(mc);
        if (f.isAvailable()) {
            f.drawString(value, center ? x - f.getStringWidth(value, size) / 2 : x, centerY - f.getInkCenter(value, size), size, color, shadow);
        } else {
            mc.fontRendererObj.drawString(value, center ? x - mc.fontRendererObj.getStringWidth(value) / 2f : x, centerY - (mc.fontRendererObj.FONT_HEIGHT - 1) / 2f, color, shadow);
        }
    }

    float width(Minecraft mc, String value, float size) {
        HarfBuzzFontRenderer f = font(mc);
        return f.isAvailable() ? f.getStringWidth(value, size) : mc.fontRendererObj.getStringWidth(value);
    }

    void fittedLabel(Minecraft mc, String value, float x, float centerY, float size, int available, int color) {
        fittedLabel(mc, value, x, centerY, size, available, color, false);
    }
    void fittedLabel(Minecraft mc, String value, float x, float centerY, float size, int available, int color, boolean shadow) {
        if (width(mc, value, size) > available) {
            int room = Math.max(0, (int)(available - width(mc, "…", size)));
            HarfBuzzFontRenderer f = font(mc);
            value = (f.isAvailable() ? f.trimToWidth(value, room, size, false) :
                    mc.fontRendererObj.trimStringToWidth(value, room)) + "…";
        }
        label(mc, value, x, centerY, size, color, false, shadow);
    }

    void field(Minecraft mc, int x, int y, int w, int h, float hover, float focus) {
        if (this == AZURE) {
            float active = Math.max(.28f*hover, focus);
            AzurePage.Skin.VALUE_MENU.draw(mc, x, y, w, h);
            if (active > 0) HanabiUi.rounded(x, y, w, h, 0, mix(0x00205b87, 0xd0205b87, active));
            return;
        }
        UiShape.box(x, y, w, h, radius, well, mix(outline, accent, Math.max(.35f*hover, focus)), .85f);
    }

    void chevron(float x, float y, float angle) {
        UiIcon.CHEVRON.draw(Minecraft.getMinecraft(), x - 5, y - 5, 10,
                this == AZURE ? 0xffbdcedd : accent, angle);
    }

    void toggle(Minecraft mc, int x, int y, float value, float hover) {
        if (this == AZURE) {
            AzurePage.Skin.VALUE_BOOLEAN_FALSE.draw(mc, x + 6, y, 12, 12);
            AzurePage.Skin.VALUE_BOOLEAN_TRUE.draw(mc, x + 6, y, 12, 12, value);
        } else {
            UiShape.box(x, y, 22, 11, 5.5f, mix(0xff393a3e, 0xff807a70, value),
                    mix(outline, accent, .25f * hover + .45f * value), .8f);
            HanabiUi.rounded(x + 2 + 11 * value, y + 2, 7, 7, 3.5f, mix(0xffbcbabd, 0xfffffcf4, value));
        }
    }

    void track(float x, float y, float width, float position, float hover) {
        float dx = width * position;
        if (this == AZURE) {
            HanabiUi.rounded(x, y-1, width, 2, 0, 0xff404040);
            HanabiUi.rounded(x, y-1, dx, 2, 0, accent);
            HanabiUi.rounded(x+dx-2.5f, y-2.5f, 5, 5, 0, accent);
            return;
        }
        HanabiUi.rounded(x, y - 1.3f, width, 2.6f, 1.3f, outline);
        HanabiUi.rounded(x, y - 1.3f, dx, 2.6f, 1.3f, accent);
        float r = 2.8f + .8f * hover;
        UiShape.box(x + dx - r, y - r, r * 2, r * 2, r, 0xfffaf9f8, accent, .65f);
    }

    void preview(float x, float y, float w, float h, ColorSetting.Paint p, float hover) {
        int phase = Math.round((System.currentTimeMillis() % p.periodMs) * 255f / p.periodMs);
        int end = p.mode == ColorSetting.Mode.RAINBOW ? phase << 16
                : p.mode == ColorSetting.Mode.GRADIENT ? p.second : p.first;
        UiShape.draw(x, y, w, h, Math.min(radius, 4), p.first, end, mix(outline, accent, hover), this == AZURE ? 0 : .8f,
                p.mode == ColorSetting.Mode.RAINBOW ? UiShape.RAINBOW : UiShape.CHECKER);
    }

    static int mix(int from, int to, float t) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            result |= Math.round(a + (b - a) * t) << shift;
        }
        return result;
    }
}
