package cn.hanabi.ui;

import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/** Owned by the screen and independent of EntityRenderer's world post-processing pipeline. */
final class MenuBlur {
    private ShaderGroup shader;
    private int width, height;
    private boolean failed;

    boolean prepare(Minecraft mc) {
        if (failed || !OpenGlHelper.shadersSupported || !OpenGlHelper.isFramebufferEnabled())
            return false;
        try {
            if (shader == null)
                shader = new ShaderGroup(mc.getTextureManager(), mc.getResourceManager(), mc.getFramebuffer(),
                        new ResourceLocation("hanabi:shaders/glass.json"));
            if (width != mc.displayWidth || height != mc.displayHeight) {
                width = mc.displayWidth;
                height = mc.displayHeight;
                shader.createBindFramebuffers(width, height);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            failed = true;
            close();
            LogManager.getLogger("Hanabi").warn("Could not load menu blur", e);
            return false;
        } finally {
            mc.getFramebuffer().bindFramebuffer(true);
        }
    }

    void apply(Minecraft mc, float ticks) {
        shader.loadShaderGroup(ticks);
        mc.getFramebuffer().bindFramebuffer(true);
        mc.entityRenderer.setupOverlayRendering();
        GlStateManager.enableAlpha();
        GlStateManager.color(1, 1, 1, 1);
    }

    void close() {
        if (shader != null) {
            shader.deleteShaderGroup();
            shader = null;
            width = height = 0;
        }
    }
}
