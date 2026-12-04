package cn.hanabi.knife;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import org.lwjgl.opengl.GL11;

/** Screen-local playback. Only immutable clip data and GPU meshes are shared with the held weapon. */
public final class KnifePreview {
    public enum Action { DRAW, SWING, INSPECT }

    /** Screen-space envelope measured in the same bone transforms used to draw the mesh. */
    static final class Frame {
        final float[] low = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY};
        final float[] high = {Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        private final float[] matrix = new float[16];

        void include(KnifeMesh mesh) {
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, matrix);
            for (int i = 0; i < 3; i++) {
                float x = matrix[i], y = matrix[4+i], z = matrix[8+i];
                float center = matrix[12+i] + x*mesh.center[0] + y*mesh.center[1] + z*mesh.center[2];
                float extent = Math.abs(x)*mesh.extent[0] + Math.abs(y)*mesh.extent[1] + Math.abs(z)*mesh.extent[2];
                low[i] = Math.min(low[i], center - extent);
                high[i] = Math.max(high[i], center + extent);
            }
        }

        void project(float aspect) {
            if (!Float.isFinite(low[0])) {
                GlStateManager.ortho(-aspect, aspect, -1, 1, -40, 40);
                return;
            }
            float x = (low[0]+high[0])*.5f, y = (low[1]+high[1])*.5f;
            float halfHeight = .55f * Math.max(.05f, Math.max(high[1]-low[1], (high[0]-low[0])/aspect));
            float halfWidth = halfHeight * aspect;
            GlStateManager.ortho(x-halfWidth, x+halfWidth, y-halfHeight, y+halfHeight, -high[2]-4, -low[2]+4);
        }
    }

    private final Map<KnifeClip, Frame> frames = new HashMap<>();
    private final KnifeSkins skins;
    private KnifeModel model;
    private float[] pose;
    private KnifeClip clip;
    private Action action;
    private long started;
    private boolean secondSwing;

    public KnifePreview(KnifeSkins skins) { this.skins = skins; }

    public void select(String skin) {
        KnifeModel next = skins.load(skin);
        if (next == model) return;
        model = next;
        frames.clear();
        clip = null;
        secondSwing = false;
        pose = next == null ? null : next.rest.clone();
        play(Action.DRAW);
    }

    private KnifeClip clip(Action requested) {
        if (model == null || !skins.animationsEnabled()) return null;
        switch (requested) {
            case DRAW: return model.clips.get("draw");
            case INSPECT: return model.clips.get("inspect");
            case SWING:
                KnifeClip alternate = model.clips.get("melee_2");
                return secondSwing && alternate != null && alternate.duration > 0 ? alternate : model.clips.get("melee_1");
            default: throw new AssertionError(requested);
        }
    }

    public boolean supports(Action requested) {
        KnifeClip candidate = clip(requested);
        return candidate != null && candidate.duration > 0;
    }

    public void play(Action requested) {
        KnifeClip next = clip(requested);
        if (next == null || next.duration <= 0) return;
        action = requested;
        clip = next;
        started = System.nanoTime();
        if (requested == Action.SWING) secondSwing = !secondSwing;
    }

    public boolean playing(Action requested) { return clip != null && action == requested; }

    private Frame frame(Minecraft mc) {
        Frame frame = frames.get(clip);
        if (frame != null) return frame;
        frame = new Frame();
        model.draw(mc, null, null, model.rest, frame);
        if (clip != null) {
            // Cache a fixed camera for the whole action so swings retain their travel.
            int steps = Math.max(1, Math.min(80, (int)Math.ceil(clip.duration * 24)));
            for (int i = 0; i <= steps; i++) {
                System.arraycopy(model.rest, 0, pose, 0, pose.length);
                clip.apply(pose, clip.duration * i / steps);
                model.draw(mc, null, null, pose, frame);
            }
        }
        frames.put(clip, frame);
        return frame;
    }

    public boolean render(Minecraft mc, int x, int y, int width, int height) {
        if (model == null || width < 1 || height < 1) return false;
        float seconds = (System.nanoTime() - started) / 1_000_000_000f;
        if (clip != null && (!skins.animationsEnabled() || seconds >= clip.duration)) clip = null;

        int scale = new ScaledResolution(mc).getScaleFactor();
        int left = x * scale, bottom = mc.displayHeight - (y + height) * scale;
        GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_SCISSOR_BIT);
        GlStateManager.viewport(left, bottom, width * scale, height * scale);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left, bottom, width * scale, height * scale);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        boolean alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean normalize = GL11.glIsEnabled(GL11.GL_NORMALIZE);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            GlStateManager.depthMask(true);
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            GlStateManager.enableDepth();
            GlStateManager.enableAlpha();
            GlStateManager.enableNormalize();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.color(1, 1, 1, 1);
            RenderHelper.enableStandardItemLighting();
            GlStateManager.rotate(36, 0, 0, 1);
            GlStateManager.rotate(12, 1, 0, 0);
            GlStateManager.rotate(46, 0, 1, 0);
            Frame frame = frame(mc);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            frame.project((float)width / height);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            System.arraycopy(model.rest, 0, pose, 0, pose.length);
            if (clip != null) clip.apply(pose, seconds);
            model.draw(mc, null, null, pose, null);
        } finally {
            RenderHelper.disableStandardItemLighting();
            if (!normalize) GlStateManager.disableNormalize();
            if (!blend) GlStateManager.disableBlend();
            if (!alpha) GlStateManager.disableAlpha();
            GlStateManager.disableDepth();
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GL11.glPopAttrib();
        }
        return true;
    }
}
