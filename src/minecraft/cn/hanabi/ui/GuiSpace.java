package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import cn.hanabi.platform.GameWindow;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import java.nio.IntBuffer;

/** The same transform drives rendering, pointer input, and framebuffer clipping. */
final class GuiSpace {
    final int w, h;
    final float scale;
    private float panX, panY;
    private final double px, py;
    private final int framebufferHeight;
    private final double windowToX, windowToY;

    GuiSpace(Minecraft mc, int width, int height, boolean azure) {
        this(mc, width, height, Math.min(1f, Math.min(width / (azure ? 520f : 910f), height / 340f)));
    }

    GuiSpace(Minecraft mc, int width, int height, float scale) {
        this.scale = scale;
        w = Math.round(width / scale);
        h = Math.round(height / scale);
        ScaledResolution res = new ScaledResolution(mc);
        px = mc.displayWidth / res.getScaledWidth_double() * scale;
        py = mc.displayHeight / res.getScaledHeight_double() * scale;
        framebufferHeight = mc.displayHeight;
        windowToX = res.getScaledWidth_double() / GameWindow.getWidth() / scale;
        windowToY = res.getScaledHeight_double() / GameWindow.getHeight() / scale;
    }
    float x(double windowX) {
        return (float) (windowX * windowToX);
    }
    float y(double windowY) {
        return (float) (windowY * windowToY);
    }
    void begin() {
        panX = panY = 0;
        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1);
    }
    void end() {
        GlStateManager.popMatrix();
    }
    float screenX(float x) { return panX + x; }
    float screenY(float y) { return panY + y; }
    /** Framebuffer pixels per unit of this space. */
    float pixels() { return (float) px; }

    void translate(float dx, float dy) {
        panX += dx;
        panY += dy;
        GlStateManager.translate(dx, dy, 0);
    }
    void clip(float x, float y, float width, float height) {
        x += panX;
        y += panY;
        int l = (int) Math.floor(x * px), b = framebufferHeight - (int) Math.ceil((y + height) * py);
        int r = (int) Math.ceil((x + width) * px), t = framebufferHeight - (int) Math.floor(y * py);
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer old = stack.mallocInt(4);
                GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, old);
                l = Math.max(l, old.get(0));
                b = Math.max(b, old.get(1));
                r = Math.min(r, old.get(0) + old.get(2));
                t = Math.min(t, old.get(1) + old.get(3));
            }
        }
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(l, b, Math.max(0, r - l), Math.max(0, t - b));
    }
    void unclip() {
        GL11.glPopAttrib();
    }
}
