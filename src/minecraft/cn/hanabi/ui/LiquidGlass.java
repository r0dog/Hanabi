package cn.hanabi.ui;

import net.minecraft.client.renderer.OpenGlHelper;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

import static org.lwjgl.opengl.ARBFramebufferObject.*;
import static org.lwjgl.opengl.GL20.*;

/**
 * Liquid glass panels for the compatibility-profile GUI renderer (shader: liquid-glass.frag).
 * On the render thread, call capture() once everything behind the interface is on screen, then draw
 * any number of panels from that snapshot. A lens is clear glass for standalone controls; a card is
 * frosted glass behind groups of content. Controls inside a card use flat fills, not more glass.
 * Without framebuffer or shader support the panels fall back to flat translucent surfaces.
 */
public final class LiquidGlass {
    private LiquidGlass() {}

    private static int texture, framebuffer, width, height, program;
    private static int uView, uRect, uPar, uTint, uExt, uLens, uCursor, uDpr, uTouch, uFlash, uShine;
    /** What the next lens is told about a press on it: see touch(). Used once. */
    private static float[] touched;
    private static int vx, vy, vw, vh;
    private static boolean captured, failed;
    private static float scale = 1, cursorX, cursorY;

    /**
     * Declares the caller's coordinate space: framebuffer pixels per unit, with the origin at the top left
     * of the viewport, and the pointer in the same units. One unit is one design pixel.
     */
    static void space(float pixelsPerUnit, float pointerX, float pointerY) {
        scale = pixelsPerUnit;
        cursorX = pointerX;
        cursorY = pointerY;
    }

    /** How many of the caller's units one design unit is. */
    static float unit(net.minecraft.client.Minecraft mc) {
        return Glass.scaleFor(mc) / scale;
    }

    static float pointerX() { return cursorX; }
    static float pointerY() { return cursorY; }

    /**
     * How the next lens answers a press. pressed and knob run from 0 to 1: how far it is pressed in, and how
     * much of a white resting knob it still is. bevel and bend are the lens's own, for one 120 tall. The flash
     * is the light a press lets in (centre from the lens's own, reach, amount); the shine is the white that
     * stays under a held press (centre, radius, how white). Lengths are in the caller's units.
     */
    static void touch(float pressed, float knob, float bevel, float bend,
            float flashX, float flashY, float flashReach, float flashAmount,
            float shineX, float shineY, float shineRadius, float shineWhite) {
        touched = new float[]{pressed, knob, bevel, bend, flashX, flashY, flashReach, flashAmount, shineX, shineY, shineRadius, shineWhite};
    }

    static boolean available() {
        return !failed && OpenGlHelper.shadersSupported
                && (GL.getCapabilities().OpenGL30 || GL.getCapabilities().GL_ARB_framebuffer_object)
                && (GL.getCapabilities().OpenGL30 || GL.getCapabilities().GL_ARB_shader_texture_lod);
    }

