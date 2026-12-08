package cn.hanabi.ui;

import static org.lwjgl.opengl.ARBFramebufferObject.*;
import static org.lwjgl.opengl.GL20.*;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.renderer.OpenGlHelper;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;

/**
 * The menu background: a lake at night with fireworks over it, rendered live (shaders: lake*.frag).
 * Per frame: firework trails fade and gain this frame's streaks; the sky is drawn with the trails
 * and particles; a wave simulation moves the lake; the scene joins sky and reflection; bloom, then
 * tone mapping onto the screen. Everything before the last step is linear HDR in half-float targets.
 */
final class LakeScene {
    private LakeScene() {}

    private static final float HY = .56f, T = .45f, CAMH = 1, HYN = HY * 2 - 1, GRAV = 6, BLOOM = .09f;
    private static final int SIM = 512, MAXP = 26000, STRIDE = 13, KINDS = 8, GL_RGBA16F = 0x881A, MAX_HEIGHT = 1440;
    private static final float[] REGION = {-9, 1.8f, 18, 18};
    private static final float[][] PAL = {
            {1, .70f, .28f}, {1, .26f, .14f}, {1, .40f, .62f},
            {.30f, .80f, 1}, {.58f, .42f, 1}, {.36f, 1, .62f}, {1, .93f, .80f}};
    private static final float[] GOLD = PAL[0], WHITE = PAL[6], EMBER = {1, .22f, .06f};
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

    private static boolean failed;
    private static Program sky, decay, sim, scene, down, up, composite, point;
    private static Target skyT, sceneT, trailA, trailB, simA, simB;
    private static final Target[] levels = new Target[6], ups = new Target[5];
    private static int W, H, vbo;
    private static float aspect = 1, simClock, showIn = 1.2f, rippleClock;
    private static double time;
    private static long lastFrame;
    private static float pointerU = -1, pointerV = -1, rippleU = -1, rippleV = -1;
    private static final float[] drops = new float[32 * 4];
    private static int dropCount;
    private static final float[][] lights = new float[4][6];   // x, y, intensity, r, g, b
    private static float[] vertexData;
    private static FloatBuffer vertexBuffer;

    static boolean available() {
        if (failed || !OpenGlHelper.shadersSupported) return false;
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL30 || (caps.GL_ARB_framebuffer_object && caps.GL_ARB_texture_float && caps.GL_ARB_shader_texture_lod);
    }

    // ---------- particles ----------

    private static final float[] X = new float[MAXP], Y = new float[MAXP], Z = new float[MAXP],
            PX = new float[MAXP], PY = new float[MAXP], PZ = new float[MAXP],
            VX = new float[MAXP], VY = new float[MAXP], VZ = new float[MAXP],
            LIFE = new float[MAXP], SPAN = new float[MAXP],
            CR = new float[MAXP], CG = new float[MAXP], CB = new float[MAXP],
            ER = new float[MAXP], EG = new float[MAXP], EB = new float[MAXP],
            SIZE = new float[MAXP], DRAG = new float[MAXP], FALL = new float[MAXP], TRAIL = new float[MAXP], SCALE = new float[MAXP];
    private static final float[][] FIELDS = {X, Y, Z, PX, PY, PZ, VX, VY, VZ, LIFE, SPAN, CR, CG, CB, ER, EG, EB, SIZE, DRAG, FALL, TRAIL, SCALE};
    // flag: 0 star, 1 flickering star, 2 rising shell, 3 comet (sheds embers), 4 crackles at the end, 5 splits in four, 6 soft flash or smoke
    private static final byte[] FLAG = new byte[MAXP], KIND = new byte[MAXP], COLOR = new byte[MAXP];
    private static int count;

    private interface Direction {
        void at(float dx, float dy, float dz);
    }

    private static float rnd(float a, float b) { return a + RANDOM.nextFloat() * (b - a); }

