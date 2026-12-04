package cn.hanabi.module;

import net.minecraft.client.Minecraft;

/** Offsets are expressed in GUI pixels at the vanilla font size. */
public final class TextShadows extends ClientModule {
    private final Setting.Mode mode = setting(new Setting.Mode("shadow_mode", "soft", "soft", "offset", "outline", "none"));
    private final ColorSetting ink = setting(new ColorSetting("shadow_ink", 0x99000000));
    private final Setting.Slider size = setting(new Setting.Slider("shadow_size", .25, 3, .25, 1));
    private static final float[] SOFT_X = {.38f, .85f}, SOFT_Y = {.45f, .95f};
    private static final float[] OFFSET = {1};
    private static final float[] OUTLINE_X = {-1, 1, 0, 0}, OUTLINE_Y = {0, 0, -1, 1};

    public TextShadows() { super("text_shadows", Category.RENDER, true); }

    public static TextShadows current() {
        Minecraft mc = Minecraft.getMinecraft();
        TextShadows s = mc == null || mc.getHanabi() == null ? null : mc.getHanabi().shadows;
        return s != null && s.isEnabled() ? s : null;
    }

    public int passes() {
        switch (mode.get()) {
            case "soft": return 2;
            case "outline": return 4;
            case "offset": return 1;
            default: return 0;
        }
    }

    public float x(int pass, float scale) { return offsets(true)[pass] * size.get().floatValue() * scale; }
    public float y(int pass, float scale) { return offsets(false)[pass] * size.get().floatValue() * scale; }

    private float[] offsets(boolean horizontal) {
        switch (mode.get()) {
            case "soft": return horizontal ? SOFT_X : SOFT_Y;
            case "outline": return horizontal ? OUTLINE_X : OUTLINE_Y;
            default: return OFFSET;
        }
    }

    public int color(int textAlpha, int pass, long now) {
        int rgb = ink.get().sample(pass / (float)Math.max(1, passes() - 1), now);
        float weight = mode.get().equals("soft") ? (pass == 0 ? .56f : .32f) : 1;
        int alpha = Math.round(textAlpha * ((rgb >>> 24) / 255f) * weight);
        return (rgb & 0xffffff) | alpha << 24;
    }
}
