package cn.hanabi.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.font.harfbuzz.HarfBuzzFontRenderer;
import net.minecraft.client.gui.ScaledResolution;

public final class FpsDisplay extends ClientModule {
    private final Setting.Mode position = setting("layout", new Setting.Mode("position", "left", "left", "right"));
    private final Setting.Slider margin = setting("layout", new Setting.Slider("margin", 0, 32, 5));
    private final Setting.Option showLabel = setting("text", new Setting.Option("show_label", true));
    private final Setting.Text label = setting("text", new Setting.Text("label", "FPS", 32), showLabel::get);
    private final ColorSetting color = setting("text", new ColorSetting("color", 0xffffffff));

    public FpsDisplay() {
        super("fps", Category.RENDER, false);
    }

    public boolean onRight() {
        return position.get().equals("right");
    }

    @Override
    protected void renderHud(Minecraft mc) {
        String text = Integer.toString(Minecraft.getDebugFPS());
        if (showLabel.get() && !label.get().isEmpty())
            text += " " + label.get();
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        int y = margin.get().intValue();
        float width = font.isAvailable() ? font.getStringWidth(text, 11) : mc.fontRendererObj.getStringWidth(text);
        int rightY = onRight() ? mc.getHanabi().hud.rightFpsY(y) : -1;
        float x = y;
        if (rightY >= 0) {
            x = new ScaledResolution(mc).getScaledWidth() - y - width;
            y = rightY;
        } else if (mc.getHanabi().hud.isEnabled()) {
            x = Math.max(x, mc.getHanabi().hud.brandRight() + 6);
            y = font.isAvailable() ? Math.round(15 - font.getInkCenter(text, 11)) : 11;
        }
        mc.getHanabi().hud.reserveLowerCorner(x, y, width, 13);
        ColorSetting.Paint paint = color.get();
        long now = System.currentTimeMillis();
        if (font.isAvailable()) {
            font.drawTinted(text, x, y, 11, t -> paint.sample((float) t, now), paint.glow);
            return;
        }
        // Keep shaping intact (including ligatures and bidi): clip the shaped run into color bands.
        int bands =
                paint.mode == ColorSetting.Mode.SOLID ? 1 : Math.max(1, Math.min(24, (int) Math.ceil(width / 4)));
        ScaledResolution res = new ScaledResolution(mc);
        double scale = mc.displayWidth / res.getScaledWidth_double();
        if (bands > 1)
            org.lwjgl.opengl.GL11.glPushAttrib(org.lwjgl.opengl.GL11.GL_SCISSOR_BIT);
        try {
            for (int i = 0; i < bands; i++) {
                int tint = paint.sample(bands == 1 ? 0 : i / (float) (bands - 1), now);
                if ((tint >>> 24) < 4)
                    continue;
                if (bands > 1) {
                    int left = i == 0 ? 0 : Math.round((float) ((x + width * i / bands) * scale));
                    int right = i == bands - 1 ? mc.displayWidth
                                               : Math.round((float) ((x + width * (i + 1) / bands) * scale));
                    org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
                    org.lwjgl.opengl.GL11.glScissor(left, 0, Math.max(0, right - left), mc.displayHeight);
                }
                if (paint.glow) {
                    int halo = ((tint >>> 24) / 7 << 24) | (tint & 0xffffff);
                    if ((halo >>> 24) >= 4)
                        for (int j = 0; j < 8; j++) {
                            double a = j * Math.PI / 4;
                            mc.fontRendererObj.drawString(text, x + (float) Math.cos(a) * 1.4f,
                                    y + (float) Math.sin(a) * 1.4f, halo, false);
                        }
                }
                mc.fontRendererObj.drawString(text, x, y, tint, false);
            }
        } finally {
            if (bands > 1)
                org.lwjgl.opengl.GL11.glPopAttrib();
        }
    }
}
