package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.font.harfbuzz.HarfBuzzFontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

final class HanabiUi {
    private static final ResourceLocation LAKE = new ResourceLocation("hanabi:textures/menu/lake.png");
    private HanabiUi() {}

    private static final ResourceLocation ICONS = new ResourceLocation("hanabi:textures/menu/categories.png");
    private static final int SEGMENTS = 96;
    private static final double[] CIRCLE_X = new double[SEGMENTS + 1], CIRCLE_Y = new double[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = -2 * Math.PI * i / SEGMENTS;
            CIRCLE_X[i] = Math.cos(angle);
            CIRCLE_Y[i] = Math.sin(angle);
        }
    }

    // A one-framebuffer-pixel coverage band remains smooth at every Minecraft GUI scale.
    static void whiteDisc(float x, float y, float radius, float pixel) {
        float inner = radius - pixel * .5f, outer = radius + pixel * .5f;
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer buf = tess.getWorldRenderer();
        boolean alphaTest = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        GlStateManager.disableAlpha();
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        buf.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(x, y, 0).color(255, 255, 255, 255).endVertex();
        for (int i = 0; i <= SEGMENTS; i++)
            buf.pos(x + inner * CIRCLE_X[i], y + inner * CIRCLE_Y[i], 0).color(255, 255, 255, 255).endVertex();
        tess.draw();
        buf.begin(GL11.GL_QUAD_STRIP, DefaultVertexFormats.POSITION_COLOR);
        for (int i = 0; i <= SEGMENTS; i++) {
            buf.pos(x + inner * CIRCLE_X[i], y + inner * CIRCLE_Y[i], 0).color(255, 255, 255, 255).endVertex();
            buf.pos(x + outer * CIRCLE_X[i], y + outer * CIRCLE_Y[i], 0).color(255, 255, 255, 0).endVertex();
        }
        tess.draw();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableTexture2D();
        if (alphaTest)
            GlStateManager.enableAlpha();
    }

    static void icon(Minecraft mc, int index, int x, int y, int size) {
        image(mc, ICONS, x, y, size, size, index * 64, 0, 64, 64, 448, 64);
    }

    static void rounded(float x, float y, float w, float h, float radius, int color) {
        UiShape.box(x, y, w, h, radius, color, 0, 0);
    }

    static void lake(Minecraft mc, int width, int height) {
        float scale = Math.max(width / 1600f, height / 900f);
        int w = Math.max(1, Math.round(width / scale));
        int h = Math.max(1, Math.round(height / scale));
        image(mc, LAKE, 0, 0, width, height, (1600 - w) / 2f, (900 - h) / 2f, w, h, 1600, 900);
    }

    static void image(Minecraft mc, ResourceLocation texture, int x, int y, int width, int height, float u, float v,
            int sourceWidth, int sourceHeight, int textureWidth, int textureHeight) {
        image(mc, texture, x, y, width, height, u, v, sourceWidth, sourceHeight, textureWidth, textureHeight, 1);
    }
    static void image(Minecraft mc, ResourceLocation texture, int x, int y, int width, int height, float u, float v,
            int sourceWidth, int sourceHeight, int textureWidth, int textureHeight, float alpha) {
        mc.getTextureManager().bindTexture(texture);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        GlStateManager.color(1, 1, 1, alpha);
        Gui.drawScaledCustomSizeModalRect(
                x, y, u, v, sourceWidth, sourceHeight, width, height, textureWidth, textureHeight);
        GlStateManager.color(1, 1, 1, 1);
    }

    static float width(Minecraft mc, String text, float size) {
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        return font.isAvailable() ? font.getStringWidth(text, size) : mc.fontRendererObj.getStringWidth(text);
    }

    static String fit(Minecraft mc, String text, float size, float maxWidth) {
        if (width(mc, text, size) <= maxWidth) return text;
        float room = maxWidth - width(mc, "…", size);
        if (room <= 0) return "";
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        String prefix = font.isAvailable() ? font.trimToWidth(text, room, size, false)
                : mc.fontRendererObj.trimStringToWidth(text, (int) room);
        return prefix + "…";
    }

    static int alpha(int argb, float opacity) {
        return (argb & 0xffffff) | (Math.round((argb >>> 24) * opacity) << 24);
    }

    static void text(Minecraft mc, String text, float x, float y, float size, int color, boolean shadow) {
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        if (font.isAvailable())
            font.drawString(text, x, y, size, color, shadow);
        else
            mc.fontRendererObj.drawString(text, x, y, color, shadow);
    }

    static void centered(Minecraft mc, String text, float x, float y, float size, int color, boolean shadow) {
        text(mc, text, x - width(mc, text, size) / 2, y, size, color, shadow);
    }
}
