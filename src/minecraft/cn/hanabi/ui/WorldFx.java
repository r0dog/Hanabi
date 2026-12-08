package cn.hanabi.ui;

import static org.lwjgl.opengl.GL30.*;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.optifine.Config;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

/**
 * Light in the world (shaders: fx-*). Everything the client lets shine is drawn into one layer, the glow layer,
 * which is blurred and added over the picture: fireworks in the sky, the outlines of entities, and the overlays
 * whose colour is set to glow. Around it: what a burst lights on the ground, found from the world's depth; the
 * shock wave of a kill; the night sky; and the Ambience grade.
 *
 * Two entry points a frame: world() at the end of the world pass, before the hand, while the camera's matrices
 * are set; and post() once the world is drawn, before the interface.
 *
 * With a shader pack only post() does anything (shock wave, grade); OptiFine's Fast Render and antialiasing
 * leave no framebuffer to work on, and then nothing here runs.
 */
public final class WorldFx {
    private WorldFx() {}

    private static final int SEGMENTS = 12, MAX_STARS = 340, LEVELS = 5;
    private static final float[][] PAL = {
            {1, .70f, .28f}, {1, .26f, .14f}, {1, .40f, .62f},
            {.30f, .80f, 1}, {.58f, .42f, 1}, {.36f, 1, .62f}, {1, .93f, .80f}};
    private static final float[] GOLD = PAL[0], WHITE = PAL[6], EMBER = {1, .22f, .06f};
    /** How many kinds of firework there are, and how many colours. */
    public static final int KINDS = 7, COLORS = PAL.length;
    private static final Random RANDOM = new Random();

    private static final class Target {
        int texture, framebuffer, w, h;
    }

    private static final class Program {
        final int id;
        private final Map<String, Integer> locations = new HashMap<>();
        Program(String vertex, String fragment) { id = UiShaderProgram.link(vertex, fragment); }
        int u(String name) { return locations.computeIfAbsent(name, n -> glGetUniformLocation(id, n)); }
        void use() { glUseProgram(id); }
        void samplers(String... names) {
            use();
            for (int i = 0; i < names.length; i++) glUniform1i(u(names[i]), i);
        }
    }

    /** One layer of a firework's stars. See fx-star.vert. */
    private static final class Layer {
        double x, y, z, born;
        int count, shape, kind;
        float speed, drag, fall, life, trail, width, gain, seed, spread;
        float[] color, ember;
        final float[] turn = new float[9];
    }

    private static final class Dot {
        double x, y, z, born;
        float life, radius, gain;
        float[] color;
    }

    private static final class Light {
        double x, y, z, born;
        float power, reach;
        float[] color;
    }

    private static final class Wave {
        double x, y, z, born;
        float[] color;
        float sx, sy, px;
        boolean seen;
    }

    private static final class Outline {
        final Entity entity;
        final int argb;
        Outline(Entity entity, int argb) { this.entity = entity; this.argb = argb; }
    }

    private static boolean failed, depthChecked;
    private static Program add, light, star, dot, flat, outline, wave, grade, sky, down, up;
    private static Target glow, mask, scene;
    private static final Target[] downs = new Target[LEVELS], ups = new Target[LEVELS - 1];
    private static int depthTexture, W, H, mesh;
    private static boolean glowUsed, handCleared;
    private static long lastFrame;
    private static double clock;

    private static final float[] modelview = new float[16], projection = new float[16], mvp = new float[16], inverse = new float[16];
    private static boolean invertible;
    private static double camX, camY, camZ;

    private static final List<Layer> layers = new ArrayList<>();
    private static final List<Dot> dots = new ArrayList<>();
    private static final List<Light> lights = new ArrayList<>();
    private static final List<Wave> waves = new ArrayList<>();
    private static final List<Outline> outlines = new ArrayList<>();

    // ---------- what can run ----------

    /** True when the picture can be worked on once it is drawn (shock wave, grade). */
    public static boolean screen(Minecraft mc) {
        return !failed && OpenGlHelper.shadersSupported && OpenGlHelper.isFramebufferEnabled() && GL.getCapabilities().OpenGL30;
    }

    /** True when light can be drawn into the world: the above, and the game draws the world itself. */
    public static boolean available(Minecraft mc) {
        return screen(mc) && !Config.isShaders();
    }

    private static void fail(RuntimeException e) {
        failed = true;
        LogManager.getLogger("Hanabi").warn("World effects are unavailable", e);
    }

    // ---------- what to show ----------

    private static float rnd(float a, float b) { return a + RANDOM.nextFloat() * (b - a); }

    private static float[] times(float[] c, float k) { return new float[]{c[0] * k, c[1] * k, c[2] * k}; }

    /** True when nothing is in flight. */
    public static boolean idle() {
        return layers.isEmpty() && dots.isEmpty() && lights.isEmpty() && waves.isEmpty();
    }

    /** Forgets everything in flight, when the world changes. */
    public static void reset() {
        layers.clear(); dots.clear(); lights.clear(); waves.clear(); outlines.clear();
    }

