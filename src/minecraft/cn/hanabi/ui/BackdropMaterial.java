package cn.hanabi.ui;

import net.minecraft.client.renderer.OpenGlHelper;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;
import static org.lwjgl.opengl.ARBFramebufferObject.*;
import static org.lwjgl.opengl.GL20.*;

/**
 * Screen-owned backdrop for the compatibility-profile GUI renderer. On the render thread,
 * call capture() after the world and before the first translucent panel, then draw any number
 * of panels from that snapshot. Solid panels need no capture. Close before releasing the GL context.
 */
public final class BackdropMaterial implements AutoCloseable {
    public enum Finish { SOLID, BLUR, FROSTED, MICA }

    private static final class Target {
        int texture, framebuffer, width, height;

        void size(int w, int h) {
            if (width == w && height == h && framebuffer != 0) return;
            if (texture == 0) texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
            if (framebuffer == 0) framebuffer = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete backdrop framebuffer");
            width = w;
            height = h;
        }

        void close() {
            if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
            if (texture != 0) glDeleteTextures(texture);
            framebuffer = texture = width = height = 0;
        }
    }

    private final Target blur = new Target(), scratch = new Target(), resolved = new Target();
    private int pass, composite, axis, invSize, view, size, radius, finish, tint;
    private int vx, vy, vw, vh;
    private boolean captured, failed;

    private void init() {
        pass = UiShaderProgram.link("backdrop-pass.vert", "backdrop-pass.frag");
        composite = UiShaderProgram.link("control.vert", "backdrop.frag");
        axis = glGetUniformLocation(pass, "axis");
        invSize = glGetUniformLocation(pass, "invSize");
        view = glGetUniformLocation(composite, "view");
        size = glGetUniformLocation(composite, "size");
        radius = glGetUniformLocation(composite, "radius");
        finish = glGetUniformLocation(composite, "finish");
        tint = glGetUniformLocation(composite, "tint");
    }

    /** Captures the active draw framebuffer's viewport, including multisample targets. */
    public boolean capture() {
        captured = false;
        if (failed || !OpenGlHelper.shadersSupported ||
                !(GL.getCapabilities().OpenGL30 || GL.getCapabilities().GL_ARB_framebuffer_object)) return false;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer v = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, v);
            vx = v.get(0); vy = v.get(1); vw = v.get(2); vh = v.get(3);
        }
        if (vw <= 0 || vh <= 0) return false;
        boolean multisampled = glGetInteger(GL_SAMPLE_BUFFERS) > 0;
        glPushAttrib(GL_ENABLE_BIT | GL_TEXTURE_BIT | GL_COLOR_BUFFER_BIT | GL_VIEWPORT_BIT | GL_DEPTH_BUFFER_BIT | GL_CURRENT_BIT);
        try {
            if (pass == 0) init();
            glDisable(GL_SCISSOR_TEST); glDisable(GL_DEPTH_TEST); glDepthMask(false);
            glDisable(GL_BLEND); glDisable(GL_ALPHA_TEST); glDisable(GL_CULL_FACE); glDisable(GL_STENCIL_TEST);
            glColorMask(true,true,true,true);
            glActiveTexture(GL_TEXTURE0);
            int w = (vw+1)/2, h = (vh+1)/2;
            blur.size(w,h);
            scratch.size(w,h);
            int source = draw, sx = vx, sy = vy;
            if (multisampled) {
                resolved.size(vw,vh);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, draw);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, resolved.framebuffer);
                glBlitFramebuffer(vx,vy,vx+vw,vy+vh,0,0,vw,vh,GL_COLOR_BUFFER_BIT,GL_NEAREST);
                source = resolved.framebuffer;
                sx = sy = 0;
            }
            glBindFramebuffer(GL_READ_FRAMEBUFFER, source);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, blur.framebuffer);
            glBlitFramebuffer(sx,sy,sx+vw,sy+vh,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_LINEAR);
            glViewport(0,0,w,h);
            glUseProgram(pass);
            glUniform2f(invSize,1f/w,1f/h);
            blurPass(blur,scratch,1,0);
            blurPass(scratch,blur,0,1);
            blurPass(blur,scratch,2,0);
            blurPass(scratch,blur,0,2);
            captured = true;
        } catch (RuntimeException e) {
            close();
            failed = true;
            LogManager.getLogger("Hanabi").warn("Backdrop unavailable, using a solid surface", e);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
            glUseProgram(previousProgram);
            glPopAttrib();
        }
        return captured;
    }

    private void blurPass(Target source, Target destination, float dx, float dy) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,destination.framebuffer);
        glBindTexture(GL_TEXTURE_2D,source.texture);
        glUniform2f(axis,dx,dy);
        glBegin(GL_QUADS);
        glVertex2f(-1,-1); glVertex2f(1,-1); glVertex2f(1,1); glVertex2f(-1,1);
        glEnd();
    }

    /** Coordinates and radius use the current GUI transform. Tint alpha sets the colour mix. */
    public void draw(float x,float y,float w,float h,float corner,Finish material,int argb) {
        if (w<=0 || h<=0) return;
        if (material==Finish.SOLID || !captured) {
            UiShape.box(x,y,w,h,corner,argb|0xff000000,0,0);
            return;
        }
        int previousProgram=glGetInteger(GL_CURRENT_PROGRAM);
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_TEXTURE_BIT | GL_CURRENT_BIT | GL_DEPTH_BUFFER_BIT);
        try {
            glDisable(GL_ALPHA_TEST); glDisable(GL_CULL_FACE); glDisable(GL_DEPTH_TEST); glDepthMask(false);
            glEnable(GL_BLEND); glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D,blur.texture);
            glUseProgram(composite);
            glUniform4f(view,vx,vy,1f/vw,1f/vh);
            glUniform2f(size,w,h);
            glUniform1f(radius,Math.max(0,Math.min(corner,.5f*Math.min(w,h))));
            glUniform1i(finish,material.ordinal());
            glUniform4f(tint,((argb>>16)&255)/255f,((argb>>8)&255)/255f,(argb&255)/255f,(argb>>>24)/255f);
            glBegin(GL_QUADS);
            glTexCoord2f(-1,-1); glVertex2f(x-1,y-1);
            glTexCoord2f(-1,h+1); glVertex2f(x-1,y+h+1);
            glTexCoord2f(w+1,h+1); glVertex2f(x+w+1,y+h+1);
            glTexCoord2f(w+1,-1); glVertex2f(x+w+1,y-1);
            glEnd();
        } finally {
            glUseProgram(previousProgram);
            glPopAttrib();
        }
    }

    @Override public void close() {
        blur.close(); scratch.close(); resolved.close();
        if (pass!=0) glDeleteProgram(pass);
        if (composite!=0) glDeleteProgram(composite);
        pass=composite=0;
        captured=failed=false;
    }
}
