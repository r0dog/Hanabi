package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

/** 64-pixel cells exported from Lucide 0.468.0 (license alongside the atlas). */
enum UiIcon {
    SWORDS, FOOTPRINTS, EYE, USER, GLOBE, SEARCH, CHEVRON, PALETTE, PACKAGE, CHECK, RESET,
    GAUGE, ACTIVITY, PANELS, SLIDERS;

    private static final ResourceLocation ATLAS = new ResourceLocation("hanabi:textures/ui/lucide.png");
    private static final int CELL = 64, ATLAS_WIDTH = values().length * CELL;

    void draw(Minecraft mc, float x, float y, int size, int tint) {
        draw(mc, x, y, size, tint, 0);
    }

    void draw(Minecraft mc, float x, float y, int size, int tint, float angle) {
        mc.getTextureManager().bindTexture(ATLAS);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        GlStateManager.color((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f,
                (tint & 255) / 255f, (tint >>> 24) / 255f);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + size * .5f, y + size * .5f, 0);
        if (angle != 0) GlStateManager.rotate(angle, 0, 0, 1);
        GlStateManager.translate(-size * .5f, -size * .5f, 0);
        Gui.drawScaledCustomSizeModalRect(0, 0, ordinal() * CELL, 0, CELL, CELL, size, size, ATLAS_WIDTH, CELL);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }
}