    /**
     * A firework: a shell that climbs from (x, groundY, z) and bursts at (x, y, z) into a shell of stars
     * radius blocks wide, after delay seconds. kind is one of KINDS, color one of COLORS. With groundY at y
     * nothing climbs: it bursts where it is.
     */
    public static void firework(double x, double groundY, double y, double z, float radius, int kind, int color, float delay) {
        if (layers.size() > 60) return;
        float sc = radius / 8.4f;     // the menu's fireworks reach 8.4 of their units
        double start = clock + delay;
        float climb = (float) (y - groundY), rise = climb < 1 ? 0 : Math.max(.7f, Math.min(1.6f, (float) Math.sqrt(climb) * .16f));
        if (rise > 0) {
            // the shell arrives with no speed left: it climbs 2h/T at first and loses 2h/T² a second
            Layer up = layer(x, groundY, z, start, 1, 2 * climb / rise, GOLD, times(GOLD, 1.2f), 1.5f, rise, 1.05f, 0, 2 * climb / (rise * rise), 0, .34f, radius);
            up.shape = 3;
            up.turn[0] = up.turn[4] = up.turn[8] = 1;
            up.turn[1] = up.turn[2] = up.turn[3] = up.turn[5] = up.turn[6] = up.turn[7] = 0;
        }
        double at = start + rise;
        float[] c = PAL[Math.floorMod(color, PAL.length)], c2 = PAL[Math.floorMod(color + 3, PAL.length)];
        // a small shell close by lights less, and leaves no lit smoke for the camera to stand in
        light(x, y, z, at, c, 1.1f * Math.min(1, radius / 18), radius * 2.6f);
        dot(x, y, z, at, .10f, radius * .2f, c, .8f);
        if (radius >= 12) dot(x, y, z, at, 2.6f, radius * 1.3f, c, .085f);
        switch (Math.floorMod(kind, KINDS)) {
            case 0:   // peony: a clean shell and a core in another colour
                stars(x, y, z, at, 340, 27 * sc, c, radius, 1.9f);
                stars(x, y, z, at, 110, 12 * sc, c2, radius, 1.5f);
                break;
            case 1:   // chrysanthemum: long tails that end in white crackle
                layer(x, y, z, at, 260, 26 * sc, c, times(WHITE, 1.2f), 2.4f, 2.1f, 1, 3.2f, 1.9f * sc, 2, 1.1f, radius);
                break;
            case 2:   // willow: gold tails that hang down
                layer(x, y, z, at, 190, 17 * sc, GOLD, times(EMBER, .9f), 2.0f, 3.8f, 1, 1.9f, 3.0f * sc, 0, 1.5f, radius);
                break;
            case 3: { // saturn: a ring around a core
                Layer ring = layer(x, y, z, at, 170, 27 * sc, c2, times(c2, .5f), 1.7f, 1.9f, 1.09f, 3.2f, 1.8f * sc, 0, .45f, radius);
                ring.shape = 1;
                ring.spread = 0;
                stars(x, y, z, at, 220, 15 * sc, c, radius, 1.7f);
                break;
            }
            case 4: { // palm: a dozen thick comets
                Layer palm = layer(x, y, z, at, 15, 26 * sc, GOLD, EMBER, 2.8f, 2.45f, 1.83f, 2.4f, 3.2f * sc, 0, 1.7f, radius);
                palm.shape = 2;
                palm.spread = .19f;
                layer(x, y, z, at, 90, 9 * sc, c, times(c, .5f), 2.4f, 1.2f, 1, 3.2f, 1.9f * sc, 1, .3f, radius);
                break;
            }
            case 5:   // glitter: a slow cloud of flickering gold
                layer(x, y, z, at, 300, 14 * sc, WHITE, times(GOLD, 1.6f), 2.2f, 3.2f, 1, 2.6f, 1.5f * sc, 1, .12f, radius);
                break;
            default:  // two-colour dahlia: few bright stars with medium tails
                layer(x, y, z, at, 120, 25 * sc, c, times(c2, 2), 2.8f, 2.2f, 1.3f, 3.2f, 1.9f * sc, 0, .8f, radius);
                layer(x, y, z, at, 60, 11 * sc, WHITE, times(WHITE, .5f), 2.4f, 1.3f, 1, 3.2f, 1.9f * sc, 1, .3f, radius);
        }
    }

    /** A few sparks thrown from a point: for a kill. */
    public static void sparks(double x, double y, double z, int argb) {
        if (layers.size() > 60) return;
        float[] c = rgb(argb);
        Layer l = layer(x, y, z, clock, 18, 6.5f, c, times(EMBER, .8f), 2.2f, .5f, 1, 4.2f, 15, 0, .25f, 1);
        l.width = .014f;
        l.trail = .07f;
        l.spread = .55f;
    }