    private static int spawn(float x, float y, float z, float vx, float vy, float vz, float life, float[] c, float gain,
            float[] e, float emberGain, float size, float drag, float fall, int flag, float trail) {
        if (count >= MAXP) return -1;
        int i = count++;
        X[i] = PX[i] = x; Y[i] = PY[i] = y; Z[i] = PZ[i] = z;
        VX[i] = vx; VY[i] = vy; VZ[i] = vz;
        LIFE[i] = SPAN[i] = life;
        CR[i] = c[0] * gain; CG[i] = c[1] * gain; CB[i] = c[2] * gain;
        ER[i] = e[0] * emberGain; EG[i] = e[1] * emberGain; EB[i] = e[2] * emberGain;
        SIZE[i] = size; DRAG[i] = drag; FALL[i] = fall; FLAG[i] = (byte) flag; TRAIL[i] = trail;
        return i;
    }

    /** Fibonacci sphere: evenly spread directions, so a burst is a clean shell and not a cloud. */
    private static void shell(int n, Direction fn) {
        float a = rnd(0, 6.2832f), b = rnd(0, 6.2832f);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
        for (int i = 0; i < n; i++) {
            float y = 1 - 2 * (i + .5f) / n, r = (float) Math.sqrt(1 - y * y), p = i * 2.39996323f;
            float x = r * (float) Math.cos(p), z = r * (float) Math.sin(p), y2 = y * ca - z * sa, z2 = y * sa + z * ca;
            fn.at(x * cb + z2 * sb, y2, -x * sb + z2 * cb);
        }
    }

    private static void light(float x, float y, float z, float[] c, float power) {
        float[] weakest = lights[0];
        for (float[] l : lights) if (l[2] < weakest[2]) weakest = l;
        weakest[0] = x / (z * aspect * T); weakest[1] = HYN + y / (z * T); weakest[2] = power;
        weakest[3] = c[0]; weakest[4] = c[1]; weakest[5] = c[2];
    }

    /** One layer of stars: n of them at speed v. Drag is high, so they punch outward, hang, then fall. */
    private static void stars(float x, float y, float z, int n, float v, float[] c, float[] e, float emberGain, float gain,
            float life, float size, float drag, float fall, int flag, float trail) {
        shell(n, (dx, dy, dz) -> {
            float s = v * rnd(.955f, 1.02f);
            spawn(x, y, z, dx * s, dy * s, dz * s, life * rnd(.9f, 1.08f), c, gain, e, emberGain, size, drag, fall, flag, trail);
        });
    }

    private static void stars(float x, float y, float z, int n, float v, float[] c, float life) {
        stars(x, y, z, n, v, c, c, .5f, 2.4f, life, .115f, 3.2f, 1.9f, 0, .3f);
    }