    /** Snapshots the active draw framebuffer's viewport, with blur levels, for the panels drawn next. */
    public static boolean capture() {
        captured = false;
        if (!available()) return false;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer v = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, v);
            vx = v.get(0); vy = v.get(1); vw = v.get(2); vh = v.get(3);
        }
        if (vw <= 0 || vh <= 0) return false;
        glPushAttrib(GL_ENABLE_BIT | GL_TEXTURE_BIT | GL_COLOR_BUFFER_BIT);
        try {
            if (program == 0) init();
            glDisable(GL_SCISSOR_TEST);
            glColorMask(true, true, true, true);
            glActiveTexture(GL_TEXTURE0);
            if (texture == 0 || width != vw || height != vh) allocate(vw, vh);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, draw);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glBlitFramebuffer(vx, vy, vx + vw, vy + vh, 0, 0, vw, vh, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glBindTexture(GL_TEXTURE_2D, texture);
            glGenerateMipmap(GL_TEXTURE_2D);
            captured = true;
        } catch (RuntimeException e) {
            close();
            failed = true;
            LogManager.getLogger("Hanabi").warn("Liquid glass unavailable, using flat surfaces", e);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glPopAttrib();
        }
        return captured;
    }

    private static void init() {
        program = UiShaderProgram.link("control.vert", "liquid-glass.frag");
        uView = glGetUniformLocation(program, "view");
        uRect = glGetUniformLocation(program, "rect");
        uPar = glGetUniformLocation(program, "par");
        uTint = glGetUniformLocation(program, "tint");
        uExt = glGetUniformLocation(program, "ext");
        uLens = glGetUniformLocation(program, "lens");
        uCursor = glGetUniformLocation(program, "cursor");
        uDpr = glGetUniformLocation(program, "dpr");
        uTouch = glGetUniformLocation(program, "touch");
        uFlash = glGetUniformLocation(program, "flash");
        uShine = glGetUniformLocation(program, "shine");
    }

    private static void allocate(int w, int h) {
        if (texture == 0) texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glGenerateMipmap(GL_TEXTURE_2D);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        if (framebuffer == 0) framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        boolean complete = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        if (!complete) throw new IllegalStateException("Incomplete liquid glass framebuffer");
        width = w;
        height = h;
    }

    /** Clear glass. glow lifts it on hover or focus (0..1); cover is how much dark tint lies over the scene. */
    static void lens(float x, float y, float w, float h, float radius, float opacity, float glow, float cover) {
        panel(1, x, y, w, h, radius, opacity, 0, 0, 0, cover, 1, 0, 0, 1, glow);
    }

    /** White glass for the primary action; put dark text on it. */
    static void lightLens(float x, float y, float w, float h, float radius, float opacity, float glow) {
        panel(1, x, y, w, h, radius, opacity, 1, 1, 1, .8f, 1, 0, 0, 1, glow * .5f);
    }

    /** Frosted glass. frost is the blur radius in units; shadow scales the drop shadow (.08 for a resting panel). */
    static void card(float x, float y, float w, float h, float radius, float opacity, float cover, float frost, float shadow) {
        panel(0, x, y, w, h, radius, opacity, .135f, .14f, .16f, cover, 1.5f, frost, .45f, shadow, 0);
    }

    private static void panel(int kind, float x, float y, float w, float h, float radius, float opacity,
            float r, float g, float b, float cover, float saturation, float frost, float line, float shadow, float glow) {
        float[] t = kind == 1 ? touched : null;
        touched = null;
        if (w <= 0 || h <= 0 || opacity < .004f) return;
        radius = Math.max(0, Math.min(radius, .5f * Math.min(w, h)));
        if (!captured) {
            // without the shader a knob stays the white pill it is at rest
            if (t != null && t[1] > 0) UiShape.box(x, y, w, h, radius, Math.round(opacity * 255) << 24 | 0xffffff, 0, 0);
            else flat(kind, x, y, w, h, radius, opacity, r, g, b, cover, glow);
            return;
        }
        float hw = w * .5f * scale, hh = h * .5f * scale, rad = radius * scale;
        float l0, l1, l2, l3, pad;
        if (kind == 1) {
            // A lens is designed 120 units tall: bevel 50.4 (62 once pressed in), bend 44. Unless it is a pill, the
            // bevel stays within 1.2 corner radii.
            float unit = hh * 2 / 120;
            boolean pill = rad >= Math.min(hw, hh) - .5f;
            float deep = t == null ? 50.4f : t[2];
            float bevel = pill ? deep : Math.min(deep, rad / unit * 1.2f);
            l0 = unit; l1 = bevel; l2 = pill ? 0 : bevel * .35f; l3 = t == null ? 44 : t[3];
            // the shadow of a pressed lens falls further and wider
            pad = shadow > 0 ? (50 + (t == null ? 0 : 42 * t[0])) * unit + 2 : 2;
        } else {
            // The rim bends by 6.5% of the viewport, capped just past half the short side so small cards do not reach far away.
            float limit = 1.1f * Math.min(hw, hh);
            l0 = scale; l1 = Math.min(.065f * vw, limit); l2 = Math.min(.065f * vh, limit); l3 = 0;
            pad = shadow > 0 ? 86 * scale : 2;
        }
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_TEXTURE_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT);
        try {
            glDisable(GL_ALPHA_TEST); glDisable(GL_CULL_FACE); glDisable(GL_DEPTH_TEST); glDepthMask(false);
            glEnable(GL_BLEND); glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glUseProgram(program);
            glUniform4f(uView, vx, vy, 1f / vw, 1f / vh);
            glUniform4f(uRect, vx + (x + w * .5f) * scale, vy + vh - (y + h * .5f) * scale, hw, hh);
            glUniform4f(uPar, rad, kind, opacity, cover);
            glUniform4f(uTint, r, g, b, saturation);
            glUniform4f(uExt, frost * scale, line, shadow, glow);
            glUniform4f(uLens, l0, l1, l2, l3);
            glUniform2f(uCursor, vx + cursorX * scale, vy + vh - cursorY * scale);
            glUniform1f(uDpr, scale);
            if (t == null) {
                glUniform4f(uTouch, 0, 0, 0, 0);
                glUniform4f(uFlash, 0, 0, 1, 0);
                glUniform4f(uShine, 0, 0, 1, 0);
            } else {
                glUniform4f(uTouch, t[0], t[1], 0, 0);
                glUniform4f(uFlash, t[4] * scale, t[5] * scale, t[6] * scale, t[7]);
                glUniform4f(uShine, t[8] * scale, t[9] * scale, t[10] * scale, t[11]);
            }
            float p = pad / scale;
            glBegin(GL_QUADS);
            glTexCoord2f(-hw - pad, -hh - pad); glVertex2f(x - p, y - p);
            glTexCoord2f(-hw - pad, hh + pad); glVertex2f(x - p, y + h + p);
            glTexCoord2f(hw + pad, hh + pad); glVertex2f(x + w + p, y + h + p);
            glTexCoord2f(hw + pad, -hh - pad); glVertex2f(x + w + p, y - p);
            glEnd();
        } finally {
            glUseProgram(previousProgram);
            glPopAttrib();
        }
    }

    private static void flat(int kind, float x, float y, float w, float h, float radius, float opacity,
            float r, float g, float b, float cover, float glow) {
        float alpha = (kind == 1 ? Math.max(.62f, cover) + glow * .08f : Math.max(.86f, cover)) * opacity;
        if (kind == 1 && r + g + b < .01f) { r = .11f; g = .12f; b = .15f; }
        int fill = Math.round(Math.min(1, alpha) * 255) << 24 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
        UiShape.box(x, y, w, h, radius, fill, Math.round(opacity * (kind == 1 ? 70 : 46)) << 24 | 0xffffff, .8f);
    }

    public static void close() {
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (texture != 0) glDeleteTextures(texture);
        if (program != 0) glDeleteProgram(program);
        framebuffer = texture = program = width = height = 0;
        captured = false;
    }
}