    /** A shock wave that spreads from a point: for a kill. */
    public static void wave(double x, double y, double z, int argb) {
        if (waves.size() >= 6) return;
        Wave w = new Wave();
        w.x = x; w.y = y; w.z = z; w.born = clock; w.color = rgb(argb);
        waves.add(w);
    }

    /** Outlines an entity in light this frame: solid where it is seen, faint where something hides it. */
    public static void outline(Entity entity, int argb) {
        outlines.add(new Outline(entity, argb));
    }

    /** Keeps the outlines that can be in view, the nearest forty of them: each costs drawing its entity twice. */
    private static void nearest() {
        for (Iterator<Outline> it = outlines.iterator(); it.hasNext();) {
            Entity e = it.next().entity;
            float dx = (float) (e.posX - camX), dy = (float) (e.posY + e.height * .5 - camY), dz = (float) (e.posZ - camZ);
            if (dx * dx + dy * dy + dz * dz < 36) continue;
            float w = mvp[3] * dx + mvp[7] * dy + mvp[11] * dz + mvp[15];
            float x = mvp[0] * dx + mvp[4] * dy + mvp[8] * dz + mvp[12], y = mvp[1] * dx + mvp[5] * dy + mvp[9] * dz + mvp[13];
            if (w < .05f || Math.abs(x) > w * 1.25f || Math.abs(y) > w * 1.35f) it.remove();
        }
        if (outlines.size() <= 40) return;
        outlines.sort((a, b) -> Double.compare(a.entity.getDistanceSq(camX, camY, camZ), b.entity.getDistanceSq(camX, camY, camZ)));
        outlines.subList(40, outlines.size()).clear();
    }

    private static float[] rgb(int argb) {
        return new float[]{(argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f};
    }

    private static void stars(double x, double y, double z, double born, int n, float v, float[] c, float radius, float life) {
        layer(x, y, z, born, n, v, c, times(c, .5f), 2.4f, life, 1, 3.2f, 1.9f * radius / 8.4f, 0, .3f, radius);
    }

    /** size is the star's thickness against the menu's ordinary star; trail its tail's length on the menu's scale. */
    private static Layer layer(double x, double y, double z, double born, int n, float v, float[] c, float[] ember, float gain,
            float life, float size, float drag, float fall, int kind, float trail, float radius) {
        Layer l = new Layer();
        l.x = x; l.y = y; l.z = z; l.born = born;
        l.count = Math.min(n, MAX_STARS); l.kind = kind;
        l.speed = v; l.drag = drag; l.fall = fall; l.life = life;
        l.trail = .35f + .5f * trail; l.width = radius * .011f * size; l.gain = gain;
        l.seed = rnd(0, 40); l.spread = .065f;
        l.color = c; l.ember = ember;
        // turned at random, so no two shells show the same pattern
        float a = rnd(0, 6.2832f), b = rnd(0, 6.2832f), t = rnd(.25f, 1.1f);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
        float ct = (float) Math.cos(t), st = (float) Math.sin(t);
        // columns: Ry(b) * Rx(t) * Ry(a)
        float[] m = l.turn;
        m[0] = cb * ca - sb * ct * sa; m[1] = st * sa;  m[2] = -sb * ca - cb * ct * sa;
        m[3] = sb * st;                m[4] = ct;       m[5] = cb * st;
        m[6] = cb * sa + sb * ct * ca; m[7] = -st * ca; m[8] = -sb * sa + cb * ct * ca;
        layers.add(l);
        return l;
    }

    private static void dot(double x, double y, double z, double born, float life, float radius, float[] c, float gain) {
        Dot d = new Dot();
        d.x = x; d.y = y; d.z = z; d.born = born; d.life = life; d.radius = radius; d.color = c; d.gain = gain;
        dots.add(d);
    }

    private static void light(double x, double y, double z, double born, float[] c, float power, float reach) {
        Light l = new Light();
        l.x = x; l.y = y; l.z = z; l.born = born; l.color = c; l.power = power; l.reach = reach;
        lights.add(l);
    }

    private static void advance(Minecraft mc) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min(.1, (now - lastFrame) * 1e-9);
        lastFrame = now;
        if (!mc.isGamePaused()) clock += dt;
        for (Iterator<Layer> it = layers.iterator(); it.hasNext();) {
            Layer l = it.next();
            if (clock > l.born + l.life * 1.08f + l.trail) it.remove();
        }
        for (Iterator<Dot> it = dots.iterator(); it.hasNext();) {
            Dot d = it.next();
            if (clock > d.born + d.life) it.remove();
        }
        for (Iterator<Light> it = lights.iterator(); it.hasNext();) if (clock > it.next().born + 3) it.remove();
        for (Iterator<Wave> it = waves.iterator(); it.hasNext();) if (clock > it.next().born + WAVE_SECONDS) it.remove();
    }

    // ---------- the camera ----------

