package cn.hanabi.module;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.util.Locale;

public final class ColorSetting extends Setting<ColorSetting.Paint> {
    public enum Mode { SOLID, GRADIENT, RAINBOW }

    public static final class Paint {
        public final Mode mode;
        public final int first, second;
        public final boolean glow;
        public final int periodMs;

        public Paint(Mode mode, int first, int second, boolean glow, int periodMs) {
            this.mode = mode;
            this.first = first;
            this.second = second;
            this.glow = glow;
            this.periodMs = Math.max(500, Math.min(10000, periodMs));
        }

        public int sample(float position, long millis) {
            if (mode == Mode.SOLID)
                return first;
            float t = Math.max(0, Math.min(1, position));
            if (mode == Mode.RAINBOW) {
                float hue = (millis % periodMs) / (float) periodMs + t * .24f;
                return (first & 0xff000000) | (Color.HSBtoRGB(hue, .76f, 1f) & 0xffffff);
            }
            int result = 0;
            for (int shift = 0; shift <= 24; shift += 8) {
                int a = (first >>> shift) & 255, b = (second >>> shift) & 255;
                result |= Math.round(a + (b - a) * t) << shift;
            }
            return result;
        }
    }

    public ColorSetting(String id, int initial) {
        super(id, new Paint(Mode.SOLID, initial, 0xff60caff, false, 3000));
    }

    public void set(Mode mode, int first, int second, boolean glow, int periodMs) {
        assign(new Paint(mode, first, second, glow, periodMs));
    }

    public static String hex(int color) {
        return String.format(Locale.ROOT, "%08X", color);
    }

    protected JsonElement json() {
        Paint p = get();
        JsonObject o = new JsonObject();
        o.addProperty("mode", p.mode.name());
        o.addProperty("first", hex(p.first));
        o.addProperty("second", hex(p.second));
        o.addProperty("glow", p.glow);
        o.addProperty("periodMs", p.periodMs);
        return o;
    }

    protected void read(JsonElement data) {
        if (!data.isJsonObject())
            return;
        JsonObject o = data.getAsJsonObject();
        Paint p = get();
        Mode mode = p.mode;
        if (o.has("mode") && o.get("mode").isJsonPrimitive()) {
            try {
                mode = Mode.valueOf(o.get("mode").getAsString());
            } catch (IllegalArgumentException ignored) {
            }
        }
        boolean glow = o.has("glow") && o.get("glow").isJsonPrimitive() && o.getAsJsonPrimitive("glow").isBoolean()
                ? o.get("glow").getAsBoolean()
                : p.glow;
        int period = o.has("periodMs") && o.get("periodMs").isJsonPrimitive()
                        && o.getAsJsonPrimitive("periodMs").isNumber()
                ? o.get("periodMs").getAsInt()
                : p.periodMs;
        set(mode, color(o.get("first"), p.first), color(o.get("second"), p.second), glow, period);
    }

    private static int color(JsonElement value, int fallback) {
        if (value == null || !value.isJsonPrimitive())
            return fallback;
        String hex = value.getAsString();
        return hex.matches("[0-9a-fA-F]{8}") ? (int) Long.parseLong(hex, 16) : fallback;
    }
}
