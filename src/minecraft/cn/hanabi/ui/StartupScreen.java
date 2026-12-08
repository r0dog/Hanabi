package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import net.optifine.render.GlAlphaState;
import net.optifine.render.GlBlendState;
import org.lwjgl.opengl.GL11;

/**
 * The startup screen: the mark in white on black with a thin progress bar under it, in framebuffer
 * pixels. Its checkpoints are drawn on the same thread that loads models and uploads textures.
 */
public final class StartupScreen {
    private static final ResourceLocation LOGO = new ResourceLocation("hanabi:icons/logo-white.png");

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
    private static int smoothed;

    public StartupScreen(Minecraft mc) {
        this.mc = mc;
    }

    public void show(Stage stage) {
        update(stage, 0, 1);
    }

    public void update(Stage next, int completed, int total) {
        long now = System.nanoTime();
        if (stage == next && now < nextFrame) return;
        stage = next;
        nextFrame = now + 1_000_000_000L / 60;
        float percent = progress.update(stage.percent(completed, total), 70, stage != Stage.READY);
        mc.getFramebuffer().unbindFramebuffer();
        paint(percent);
        mc.updateDisplay();
    }

    /** Draws the screen into the bound target, leaving the GL state as it was. */
    public void paint(float percent) {
        int width = mc.displayWidth, height = mc.displayHeight;
        ResourceLocation previousTexture = mc.getTextureManager().getBoundTextureLocation();
        int binding = GlStateManager.getBoundTexture();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GlStateManager.getBlendState(blend);
        GlStateManager.getAlphaState(alpha);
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
            GlStateManager.clearColor(0, 0, 0, 1);
            GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT);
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
    }

    private void drawLogo(int width, int height) {
        mark(mc, width, height, 1, 1);
    }

    /**
     * The mark, a ninth of the window's short side, in the middle of a width x height area in
     * framebuffer pixels. The main menu's opening draws it once more as it takes over from this screen.
     */
    static void mark(Minecraft mc, int width, int height, float opacity, float grow) {
        float size = Math.round(Math.min(width, height) / 9f);
        if (size < 8 || opacity <= 0) return;
        mc.getTextureManager().bindTexture(LOGO);
        int id = GlStateManager.getBoundTexture();
        if (id != smoothed) {
            // Drawn far below its 512 pixels, so it needs the smaller levels to stay clean.
            smoothed = id;
            if (org.lwjgl.opengl.GL.getCapabilities().OpenGL30) {
                org.lwjgl.opengl.GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            }
        }
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        GlStateManager.color(1, 1, 1, 1);
        float x = Math.round((width - size) * .5f), y = Math.round((height - size) * .5f), more = size * (grow - 1) * .5f;
        UiShape.image(x - more, y - more, size + 2 * more, size + 2 * more, 0, 0, 0, 1, 1, opacity);
    }

    /** A thin bar under the mark. Nothing is written on this screen. */
    private void drawProgress(int width, int height, float percent) {
        float size = Math.round(Math.min(width, height) / 9f);
        float track = Math.round(size * 1.9f), thick = Math.max(3, Math.round(size * .04f));
        float left = Math.round((width - track) * .5f), top = Math.round(height * .5f + size * 1.25f);
        if (size < 8 || top + thick > height) return;
        UiShape.box(left, top, track, thick, thick * .5f, 0x38ffffff, 0, 0);
        float done = track * Math.max(0, Math.min(1, percent / 100f));
        if (done > 0) UiShape.box(left, top, Math.max(thick, done), thick, thick * .5f, 0xffffffff, 0, 0);
    }
}