    private static void capture(Minecraft mc, Framebuffer main) {
        glGetFloatv(GL_MODELVIEW_MATRIX, modelview);
        glGetFloatv(GL_PROJECTION_MATRIX, projection);
        for (int c = 0; c < 4; c++)
            for (int r = 0; r < 4; r++) {
                float s = 0;
                for (int k = 0; k < 4; k++) s += projection[k * 4 + r] * modelview[c * 4 + k];
                mvp[c * 4 + r] = s;
            }
        invertible = invert(mvp, inverse);
        RenderManager camera = mc.getRenderManager();
        camX = camera.viewerPosX; camY = camera.viewerPosY; camZ = camera.viewerPosZ;
        for (Wave w : waves) {
            float dx = (float) (w.x - camX), dy = (float) (w.y - camY), dz = (float) (w.z - camZ);
            float cw = mvp[3] * dx + mvp[7] * dy + mvp[11] * dz + mvp[15];
            w.seen = cw > .05f;
            if (!w.seen) continue;
            w.sx = ((mvp[0] * dx + mvp[4] * dy + mvp[8] * dz + mvp[12]) / cw * .5f + .5f) * main.framebufferWidth;
            w.sy = ((mvp[1] * dx + mvp[5] * dy + mvp[9] * dz + mvp[13]) / cw * .5f + .5f) * main.framebufferHeight;
            w.px = projection[5] * main.framebufferHeight * .5f / cw;
        }
    }

