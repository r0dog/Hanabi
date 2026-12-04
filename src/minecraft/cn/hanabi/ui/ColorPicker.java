package cn.hanabi.ui;

import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ColorSetting.Mode;
import cn.hanabi.module.ColorSetting.Paint;
import java.awt.Color;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;

final class ColorPicker implements SettingsPage {
    private final Minecraft mc;
    private final ColorSetting setting;
    private EditField hex;
    private int x, y, drag;
    private boolean second;
    private float hue, saturation, brightness;
    ColorPicker(Minecraft mc, ColorSetting setting) {
        this.mc = mc;
        this.setting = setting;
        load();
    }

    private int active() {
        return second ? setting.get().second : setting.get().first;
    }
    private void load() {
        int c = active();
        float[] hsv = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
        if (hsv[1] > 0)
            hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
        hex = new EditField(mc, ColorSetting.hex(c), 8);
    }
    private void color(int c) {
        Paint p = setting.get();
        setting.set(p.mode, second ? p.first : c, second ? c : p.second, p.glow, p.periodMs);
    }
    private static float unit(int value, int range) {
        return Math.max(0, Math.min(1, value / (float) range));
    }
    public void draw(GuiSpace space, int x, int y, int mx, int my) {
        this.x = x;
        this.y = y;
        Paint p = setting.get();
        for (Mode m : Mode.values()) {
            int l = x + 15 + m.ordinal() * 70;
            Gui.drawRect(l, y + 39, l + 68, y + 58, p.mode == m ? 0xff526573 : 0xff393939);
            HanabiUi.centered(mc, I18n.format("hanabi.color." + m.name().toLowerCase(Locale.ROOT)), l + 34, y + 44,
                    10, -1, false);
        }
        int hueColor = Color.HSBtoRGB(hue, 1, 1);
        HanabiUi.gradient(x + 16, y + 72, 156, 76, 0xffffffff, hueColor, 0xffffffff, hueColor);
        HanabiUi.gradient(x + 16, y + 72, 156, 76, 0, 0, 0xff000000, 0xff000000);
        for (int i = 0; i < 6; i++) {
            int a = Color.HSBtoRGB(i / 6f, 1, 1), b = Color.HSBtoRGB((i + 1) / 6f, 1, 1);
            int t = i * 76 / 6, next = (i + 1) * 76 / 6;
            HanabiUi.gradient(x + 180, y + 72 + t, 13, next - t, a, a, b, b);
        }
        int markerX = x + 16 + Math.round(saturation * 155), markerY = y + 72 + Math.round((1 - brightness) * 75);
        Gui.drawRect(markerX - 3, markerY - 1, markerX + 4, markerY + 2, 0xff252525);
        Gui.drawRect(markerX - 2, markerY, markerX + 3, markerY + 1, -1);
        int hy = y + 72 + Math.round(hue * 75);
        Gui.drawRect(x + 178, hy, x + 195, hy + 1, -1);
        for (int i = 0; i < (p.mode == Mode.GRADIENT ? 2 : 1); i++) {
            int top = y + 72 + 28 * i;
            Gui.drawRect(x + 200, top, x + 224, top + 24, second == (i == 1) ? -1 : 0xff595959);
            Gui.drawRect(x + 202, top + 2, x + 222, top + 22, 0xff444444);
            Gui.drawRect(x + 202, top + 2, x + 222, top + 22, i == 0 ? p.first : p.second);
        }
        HanabiUi.text(mc, I18n.format("hanabi.opacity"), x + 16, y + 158, 10, -1, false);
        Gui.drawRect(x + 84, y + 159, x + 224, y + 169, 0xff555555);
        HanabiUi.gradient(x + 84, y + 159, 140, 10, active() & 0xffffff, active() | 0xff000000, active() & 0xffffff,
                active() | 0xff000000);
        int ax = x + 84 + Math.round((active() >>> 24) * 139 / 255f);
        Gui.drawRect(ax, y + 157, ax + 1, y + 171, -1);
        HanabiUi.text(mc, "ARGB", x + 16, y + 185, 10, -1, false);
        Gui.drawRect(x + 84, y + 181, x + 224, y + 199, 0xff383838);
        hex.draw(space, x + 89, y + 185, 128, "AARRGGBB");
        HanabiUi.text(mc, I18n.format("hanabi.glow"), x + 16, y + 210, 10, -1, false);
        SettingsEditor.switchAt(x + 207, y + 210, p.glow ? 1 : 0);
        if (p.mode == Mode.RAINBOW) {
            HanabiUi.text(mc, I18n.format("hanabi.period", p.periodMs), x + 16, y + 238, 10, -1, false);
            SettingsEditor.track(x + 130, y + 244, 90, (p.periodMs - 500) / 9500f);
        }
        int n = 24;
        for (int i = 0; i < n; i++) {
            int left = 16 + 208 * i / n, right = 16 + 208 * (i + 1) / n;
            long now = System.currentTimeMillis();
            int a = p.sample(i / (float) n, now), b = p.sample((i + 1) / (float) n, now);
            HanabiUi.gradient(x + left, y + 261, right - left, 5, a, b, a, b);
        }
    }