    private static void explode(float x, float y, float z, int kind, int colorIndex, float sc) {
        float[] c = PAL[colorIndex % PAL.length], c2 = PAL[(colorIndex + 3) % PAL.length];
        light(x, y, z, c, 1.1f * sc);
        spawn(x, y, z, 0, 0, 0, .10f, c, 1.6f, c, 1.6f, 3 * sc, 0, 0, 6, 0);          // flash
        spawn(x, y, z, 0, .5f, 0, 2.6f, c, .085f, c, .085f, 13 * sc, 0, 0, 6, 0);     // lit smoke
        switch (kind) {
            case 0:   // peony: a clean shell and a core in another colour
                stars(x, y, z, 340, 27 * sc, c, 1.9f);
                stars(x, y, z, 110, 12 * sc, c2, 1.5f);
                break;
            case 1:   // chrysanthemum: long tails that end in white crackle
                stars(x, y, z, 260, 26 * sc, c, WHITE, 1.2f, 2.4f, 2.1f, .115f, 3.2f, 1.9f, 4, 1.1f);
                break;
            case 2:   // willow: gold tails that hang down almost to the water
                stars(x, y, z, 190, 17 * sc, GOLD, EMBER, .9f, 2.0f, 3.8f, .115f, 1.9f, 3.0f, 3, 1.5f);
                break;
            case 3: { // saturn: a ring around a core
                float a = rnd(0, 6.2832f), tilt = rnd(.25f, 1.1f);
                float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt), ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                for (int i = 0; i < 170; i++) {
                    float t = i / 170f * 6.2832f, rx = (float) Math.cos(t), rz = (float) Math.sin(t), ry = rz * st, rz2 = rz * ct, v = 27 * sc;
                    spawn(x, y, z, (rx * ca + rz2 * sa) * v, ry * v, (-rx * sa + rz2 * ca) * v, rnd(1.8f, 2.0f), c2, 2.6f, c2, .5f, .125f, 3.2f, 1.8f, 0, .45f);
                }
                stars(x, y, z, 220, 15 * sc, c, 1.7f);
                break;
            }
            case 4:   // palm: a dozen thick comets
                shell(15, (dx, dy, dz) -> {
                    float v = rnd(21, 26) * sc;
                    spawn(x, y, z, dx * v, Math.abs(dy) * v * .7f + 4, dz * v, rnd(2.2f, 2.7f), GOLD, 2.8f, EMBER, 1.0f, .21f, 2.4f, 3.2f, 3, 1.7f);
                });
                stars(x, y, z, 90, 9 * sc, c, c, .5f, 2.4f, 1.2f, .115f, 3.2f, 1.9f, 1, .3f);
                break;
            case 5:   // crossette: each star splits in four halfway
                stars(x, y, z, 54, 24 * sc, c, c, .5f, 2.8f, 1.25f, .15f, 3.2f, 1.9f, 5, .7f);
                break;
            case 6:   // glitter: a slow cloud of flickering gold
                stars(x, y, z, 300, 14 * sc, WHITE, GOLD, 1.6f, 2.2f, 3.2f, .115f, 2.6f, 1.5f, 1, .12f);
                break;
            default:  // two-colour dahlia: few bright stars with medium tails
                stars(x, y, z, 120, 25 * sc, c, c2, 2.0f, 2.8f, 2.2f, .15f, 3.2f, 1.9f, 0, .8f);
                stars(x, y, z, 60, 11 * sc, WHITE, WHITE, .5f, 2.4f, 1.3f, .115f, 3.2f, 1.9f, 1, .3f);
        }
    }

    /** Sends a shell up from the water to burst at (x, y, z). */
    private static void launch(float x, float y, float z) {
        float t = rnd(1.05f, 1.45f), y0 = -CAMH;
        int i = spawn(x * .94f + rnd(-1, 1), y0, z, x * .06f / t, (y - y0) / t + .5f * GRAV * t, 0, t, GOLD, 1.5f, GOLD, 1.5f, .12f, 0, GRAV, 2, .55f);
        if (i < 0) return;
        KIND[i] = (byte) RANDOM.nextInt(KINDS);
        COLOR[i] = (byte) RANDOM.nextInt(PAL.length);
        SCALE[i] = rnd(.8f, 1.2f);
    }

    /** u, v: a point on screen from the top left, 0..1. */
    private static void launchAt(float u, float v) {
        v = Math.min(v, 1 - HY - .035f);
        float z = rnd(40, 70), nx = u * 2 - 1, ny = 1 - v * 2;
        launch(nx * z * aspect * T, (ny - HYN) * z * T, z);
    }

    /** A drop into the wave simulation where the screen point meets the lake. */
    private static boolean drop(float u, float v, float strength, float radius) {
        float ny = 1 - v * 2;
        if (ny >= HYN - .01f) return false;
        float z = CAMH / ((HYN - ny) * T), x = (u * 2 - 1) * aspect * T * z;
        float su = (x - REGION[0]) / REGION[2], sv = (z - REGION[1]) / REGION[3];
        if (su < 0 || su > 1 || sv < 0 || sv > 1) return false;
        if (dropCount < 32) {
            int o = dropCount++ * 4;
            drops[o] = su; drops[o + 1] = sv; drops[o + 2] = strength; drops[o + 3] = radius;
        }
        return true;
    }

    private static void step(float dt) {
        for (int i = 0; i < count;) {
            LIFE[i] -= dt;
            int f = FLAG[i];
            boolean dead = LIFE[i] <= 0;
            if (f == 5 && LIFE[i] < SPAN[i] * .5f) {
                float vx = VX[i], vy = VY[i], l = (float) Math.hypot(vx, vy);
                if (l == 0) l = 1;
                float ux = -vy / l, uy = vx / l;
                float[] c = {CR[i] / 2.8f, CG[i] / 2.8f, CB[i] / 2.8f};
                for (int k = 0; k < 4; k++) {
                    float a = k * 1.5708f + .785f, ca = (float) Math.cos(a) * 9, sa = (float) Math.sin(a) * 9;
                    spawn(X[i], Y[i], Z[i], ux * ca + vx / l * sa, uy * ca + vy / l * sa, 0, rnd(.7f, .85f), c, 2.6f, c, .4f, .12f, 3.0f, 1.6f, 0, .8f);
                }
                LIFE[i] = 0;
            }
            if (dead || LIFE[i] <= 0 || Y[i] < -CAMH - .2f) {
                if (f == 2 && dead) explode(X[i], Y[i], Z[i], KIND[i], COLOR[i], SCALE[i]);
                else if (f == 4 && dead)
                    for (int k = 0; k < 2; k++)
                        spawn(X[i], Y[i], Z[i], rnd(-1.5f, 1.5f), rnd(-1.5f, 1.5f), rnd(-1.5f, 1.5f), rnd(.2f, .55f), WHITE, 2.4f, GOLD, 1.2f, .1f, 3, 1, 1, 0);
                int last = --count;
                if (i != last) {
                    for (float[] field : FIELDS) field[i] = field[last];
                    FLAG[i] = FLAG[last]; KIND[i] = KIND[last]; COLOR[i] = COLOR[last];
                }
                continue;
            }
            PX[i] = X[i]; PY[i] = Y[i]; PZ[i] = Z[i];
            float d = (float) Math.exp(-DRAG[i] * dt);
            VX[i] *= d; VY[i] = VY[i] * d - FALL[i] * dt; VZ[i] *= d;
            X[i] += VX[i] * dt; Y[i] += VY[i] * dt; Z[i] += VZ[i] * dt;
            if (f == 2) X[i] += (float) Math.sin(LIFE[i] * 23 + i) * .5f * dt;      // a rising shell sways a little
            else if (f == 3 && RANDOM.nextFloat() < 34 * dt)                       // a comet sheds embers
                spawn(X[i], Y[i], Z[i], VX[i] * .1f + rnd(-.25f, .25f), VY[i] * .1f + rnd(-.25f, .25f), VZ[i] * .1f,
                        rnd(.5f, 1.2f), GOLD, 1.3f, EMBER, .4f, .085f, 2, 1.0f, 1, 0);
            i++;
        }
        float fade = (float) Math.exp(-dt * 2.4f);
        for (float[] l : lights) l[2] *= fade;
    }

    private static final float[] CORNERS = {-1, -1, 1, -1, 1, 1, -1, 1};

    /** Four vertices per particle: position and corner x, previous position and corner y, colour and size, trail. */
    private static void upload() {
        if (count == 0) return;
        if (vertexData == null) {
            vertexData = new float[MAXP * 4 * STRIDE];
            vertexBuffer = BufferUtils.createFloatBuffer(vertexData.length);
        }
        float[] d = vertexData;
        int o = 0;
        for (int i = 0; i < count; i++) {
            float k = LIFE[i] / SPAN[i], r, g, b;
            int f = FLAG[i];
            if (f == 6) { r = CR[i] * k; g = CG[i] * k; b = CB[i] * k; }
            else {
                // white hot at birth, then its own colour, going out quickly in the last quarter
                float br = (k < .28f ? (float) Math.pow(k / .28f, 1.5) : 1) * (1 + 1.4f * Math.max(0, (k - .84f) / .16f));
                if ((f == 1 || (f == 4 && k < .35f)) && RANDOM.nextBoolean()) br *= .1f;
                float m = k * k * (3 - 2 * k);
                r = (ER[i] + (CR[i] - ER[i]) * m) * br; g = (EG[i] + (CG[i] - EG[i]) * m) * br; b = (EB[i] + (CB[i] - EB[i]) * m) * br;
                float wh = Math.max(0, (k - .88f) / .12f) * .65f, mx = Math.max(r, Math.max(g, b));
                r += (mx - r) * wh; g += (mx - g) * wh; b += (mx - b) * wh;
            }
            for (int corner = 0; corner < 4; corner++) {
                d[o] = X[i]; d[o + 1] = Y[i]; d[o + 2] = Z[i]; d[o + 3] = CORNERS[corner * 2];
                d[o + 4] = PX[i]; d[o + 5] = PY[i]; d[o + 6] = PZ[i]; d[o + 7] = CORNERS[corner * 2 + 1];
                d[o + 8] = r; d[o + 9] = g; d[o + 10] = b; d[o + 11] = SIZE[i]; d[o + 12] = TRAIL[i];
                o += STRIDE;
            }
        }
        vertexBuffer.clear();
        vertexBuffer.put(d, 0, o).flip();
        if (vbo == 0) vbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, vertexBuffer, GL_STREAM_DRAW);
    }

    private static void drawPoints(float gain, float size, float trailMode) {
        if (count == 0) return;
        point.use();
        glUniform1f(point.u("uAspect"), aspect); glUniform1f(point.u("uT"), T); glUniform1f(point.u("uHyN"), HYN);
        glUniform1f(point.u("uPx"), H / (2 * T)); glUniform1f(point.u("uGain"), gain); glUniform1f(point.u("uSize"), size);
        glUniform1f(point.u("uTrailMode"), trailMode); glUniform2f(point.u("uRes"), W, H);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        int stride = STRIDE * 4;
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glDisableClientState(GL_COLOR_ARRAY);
        glDisableClientState(GL_NORMAL_ARRAY);
        glEnableClientState(GL_VERTEX_ARRAY);
        glVertexPointer(4, GL_FLOAT, stride, 0L);
        for (int unit = 0; unit < 3; unit++) {
            glClientActiveTexture(GL_TEXTURE0 + unit);
            glEnableClientState(GL_TEXTURE_COORD_ARRAY);
            glTexCoordPointer(unit == 2 ? 1 : 4, GL_FLOAT, stride, 16L + unit * 16L);
        }
        glDrawArrays(GL_QUADS, 0, count * 4);
        for (int unit = 2; unit >= 0; unit--) {
            glClientActiveTexture(GL_TEXTURE0 + unit);
            glDisableClientState(GL_TEXTURE_COORD_ARRAY);
        }
        glDisableClientState(GL_VERTEX_ARRAY);
        glDisable(GL_BLEND);
    }

    // ---------- targets ----------

    private static Target target(int w, int h, boolean mips) {
        Target t = new Target();
        t.w = w; t.h = h;
        t.texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, t.texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, w, h, 0, GL_RGBA, GL_FLOAT, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, mips ? GL_LINEAR_MIPMAP_LINEAR : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        if (mips) glGenerateMipmap(GL_TEXTURE_2D);
        t.framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, t.framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t.texture, 0);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            free(t);
            throw new IllegalStateException("Half-float render targets are not supported");
        }
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        return t;
    }

    private static Target free(Target t) {
        if (t != null) {
            glDeleteTextures(t.texture);
            glDeleteFramebuffers(t.framebuffer);
        }
        return null;
    }

    private static void freeScreenTargets() {
        skyT = free(skyT); sceneT = free(sceneT); trailA = free(trailA); trailB = free(trailB);
        for (int i = 0; i < levels.length; i++) levels[i] = free(levels[i]);
        for (int i = 0; i < ups.length; i++) ups[i] = free(ups[i]);
        W = H = 0;
    }

    private static void resize(int w, int h) {
        freeScreenTargets();
        W = w; H = h;
        skyT = target(w, h, true);      // blur levels: the reflection picks one by roughness
        sceneT = target(w, h, false);
        trailA = target(w, h, false);
        trailB = target(w, h, false);
        for (int i = 0; i < 6; i++) {
            w = Math.max(2, w >> 1); h = Math.max(2, h >> 1);
            levels[i] = target(w, h, false);
            if (i < 5) ups[i] = target(w, h, false);
        }
    }

    private static void init() {
        sky = new Program("lake.vert", "lake-sky.frag"); sky.samplers("uTrail");
        decay = new Program("lake.vert", "lake-decay.frag"); decay.samplers("uPrev");
        sim = new Program("lake.vert", "lake-sim.frag"); sim.samplers("uPrev");
        scene = new Program("lake.vert", "lake-scene.frag"); scene.samplers("uSky", "uSim");
        down = new Program("lake.vert", "lake-down.frag"); down.samplers("uTex");
        up = new Program("lake.vert", "lake-up.frag"); up.samplers("uTex", "uBase");
        composite = new Program("lake.vert", "lake-composite.frag"); composite.samplers("uScene", "uBloom");
        point = new Program("lake-point.vert", "lake-point.frag");
        simA = target(SIM, SIM, false);
        simB = target(SIM, SIM, false);
    }

    private static void bind(Target t) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.framebuffer);
        glViewport(0, 0, t.w, t.h);
    }

    private static void texture(int unit, Target t) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, t.texture);
    }

    private static void quad() {
        glBegin(GL_QUADS);
        glTexCoord2f(0, 0); glVertex2f(-1, -1);
        glTexCoord2f(1, 0); glVertex2f(1, -1);
        glTexCoord2f(1, 1); glVertex2f(1, 1);
        glTexCoord2f(0, 1); glVertex2f(-1, 1);
        glEnd();
    }

    // ---------- input ----------

    /** Where the pointer is, from the top left, 0..1. Moving across the water leaves ripples. */
    static void pointer(float u, float v) {
        pointerU = u;
        pointerV = v;
    }

    /** A click on the background: a firework where the sky was clicked, a splash on the water. */
    static void poke(float u, float v) {
        if (W == 0) return;
        if (v < 1 - HY - .008f) launchAt(u, v);
        else drop(u, v, 1.5f, 4);
    }

    // ---------- frame ----------

    /** Draws the scene over the whole viewport of the framebuffer bound for drawing. False when it is unavailable. */
    static boolean draw() {
        WorldFx.rest();
        if (!available()) return false;
        int drawTo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), readFrom = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        int vx, vy, vw, vh;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            java.nio.IntBuffer v = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, v);
            vx = v.get(0); vy = v.get(1); vw = v.get(2); vh = v.get(3);
        }
        if (vw < 2 || vh < 2) return false;
        glPushAttrib(GL_ALL_ATTRIB_BITS);
        glPushClientAttrib(GL_CLIENT_ALL_ATTRIB_BITS);
        try {
            glDisable(GL_DEPTH_TEST); glDisable(GL_ALPHA_TEST); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST);
            glDisable(GL_BLEND); glDisable(GL_LIGHTING); glDisable(GL_FOG);
            glDepthMask(false);
            glColorMask(true, true, true, true);
            if (sky == null) init();
            float fit = Math.min(1, MAX_HEIGHT / (float) vh);
            int w = Math.max(2, Math.round(vw * fit)), h = Math.max(2, Math.round(vh * fit));
            if (w != W || h != H) resize(w, h);
            aspect = W / (float) H;

            long now = System.nanoTime();
            float dt = lastFrame == 0 || now - lastFrame > 250_000_000L ? 1 / 60f : Math.min(.05f, (now - lastFrame) * 1e-9f);
            lastFrame = now;
            time += dt;
            float t = (float) time;
            advance(dt);
            upload();

            // 1. afterglow: fade what is there, then add the streak each star drew this frame
            decay.use(); bind(trailB); texture(0, trailA);
            glUniform3f(decay.u("uDecay"), (float) Math.exp(-dt * 2.7), (float) Math.exp(-dt * 3.6), (float) Math.exp(-dt * 4.8));
            quad();
            drawPoints(.5f, .8f, 1);
            Target swap = trailA; trailA = trailB; trailB = swap;

            // 2. sky
            sky.use(); bind(skyT); texture(0, trailA);
            glUniform2f(sky.u("uRes"), W, H); glUniform1f(sky.u("uTime"), t);
            glUniform1f(sky.u("uHy"), HY); glUniform1f(sky.u("uAspect"), aspect);
            float[] positions = new float[12], colors = new float[12];
            for (int i = 0; i < 4; i++) {
                System.arraycopy(lights[i], 0, positions, i * 3, 3);
                System.arraycopy(lights[i], 3, colors, i * 3, 3);
            }
            glUniform3fv(sky.u("uLPos"), positions); glUniform3fv(sky.u("uLCol"), colors);
            quad();
            drawPoints(1, 1, 0);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, skyT.texture);
            glGenerateMipmap(GL_TEXTURE_2D);

            // 3. the water, stepped at a fixed 60 Hz
            simClock = Math.min(simClock + dt, .05f);
            sim.use();
            glUniform2f(sim.u("uTexel"), 1f / SIM, 1f / SIM);
            while (simClock >= 1 / 60f) {
                simClock -= 1 / 60f;
                bind(simB); texture(0, simA);
                float[] batch = new float[32];
                int n = Math.min(8, dropCount);
                System.arraycopy(drops, 0, batch, 0, n * 4);
                for (int i = n; i < 8; i++) batch[i * 4 + 3] = 1;
                System.arraycopy(drops, n * 4, drops, 0, (dropCount - n) * 4);
                dropCount -= n;
                glUniform4fv(sim.u("uDrop"), batch);
                quad();
                swap = simA; simA = simB; simB = swap;
            }

            // 4. scene = sky + reflection
            scene.use(); bind(sceneT); texture(0, skyT); texture(1, simA);
            glUniform4f(scene.u("uRegion"), REGION[0], REGION[1], REGION[2], REGION[3]);
            glUniform2f(scene.u("uSimTexel"), 1f / SIM, 1f / SIM);
            glUniform1f(scene.u("uTime"), t); glUniform1f(scene.u("uHy"), HY); glUniform1f(scene.u("uAspect"), aspect);
            glUniform1f(scene.u("uT"), T); glUniform1f(scene.u("uCamH"), CAMH); glUniform1f(scene.u("uSkyH"), H);
            quad();

            // 5. bloom
            down.use();
            Target source = sceneT;
            for (Target level : levels) {
                bind(level); texture(0, source);
                glUniform2f(down.u("uTexel"), .5f / source.w, .5f / source.h);
                quad();
                source = level;
            }
            up.use();
            glUniform1f(up.u("uMix"), .62f);
            Target sum = levels[5];
            for (int i = 4; i >= 0; i--) {
                bind(ups[i]); texture(0, sum); texture(1, levels[i]);
                glUniform2f(up.u("uTexel"), .5f / sum.w, .5f / sum.h);
                quad();
                sum = ups[i];
            }

            // 6. onto the screen
            glBindFramebuffer(GL_FRAMEBUFFER, drawTo);
            glViewport(vx, vy, vw, vh);
            composite.use(); texture(0, sceneT); texture(1, ups[0]);
            glUniform1f(composite.u("uTime"), t); glUniform1f(composite.u("uBloomAmt"), BLOOM);
            quad();
            return true;
        } catch (RuntimeException e) {
            failed = true;
            LogManager.getLogger("Hanabi").warn("The lake background is unavailable, using the still image", e);
            return false;
        } finally {
            glUseProgram(program);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFrom);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawTo);
            glPopClientAttrib();
            glPopAttrib();
        }
    }

    private static void advance(float dt) {
        // Most fireworks go up in the sky right of the menu, some above it: they and their reflections show through the glass.
        if ((showIn -= dt) <= 0) {
            showIn = rnd(2.2f, 4.8f);
            launchAt(RANDOM.nextFloat() < .3f ? rnd(.08f, .34f) : rnd(.4f, .95f), rnd(.07f, .3f));
        }
        // the pointer, sampled sixty times a second
        rippleClock += dt;
        if (rippleClock >= 1 / 60f) {
            rippleClock = 0;
            if (pointerU >= 0 && rippleU >= 0) {
                float moved = (float) Math.hypot((pointerU - rippleU) * aspect, pointerV - rippleV) * 760;
                if (moved > 1.5f && pointerV > 1 - HY + .005f) drop(pointerU, pointerV, Math.min(.5f, moved * .02f), 2.6f);
            }
            rippleU = pointerU;
            rippleV = pointerV;
        }
        step(dt);
    }

    /** Frees the screen-sized targets once the menu has not been drawn for a while (called in game). */
    static void rest() {
        if (W != 0 && System.nanoTime() - lastFrame > 5_000_000_000L) freeScreenTargets();
    }
}
