package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.TextureUtil;
import static org.lwjgl.opengl.GL20.*;

/** Cross-fades the last composited frame, including original textured widgets and item models.
 * Only copies pixels when a navigation action occurs. Reversing an action starts from what is on screen. */
public final class UiTransition {
    private static int texture, width, height;
    private static long started;
    private static float left, top, right, bottom;
    private UiTransition() {}

    public static void screen(Minecraft mc) {
        capture(mc, 0, 0, 1, 1);
    }

    static void region(Minecraft mc, GuiSpace space, int x, int y, int w, int h) {
        capture(mc, x / (float) space.w, y / (float) space.h,
                (x + w) / (float) space.w, (y + h) / (float) space.h);
    }

    private static void capture(Minecraft mc, float l, float t, float r, float b) {
        if (!mc.getHanabi().animate() || mc.displayWidth < 1 || mc.displayHeight < 1) return;
        boolean fbo = OpenGlHelper.isFramebufferEnabled();
        int previous = fbo ? glGetInteger(0x8ca6) : 0; // GL_FRAMEBUFFER_BINDING, also used by EXT_framebuffer_object
        glPushAttrib(GL_TEXTURE_BIT | GL_PIXEL_MODE_BIT);
        try {
            if (fbo) mc.getFramebuffer().bindFramebuffer(false);
            else glReadBuffer(GL_FRONT);
            glActiveTexture(GL_TEXTURE0);
            if (texture == 0) texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            if (width != mc.displayWidth || height != mc.displayHeight) {
                width = mc.displayWidth;
                height = mc.displayHeight;
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGB8, 0, 0, width, height, 0);
            } else glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally {
            if (fbo) OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, previous);
            glPopAttrib();
        }
        left = Math.max(0, l);
        top = Math.max(0, t);
        right = Math.min(1, r);
        bottom = Math.min(1, b);
        started = System.nanoTime();
    }

    public static void draw(Minecraft mc) {
        if (started == 0) return;
        float t = (System.nanoTime() - started) / (1_000_000f * mc.getHanabi().animations().halfLife(180));
        if (t >= 1 || !mc.getHanabi().animate() || width != mc.displayWidth || height != mc.displayHeight) {
            started = 0;
            if (!(mc.currentScreen instanceof ClickGui) && !(mc.currentScreen instanceof ModernClickGui)) close();
            return;
        }
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        int matrix = glGetInteger(GL_MATRIX_MODE);
        glPushAttrib(GL_ENABLE_BIT | GL_TEXTURE_BIT | GL_CURRENT_BIT | GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        glMatrixMode(GL_PROJECTION); glPushMatrix(); glLoadIdentity(); glOrtho(0, 1, 1, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW); glPushMatrix(); glLoadIdentity();
        try {
            glUseProgram(0);
            glDisable(GL_DEPTH_TEST); glDepthMask(false);
            glDisable(GL_CULL_FACE); glDisable(GL_ALPHA_TEST); glDisable(GL_LIGHTING);
            glActiveTexture(GL_TEXTURE1); glDisable(GL_TEXTURE_2D);
            glActiveTexture(GL_TEXTURE0); glEnable(GL_TEXTURE_2D);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexEnvi(GL_TEXTURE_ENV, GL_TEXTURE_ENV_MODE, GL_MODULATE);
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glColor4f(1, 1, 1, 1 - t * t * (3 - 2 * t));
            glBegin(GL_QUADS);
            glTexCoord2f(left, 1-top); glVertex2f(left, top);
            glTexCoord2f(left, 1-bottom); glVertex2f(left, bottom);
            glTexCoord2f(right, 1-bottom); glVertex2f(right, bottom);
            glTexCoord2f(right, 1-top); glVertex2f(right, top);
            glEnd();
        } finally {
            glPopMatrix(); glMatrixMode(GL_PROJECTION); glPopMatrix(); glMatrixMode(matrix);
            glPopAttrib();
            glUseProgram(program);
        }
    }

    public static void close() {
        if (texture != 0) TextureUtil.deleteTexture(texture);
        texture = width = height = 0;
        started = 0;
    }
}
