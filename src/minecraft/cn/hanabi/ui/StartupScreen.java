package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.optifine.render.GlAlphaState;
import net.optifine.render.GlBlendState;
import org.lwjgl.opengl.GL11;

/** Startup checkpoints are drawn on the same thread that loads models and uploads textures. */
public final class StartupScreen {
    private static final ResourceLocation LOGO = new ResourceLocation("hanabi:icons/logo128.png");
    private static final int BLUE = 0xff237be3;

    public enum Stage {
        SOUND(4, "sound"), FONTS(12, "fonts"), BLOCK_STATES(18, "states"),
        BLOCK_MODELS(26, "blocks"), ITEM_MODELS(39, "items"), TEXTURE_SIZES(50, "measure"),
        TEXTURES(56, "textures"), MIPMAPS(69, "mipmaps"), BAKE_ITEMS(75, "bake_items"),
        BAKE_BLOCKS(80, "bake_blocks"), RENDERERS(87, "renderers"), CLIENT(94, "client"),
        INTERFACE(98, "interface"), READY(100, "ready");

        private static final Stage[] ORDER = values();
        final int start;
        final String key;

        Stage(int start, String key) {
            this.start = start;
            this.key = "hanabi.startup." + key;
        }

        float percent(int completed, int total) {
            if (this == READY || total <= 0) return start;
            return start + (ORDER[ordinal() + 1].start - start) * Math.min(1f, completed / (float) total);
        }
    }

    private final Minecraft mc;
    private final Animation progress = new Animation(0);
    private final GlBlendState blend = new GlBlendState();
    private final GlAlphaState alpha = new GlAlphaState();
    private Stage stage;
    private long nextFrame;
    private String message;

    public StartupScreen(Minecraft mc) {
        this.mc = mc;
    }

    public void show(Stage stage) {
        update(stage, 0, 1);
    }

    public void update(Stage next, int completed, int total) {
        long now = System.nanoTime();
        if (stage == next && now < nextFrame) return;
        if (stage != next) {
            stage = next;
            message = I18n.format(stage.key);
        }
        nextFrame = now + 1_000_000_000L / 60;
        float percent = progress.update(stage.percent(completed, total), 70, stage != Stage.READY);
        drawSplashScreen(percent);
    }

    private void drawSplashScreen(float percent) {
        ScaledResolution resolution = new ScaledResolution(mc);
        int width = resolution.getScaledWidth(), height = resolution.getScaledHeight();
        ResourceLocation previousTexture = mc.getTextureManager().getBoundTextureLocation();
        int binding = GlStateManager.getBoundTexture();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GlStateManager.getBlendState(blend);
        GlStateManager.getAlphaState(alpha);
        mc.getFramebuffer().unbindFramebuffer();
        GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, width, height, 0, -1, 1);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        try {
            GlStateManager.disableDepth();
            GlStateManager.enableTexture2D();
            HanabiMainMenu.drawBackground(mc, width, height);
            drawLogo(width, height);
            drawProgress(width, height, percent);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            if (previousTexture != null) mc.getTextureManager().bindTexture(previousTexture);
            GlStateManager.bindTexture(binding);
            if (!textured) GlStateManager.disableTexture2D();
            if (depth) GlStateManager.enableDepth();
            GlStateManager.setAlphaState(alpha);
            GlStateManager.setBlendState(blend);
            GlStateManager.color(1, 1, 1, 1);
        }
        mc.updateDisplay();
    }

    private void drawLogo(int width, int height) {
        int size = Math.min(40, Math.min(width, height) / 4);
        if (size < 1) return;
        HanabiUi.image(mc, LOGO, (width - size) / 2, (height - size) / 2, size, size,
                0, 0, 128, 128, 128, 128);
    }

    private void drawProgress(int width, int height, float percent) {
        float track = Math.min(210, width - 24);
        if (track < 32 || height < 54) return;
        float left = (width - track) * .5f, right = left + track;
        float barY = height - Math.min(22, height / 10f);
        float textY = barY - 15;

        String value = Math.round(percent) + "%";
        float valueX = right - HanabiUi.width(mc, value, 9);
        float available = valueX - left - 8;
        if (available > 8) {
            String label = message;
            if (HanabiUi.width(mc, label, 10) > available) {
                label = mc.getHarfBuzzFontRenderer().isAvailable()
                        ? mc.getHarfBuzzFontRenderer().trimToWidth(label, available, 10, false)
                        : mc.fontRendererObj.trimStringToWidth(label, (int) available);
            }
            HanabiUi.text(mc, label, left, textY, 10, 0xffffffff, false);
        }
        HanabiUi.text(mc, value, valueX, textY + 1, 9, 0xffffffff, false);

        UiShape.box(left, barY, track, 3, 1.5f, 0xb3ffffff, 0, 0);
        UiShape.box(left, barY, track * percent / 100f, 3, 1.5f, BLUE, 0, 0);
    }
}