    private static boolean invert(float[] m, float[] out) {
        float[] v = new float[16];
        v[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
        v[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
        v[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
        v[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
        v[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
        v[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
        v[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
        v[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
        v[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
        v[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
        v[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
        v[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
        v[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
        v[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
        v[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
        v[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
        float det = m[0] * v[0] + m[1] * v[4] + m[2] * v[8] + m[3] * v[12];
        if (Math.abs(det) < 1e-20f) return false;
        for (int i = 0; i < 16; i++) out[i] = v[i] / det;
        return true;
    }

    // ---------- targets ----------

    private static Target target(int w, int h, int format, int depth) {
        Target t = new Target();
        t.w = w; t.h = h;
        t.texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, t.texture);
        if (format == GL_RGBA8) glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        else glTexImage2D(GL_TEXTURE_2D, 0, format, w, h, 0, GL_RGBA, GL_FLOAT, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        t.framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, t.framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t.texture, 0);
        if (depth != 0) glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            free(t);
            throw new IllegalStateException("A render target for world effects is not supported");
        }
        return t;
    }

    private static Target free(Target t) {
        if (t != null) {
            glDeleteTextures(t.texture);
            glDeleteFramebuffers(t.framebuffer);
        }
        return null;
    }

    private static void freeTargets() {
        glow = free(glow); mask = free(mask); scene = free(scene);
        for (int i = 0; i < downs.length; i++) downs[i] = free(downs[i]);
        for (int i = 0; i < ups.length; i++) ups[i] = free(ups[i]);
        if (depthTexture != 0) glDeleteTextures(depthTexture);
        depthTexture = 0;
        W = H = 0;
        glowUsed = false;
    }

    /** Frees the targets once nothing has been drawn for a while (called from the menu). */
    static void rest() {
        if (W != 0 && System.nanoTime() - lastFrame > 5_000_000_000L) freeTargets();
    }

    /** Makes the targets fit the game's framebuffer. Call inside begin(). */
    private static void fit(Framebuffer main) {
        if (add == null) init();
        int w = main.framebufferWidth, h = main.framebufferHeight;
        if (w == W && h == H && glow != null) return;
        freeTargets();
        W = w; H = h;
        // the world's depth is copied here, so light can be hidden by the terrain and the ground can be found
        depthTexture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, depthTexture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_NONE);
        glow = target(w, h, GL_RGBA16F, depthTexture);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT);
    }

    private static void init() {
        add = new Program("lake.vert", "fx-add.frag"); add.samplers("uTex");
        light = new Program("lake.vert", "fx-light.frag"); light.samplers("uDepth");
        star = new Program("fx-star.vert", "fx-star.frag");
        dot = new Program("fx-dot.vert", "fx-dot.frag");
        flat = new Program("fx-flat.vert", "fx-flat.frag"); flat.samplers("uTex");
        outline = new Program("lake.vert", "fx-outline.frag"); outline.samplers("uTex");
        wave = new Program("lake.vert", "fx-wave.frag"); wave.samplers("uScene");
        grade = new Program("lake.vert", "fx-grade.frag"); grade.samplers("uScene");
        sky = new Program("fx-sky.vert", "fx-sky.frag");
        down = new Program("lake.vert", "lake-down.frag"); down.samplers("uTex");
        up = new Program("lake.vert", "lake-up.frag"); up.samplers("uTex", "uBase");
        // every star is the same ribbon: its number, how far back along its trail, and the side
        FloatBuffer data = BufferUtils.createFloatBuffer(MAX_STARS * SEGMENTS * 4 * 3);
        for (int i = 0; i < MAX_STARS; i++)
            for (int j = 0; j < SEGMENTS; j++) {
                float b0 = (float) Math.pow(j / (float) SEGMENTS, 1.5), b1 = (float) Math.pow((j + 1) / (float) SEGMENTS, 1.5);
                data.put(i).put(b0).put(-1).put(i).put(b0).put(1).put(i).put(b1).put(1).put(i).put(b1).put(-1);
            }
        data.flip();
        mesh = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, mesh);
        glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glUseProgram(0);
    }

    private static void bind(Target t) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.framebuffer);
        glViewport(0, 0, t.w, t.h);
    }

    private static void texture(int unit, int id) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, id);
    }

    private static void quad() {
        glBegin(GL_QUADS);
        glTexCoord2f(0, 0); glVertex2f(-1, -1);
        glTexCoord2f(1, 0); glVertex2f(1, -1);
        glTexCoord2f(1, 1); glVertex2f(1, 1);
        glTexCoord2f(0, 1); glVertex2f(-1, 1);
        glEnd();
    }

    /** Begins a stretch of plain OpenGL: everything it changes is put back by end(), so the game's own record of the state stays true. */
    private static void begin() {
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glPushClientAttrib(GL_CLIENT_ALL_ATTRIB_BITS);
        glDisable(GL_ALPHA_TEST); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST); glDisable(GL_LIGHTING); glDisable(GL_FOG);
        glDisable(GL_DEPTH_TEST); glDisable(GL_BLEND); glDisable(GL_POLYGON_OFFSET_FILL);
        glDepthMask(false);
        glColorMask(true, true, true, true);
    }

    private static void end(int program) {
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glUseProgram(program);
        glPopClientAttrib();
        glPopAttrib();
    }

    /** The world's depth as it is now, into the glow layer's own. */
    private static void copyDepth(int from) {
        if (!depthChecked) while (glGetError() != GL_NO_ERROR) { }
        glBindFramebuffer(GL_READ_FRAMEBUFFER, from);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, glow.framebuffer);
        glDepthMask(true);
        glBlitFramebuffer(0, 0, W, H, 0, 0, W, H, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        glDepthMask(false);
        glBindFramebuffer(GL_FRAMEBUFFER, from);
        if (!depthChecked) {
            depthChecked = true;
            if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("The world's depth cannot be copied");
        }
    }

    private static void intoGlow() {
        bind(glow);
        if (!glowUsed) {
            glowUsed = true;
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
        }
    }

    // ---------- in the world ----------

    /**
     * Lets something draw into the glow layer as it draws into the world: the overlays whose colour is set to
     * glow. The camera's matrices stay as they are; nothing in the world hides what is drawn. False when the
     * layer is not there.
     */
    public static boolean glow(Minecraft mc, Runnable draw) {
        if (!available(mc)) return false;
        Framebuffer main = mc.getFramebuffer();
        if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != main.framebufferObject) return false;
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        begin();
        try {
            fit(main);
            intoGlow();
            glUseProgram(0);
        } catch (RuntimeException e) {
            fail(e);
            glBindFramebuffer(GL_FRAMEBUFFER, main.framebufferObject);
            return false;
        } finally {
            end(program);
        }
        // the alpha is left at nothing: what is drawn here is in the world already, and only its glow is added
        glColorMask(true, true, true, false);
        try {
            draw.run();
        } finally {
            glColorMask(true, true, true, true);
            glBindFramebuffer(GL_FRAMEBUFFER, main.framebufferObject);
        }
        return true;
    }

    /**
     * At the end of the world pass, before the hand. lightPower is how strongly a burst lights the ground
     * (0 leaves the ground alone).
     */
    public static void world(Minecraft mc, float partial, float lightPower) {
        advance(mc);
        if (!screen(mc)) {
            outlines.clear();
            return;
        }
        Framebuffer main = mc.getFramebuffer();
        capture(mc, main);
        if (!available(mc) || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != main.framebufferObject) {
            outlines.clear();
            return;
        }
        nearest();
        List<Light> lit = new ArrayList<>();
        if (lightPower > 0 && invertible)
            for (Light l : lights) if (clock >= l.born) lit.add(l);
        boolean stars = false;
        for (Layer l : layers) stars |= clock >= l.born;
        for (Dot d : dots) stars |= clock >= d.born;
        if (lit.isEmpty() && !stars && outlines.isEmpty()) return;
        int fb = main.framebufferObject, program = glGetInteger(GL_CURRENT_PROGRAM);
        boolean ready = false;
        begin();
        try {
            fit(main);
            copyDepth(fb);
            if (!lit.isEmpty()) light(lit, lightPower);
            if (stars) stars();
            ready = true;
        } catch (RuntimeException e) {
            fail(e);
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, fb);
            end(program);
        }
        if (ready && !outlines.isEmpty()) {
            try {
                shapes(mc, partial, fb, program);
            } catch (RuntimeException e) {
                fail(e);
            }
        }
        outlines.clear();
    }

    private static float strength(Light l) {
        float age = (float) (clock - l.born);
        return l.power * (float) Math.exp(-age * 1.5f) * Math.min(1, age / .05f);
    }

    /** Lights the world that is already drawn: the picture is multiplied by one plus the light. */
    private static void light(List<Light> lit, float power) {
        lit.sort((a, b) -> Float.compare(strength(b), strength(a)));
        float[] places = new float[16], colors = new float[12];
        for (int i = 0; i < 4 && i < lit.size(); i++) {
            Light l = lit.get(i);
            float s = strength(l) * power * 5;
            places[i * 4] = (float) (l.x - camX); places[i * 4 + 1] = (float) (l.y - camY); places[i * 4 + 2] = (float) (l.z - camZ);
            places[i * 4 + 3] = l.reach;
            colors[i * 3] = l.color[0] * s; colors[i * 3 + 1] = l.color[1] * s; colors[i * 3 + 2] = l.color[2] * s;
        }
        glViewport(0, 0, W, H);
        light.use();
        texture(0, depthTexture);
        glUniformMatrix4fv(light.u("uInverse"), false, inverse);
        glUniform4fv(light.u("uLight"), places);
        glUniform3fv(light.u("uColor"), colors);
        glEnable(GL_BLEND);
        glBlendFunc(GL_DST_COLOR, GL_ONE);
        glUniform1f(light.u("uScale"), 1);
        quad();
        glBlendFunc(GL_ONE, GL_ONE);
        glUniform1f(light.u("uScale"), .03f);
        quad();
        glDisable(GL_BLEND);
    }

    /** The fireworks, into the glow layer: hidden by the terrain, never by the far plane. */
    private static void stars() {
        intoGlow();
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        star.use();
        glUniform2f(star.u("uView"), W, H);
        glBindBuffer(GL_ARRAY_BUFFER, mesh);
        glDisableClientState(GL_COLOR_ARRAY);
        glDisableClientState(GL_NORMAL_ARRAY);
        for (int unit = 1; unit >= 0; unit--) {
            glClientActiveTexture(GL_TEXTURE0 + unit);
            glDisableClientState(GL_TEXTURE_COORD_ARRAY);
        }
        glEnableClientState(GL_VERTEX_ARRAY);
        glVertexPointer(3, GL_FLOAT, 0, 0L);
        for (Layer l : layers) {
            float age = (float) (clock - l.born);
            if (age < 0) continue;
            glUniform3f(star.u("uOrigin"), (float) (l.x - camX), (float) (l.y - camY), (float) (l.z - camZ));
            glUniform1f(star.u("uAge"), age);
            glUniform4f(star.u("uMotion"), l.speed, l.drag, l.fall, l.life);
            glUniform4f(star.u("uLook"), l.trail, l.width, l.kind, l.gain);
            glUniform4f(star.u("uShell"), l.count, l.shape, l.seed, l.spread);
            glUniformMatrix3fv(star.u("uTurn"), false, l.turn);
            glUniform3f(star.u("uColor"), l.color[0], l.color[1], l.color[2]);
            glUniform3f(star.u("uEmber"), l.ember[0], l.ember[1], l.ember[2]);
            glDrawArrays(GL_QUADS, 0, l.count * SEGMENTS * 4);
        }
        glDisableClientState(GL_VERTEX_ARRAY);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        dot.use();
        glUniform2f(dot.u("uView"), W, H);
        for (Dot d : dots) {
            float age = (float) (clock - d.born);
            if (age < 0) continue;
            float left = 1 - age / d.life, k = d.gain * left * left;
            glUniform3f(dot.u("uOrigin"), (float) (d.x - camX), (float) (d.y - camY), (float) (d.z - camZ));
            glUniform1f(dot.u("uRadius"), d.radius * (1 + .35f * (1 - left)));
            glUniform3f(dot.u("uColor"), d.color[0] * k, d.color[1] * k, d.color[2] * k);
            glBegin(GL_QUADS);
            glVertex2f(-1, -1); glVertex2f(1, -1); glVertex2f(1, 1); glVertex2f(-1, 1);
            glEnd();
        }
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
    }

    private static boolean shaping;

    /** True while entities are drawn as flat shapes: their layers (armour, what they hold) are part of the shape. */
    public static boolean shaping() { return shaping; }

    /**
     * The outlines. Each entity is drawn as a flat shape into a mask that shares the world's depth: faint all
     * over first, then solid where the world does not hide it. The line around the shapes goes into the glow layer.
     * The entities are drawn by the game's own code, so the state is set through GlStateManager here.
     */
    private static void shapes(Minecraft mc, float partial, int fb, int program) {
        if (mask == null) {
            int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
            mask = target(W, H, GL_RGBA8, depthTexture);
            glBindTexture(GL_TEXTURE_2D, bound);
        }
        RenderManager manager = mc.getRenderManager();
        glBindFramebuffer(GL_FRAMEBUFFER, mask.framebuffer);
        GlStateManager.clearColor(0, 0, 0, 0);
        GlStateManager.clear(GL_COLOR_BUFFER_BIT);
        GlStateManager.disableBlend();
        GlStateManager.disableFog();
        GlStateManager.depthMask(false);
        flat.use();
        manager.setRenderOutlines(true);
        shaping = true;
        try {
            GlStateManager.disableDepth();
            for (Outline o : outlines) shape(manager, o, partial, .3f);
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL_LEQUAL);
            GlStateManager.enablePolygonOffset();
            GlStateManager.doPolygonOffset(-1, -6);
            for (Outline o : outlines) shape(manager, o, partial, 1);
        } finally {
            shaping = false;
            manager.setRenderOutlines(false);
            glUseProgram(program);
            GlStateManager.doPolygonOffset(0, 0);
            GlStateManager.disablePolygonOffset();
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL_LEQUAL);
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableAlpha();
            GlStateManager.disableLighting();
            GlStateManager.color(1, 1, 1, 1);
            mc.entityRenderer.disableLightmap();
            glBindFramebuffer(GL_FRAMEBUFFER, fb);
        }
        begin();
        try {
            intoGlow();
            outline.use();
            texture(0, mask.texture);
            glUniform2f(outline.u("uTexel"), 1f / W, 1f / H);
            glUniform1f(outline.u("uWidth"), Math.max(1.5f, H / 500f));
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE);
            quad();
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, fb);
            end(program);
        }
    }