    public void click(int mx, int my, int button) {
        if (button != 0)
            return;
        int dx = mx - x, dy = my - y;
        if (dx >= 84 && dx < 224 && dy >= 181 && dy < 199) {
            hex.click(mx, x + 89);
            return;
        }
        hex.focus(false);
        Paint p = setting.get();
        if (dx >= 15 && dx < 225 && dy >= 39 && dy < 58) {
            Mode mode = Mode.values()[(dx - 15) / 70];
            setting.set(mode, p.first, p.second, p.glow, p.periodMs);
            if (mode != Mode.GRADIENT)
                second = false;
            load();
        } else if (dx >= 200 && dx < 224 && dy >= 72 && dy < 124) {
            second = p.mode == Mode.GRADIENT && dy >= 100;
            load();
        } else if (dx >= 16 && dx <= 172 && dy >= 72 && dy <= 148)
            drag = 1;
        else if (dx >= 178 && dx < 195 && dy >= 72 && dy <= 148)
            drag = 2;
        else if (dx >= 84 && dx <= 224 && dy >= 157 && dy <= 172)
            drag = 3;
        else if (dx >= 196 && dx < 228 && dy >= 204 && dy < 227)
            setting.set(p.mode, p.first, p.second, !p.glow, p.periodMs);
        else if (p.mode == Mode.RAINBOW && dx >= 126 && dx <= 224 && dy >= 232 && dy < 255)
            drag = 4;
        move(mx, my);
        if (drag == 0)
            mc.getHanabi().config().save();
    }
    public void move(int mx, int my) {
        if (drag == 0)
            return;
        int dx = mx - x, dy = my - y, c = active();
        Paint p = setting.get();
        if (drag == 4) {
            int period = 500 + Math.round(unit(dx - 130, 90) * 95) * 100;
            if (period != p.periodMs)
                setting.set(p.mode, p.first, p.second, p.glow, period);
            return;
        }
        if (drag == 1) {
            saturation = unit(dx - 16, 155);
            brightness = 1 - unit(dy - 72, 75);
        }
        if (drag == 2)
            hue = unit(dy - 72, 75);
        int alpha = drag == 3 ? Math.round(unit(dx - 84, 139) * 255) : c >>> 24;
        int next = alpha << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xffffff;
        if (next != c) {
            color(next);
            hex = new EditField(mc, ColorSetting.hex(next), 8);
        }
    }
    public boolean key(char ch, int code) {
        if (!hex.key(ch, code))
            return false;
        String value = hex.text();
        if (value.matches("[0-9a-fA-F]{8}")) {
            color((int) Long.parseLong(value, 16));
            float[] hsv = Color.RGBtoHSB(active() >> 16 & 255, active() >> 8 & 255, active() & 255, null);
            hue = hsv[0];
            saturation = hsv[1];
            brightness = hsv[2];
        }
        return true;
    }
    public void release() {
        drag = 0;
        mc.getHanabi().config().save();
    }
}