    private static void shape(RenderManager manager, Outline o, float partial, float seen) {
        if (o.entity.isDead) return;
        glUniform4f(flat.u("uColor"), (o.argb >> 16 & 255) / 255f, (o.argb >> 8 & 255) / 255f, (o.argb & 255) / 255f, seen);
        manager.renderEntitySimple(o.entity, partial);
        // an entity's own drawing may leave these changed
        GlStateManager.disableBlend();
        GlStateManager.depthMask(false);
        if (seen < 1) GlStateManager.disableDepth();
        else {
            GlStateManager.enableDepth();
            GlStateManager.depthFunc(GL_LEQUAL);
        }
    }

    /** The night sky, in place of the game's stars. Called while the sky is drawn, turned as the stars are. */
    public static boolean sky(Minecraft mc, float brightness, float band, float angle) {
        if (!available(mc) || brightness <= 0) return false;
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        begin();
        try {
            if (add == null) init();
            sky.use();
            glUniform1f(sky.u("uTime"), (float) (clock % 3600));
            glUniform1f(sky.u("uBright"), brightness);
            glUniform1f(sky.u("uBand"), band);
            glUniform1f(sky.u("uHeight"), mc.getFramebuffer().framebufferHeight);
            double a = angle * 2 * Math.PI;
            glUniform3f(sky.u("uUp"), 0, (float) Math.cos(a), (float) -Math.sin(a));
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE);
            float r = 30;
            glBegin(GL_QUADS);
            for (int axis = 0; axis < 3; axis++)
                for (int side = -1; side <= 1; side += 2)
                    for (int corner = 0; corner < 4; corner++) {
                        float u = corner == 0 || corner == 3 ? -r : r, v = corner < 2 ? -r : r, w = side * r;
                        if (axis == 0) glVertex3f(w, u, v);
                        else if (axis == 1) glVertex3f(u, w, v);
                        else glVertex3f(u, v, w);
                    }
            glEnd();
            return true;
        } catch (RuntimeException e) {
            fail(e);
            return false;
        } finally {
            end(program);
        }
    }

    // ---------- over the picture ----------

    /** Called when the game has cleared the depth for the hand: from here on the depth holds the hand alone. */
    public static void handCleared() { handCleared = true; }

    private static final float WAVE_SECONDS = .5f, WAVE_BLOCKS = 2.6f;

    /**
     * Once the world is drawn. bloom is how strong the glow is (1 as designed). tone is null, or the tint's
     * red, green and blue, then toning, contrast, saturation and vignette.
     */
    public static void post(Minecraft mc, float bloom, float[] tone) {
        boolean shine = glowUsed, hand = handCleared;
        handCleared = false;
        boolean ripple = false;
        for (Wave w : waves) ripple |= w.seen;
        if (!screen(mc) || !(shine || ripple || tone != null)) {
            glowUsed = false;
            return;
        }
        Framebuffer main = mc.getFramebuffer();
        int fb = main.framebufferObject, program = glGetInteger(GL_CURRENT_PROGRAM);
        begin();
        try {
            if (shine && W == main.framebufferWidth && H == main.framebufferHeight) {
                if (hand) hideBehindHand(fb);
                bloom();
                glBindFramebuffer(GL_FRAMEBUFFER, fb);
                glViewport(0, 0, W, H);
                glEnable(GL_BLEND);
                glBlendFunc(GL_ONE, GL_ONE);
                add.use();
                texture(0, glow.texture);
                glUniform1f(add.u("uGain"), 1);
                glUniform1f(add.u("uOwn"), 1);
                quad();
                texture(0, ups[0].texture);
                glUniform1f(add.u("uGain"), 1.5f * bloom);
                glUniform1f(add.u("uOwn"), 0);
                quad();
                glDisable(GL_BLEND);
            }
            if (ripple || tone != null) {
                if (add == null) init();
                int w = main.framebufferWidth, h = main.framebufferHeight;
                if (scene == null || scene.w != w || scene.h != h) {
                    scene = free(scene);
                    scene = target(w, h, GL_RGBA8, 0);
                }
                glViewport(0, 0, w, h);
                if (ripple) {
                    copy(fb, w, h);
                    ripples(w, h);
                }
                if (tone != null) {
                    copy(fb, w, h);
                    grade.use();
                    texture(0, scene.texture);
                    glUniform3f(grade.u("uTint"), tone[0], tone[1], tone[2]);
                    glUniform4f(grade.u("uGrade"), tone[3], tone[4], tone[5], tone[6]);
                    glUniform1f(grade.u("uAspect"), w / (float) h);
                    quad();
                }
            }
        } catch (RuntimeException e) {
            fail(e);
        } finally {
            glowUsed = false;
            glBindFramebuffer(GL_FRAMEBUFFER, fb);
            end(program);
        }
    }

    /** The picture as it is now, into the scene target, for a pass that reads it and writes it back. */
    private static void copy(int fb, int w, int h) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, fb);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, scene.framebuffer);
        glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, fb);
    }

    private static void ripples(int w, int h) {
        wave.use();
        texture(0, scene.texture);
        glUniform2f(wave.u("uView"), w, h);
        glEnable(GL_SCISSOR_TEST);
        for (Wave v : waves) {
            if (!v.seen) continue;
            float t = Math.max(0, Math.min(1, (float) (clock - v.born) / WAVE_SECONDS));
            // out fast, then slowing; gone as it stops
            float grown = 1 - (1 - t) * (1 - t) * (1 - t);
            float radius = WAVE_BLOCKS * grown * v.px, thick = Math.max(5, radius * .16f), strong = (1 - t) * (1 - t);
            int reach = (int) Math.ceil(radius + thick * 3);
            int x0 = Math.max(0, (int) v.sx - reach), y0 = Math.max(0, (int) v.sy - reach);
            int x1 = Math.min(w, (int) v.sx + reach), y1 = Math.min(h, (int) v.sy + reach);
            if (x1 <= x0 || y1 <= y0) continue;
            glScissor(x0, y0, x1 - x0, y1 - y0);
            glUniform4f(wave.u("uRing"), v.sx, v.sy, radius, thick);
            glUniform4f(wave.u("uTone"), v.color[0], v.color[1], v.color[2], strong);
            quad();
        }
        glDisable(GL_SCISSOR_TEST);
    }

    /** Takes the light away where the hand is in front of it: the hand was drawn after the light. */
    private static void hideBehindHand(int fb) {
        copyDepth(fb);
        bind(glow);
        glUseProgram(0);
        glMatrixMode(GL_PROJECTION); glPushMatrix(); glLoadIdentity();
        glMatrixMode(GL_MODELVIEW); glPushMatrix(); glLoadIdentity();
        for (int unit = 1; unit >= 0; unit--) {
            glActiveTexture(GL_TEXTURE0 + unit);
            glDisable(GL_TEXTURE_2D);
        }
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_GREATER);
        glColor4f(0, 0, 0, 1);
        glBegin(GL_QUADS);
        glVertex3f(-1, -1, 1); glVertex3f(1, -1, 1); glVertex3f(1, 1, 1); glVertex3f(-1, 1, 1);
        glEnd();
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION); glPopMatrix();
        glMatrixMode(GL_MODELVIEW); glPopMatrix();
    }

    /** Blurs the glow layer: down through ever smaller targets, and back up, each level mixed with the one above. */
    private static void bloom() {
        if (downs[0] == null) {
            int w = W, h = H;
            for (int i = 0; i < LEVELS; i++) {
                w = Math.max(2, w >> 1); h = Math.max(2, h >> 1);
                downs[i] = target(w, h, GL_RGBA16F, 0);
                if (i < LEVELS - 1) ups[i] = target(w, h, GL_RGBA16F, 0);
            }
        }
        down.use();
        int source = glow.texture, sw = W, sh = H;
        for (int i = 0; i < LEVELS; i++) {
            bind(downs[i]);
            texture(0, source);
            glUniform2f(down.u("uTexel"), .5f / sw, .5f / sh);
            quad();
            source = downs[i].texture; sw = downs[i].w; sh = downs[i].h;
        }
        up.use();
        glUniform1f(up.u("uMix"), .5f);
        Target sum = downs[LEVELS - 1];
        for (int i = LEVELS - 2; i >= 0; i--) {
            bind(ups[i]);
            texture(1, downs[i].texture);
            texture(0, sum.texture);
            glUniform2f(up.u("uTexel"), .5f / sum.w, .5f / sum.h);
            quad();
            sum = ups[i];
        }
    }
}
