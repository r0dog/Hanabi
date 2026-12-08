package cn.hanabi.ui;

import cn.hanabi.platform.Mouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;

/**
 * How one piece of clear glass answers the pointer: it swells under it, wobbling like a drop; grows and
 * lets light in where it is pressed; follows a held pointer a little way through a rubber band, stretching
 * along the pull and thinning across it; and swings back like gel when let go.
 *
 * The motion and its numbers are ported from Liquid Glass UI (https://github.com/bilalgursen/liquid-glass,
 * glass-layer.tsx and engine.ts: SPRINGS, GLOW, LIGHT, PULL): MIT License, Copyright (c) 2026 Bilal Abdullah
 * Gürşen; the full licence text is in assets/hanabi/shaders/LICENSE-liquid-glass.txt. That project takes
 * LIGHT and PULL from Glass HQ's liquid-glass 0.0.2 (MIT, https://github.com/Glass-HQ/liquid-glass).
 * Lengths below are in design units, as the reference's are in CSS pixels. The look depends on them.
 *
 * Call at() once a frame with the glass's resting place, draw the glass with lens() or lightLens(), and
 * draw what lies on it between push() and pop(). What can be clicked stays at the resting place.
 */
final class GlassTouch {
    /** A damped spring: omega is its speed (rad/s), zeta its damping ratio (below 1 it bounces). */
    static final class Spring {
        float x, v;

        Spring(float x) { this.x = x; }

        void set(float value) { x = value; v = 0; }

        void step(float target, float omega, float zeta, float dt) {
            if (dt <= 0) return;
            float d = x - target;
            if (zeta > .9995f) {
                float b = v + omega * d, e = (float) Math.exp(-omega * dt);
                x = target + (d + b * dt) * e;
                v = (v - omega * b * dt) * e;
            } else {
                float wd = omega * (float) Math.sqrt(1 - zeta * zeta), b = (v + zeta * omega * d) / wd;
                float e = (float) Math.exp(-zeta * omega * dt), cos = (float) Math.cos(wd * dt), sin = (float) Math.sin(wd * dt);
                float at = (d * cos + b * sin) * e;
                x = target + at;
                v = e * wd * (b * cos - d * sin) - zeta * omega * at;
            }
            if (Math.abs(x - target) < 5e-4f * Math.max(1, Math.abs(target)) && Math.abs(v) < .005f) set(target);
        }
    }

    /** A value that slides to a new target on a spring of its own. */
    static final class Glide {
        private final Spring spring;
        private final long[] clock = new long[1];

        Glide(float start) { spring = new Spring(start); }

        float to(Minecraft mc, float target, float omega, float zeta) {
            float dt = elapsed(mc, clock);
            if (!mc.getHanabi().animate()) spring.set(target);
            else spring.step(target, omega, zeta, dt);
            return spring.x;
        }
    }

    /** Seconds since a clock was last read, a thirtieth at most, in the pace the animation setting asks for; 0 when animations are off. */
    static float elapsed(Minecraft mc, long[] clock) {
        long now = System.nanoTime(), before = clock[0];
        clock[0] = now;
        if (before == 0 || !mc.getHanabi().animate()) return 0;
        float pace = mc.getHanabi().animations().halfLife(100);
        return pace <= 0 ? 0 : Math.min((now - before) / 1e9f, 1 / 30f) * 100 / pace;
    }

    private static final float PRESS_SCALE = 1.08f, HOVER_SCALE = 1.04f, HOVER_GROW = .08f, MAX_GROW = 6;
    private static final float TAU = (float) (2 * Math.PI);

    private final Spring press = new Spring(0), growX = new Spring(0), growY = new Spring(0), scale = new Spring(1);
    private final Spring pullX = new Spring(0), pullY = new Spring(0), light = new Spring(0), flash = new Spring(0), spread = new Spring(0);
    private final long[] clock = new long[1];
    private long seen;
    private boolean held, wasDown;
    private float pressX, pressY, flashX, flashY, hold, level, small;
    private float restW, restH, unit = 1;

    /** The glass as it is drawn. */
    float x, y, w, h;
    /** What lies on the glass: scaled by sx, sy about cx, cy and moved by dx, dy. */
    float cx, cy, sx = 1, sy = 1, dx, dy;

    /** True while a press that began on this glass is held. */
    boolean held() { return held; }

    /**
     * Advances the motion. x, y, w, h is where the glass rests; over says whether the pointer (or the
     * keyboard's focus) is on it; pulls lets a held pointer drag it after itself.
     */
    GlassTouch at(float x, float y, float w, float h, boolean over, boolean pulls) {
        Minecraft mc = Minecraft.getMinecraft();
        long now = System.nanoTime();
        boolean fresh = seen != 0 && now - seen < 250_000_000L;
        seen = now;
        float dt = elapsed(mc, clock);
        boolean still = !mc.getHanabi().animate();
        boolean down = Mouse.isButtonDown(0);
        float u = unit = LiquidGlass.unit(mc), mx = LiquidGlass.pointerX(), my = LiquidGlass.pointerY();
        restW = w;
        restH = h;
        cx = x + w * .5f;
        cy = y + h * .5f;
        if (!fresh) {
            // not drawn for a while: it comes back at rest, and a press already held is not its own
            press.set(0); growX.set(0); growY.set(0); scale.set(1);
            pullX.set(0); pullY.set(0); light.set(0); flash.set(0); spread.set(0);
            hold = 0;
            held = false;
            wasDown = down;
            dt = 0;
        }
        if (down && !wasDown && over) {
            held = true;
            pressX = mx;
            pressY = my;
            flashX = Math.max(-w * .5f, Math.min(w * .5f, mx - cx));
            flashY = Math.max(-h * .5f, Math.min(h * .5f, my - cy));
            // a light that is still bright keeps spreading from where it is; presses before it has faded add up
            if (flash.x < .08f) spread.set(0);
            small = 1 - smooth(2, 2.4f, w / Math.max(h, 1e-3f));
            level = Math.min(Math.max(flash.x, 0) + 1, 3);
            hold = .2f;
        }
        if (!down) held = false;
        wasDown = down;

        float limit = 1 + 2 * MAX_GROW * u / Math.max(w, 1e-3f);
        float grown = Math.min(PRESS_SCALE, limit);
        if (still) {
            press.set(0); growX.set(0); growY.set(0); scale.set(1); pullX.set(0); pullY.set(0); flash.set(0); spread.set(0);
            light.set(held ? 1 : 0);
        } else {
            float hov = over ? 1 : 0;
            press.step(held ? 1 : 0, 16, .6f, dt);
            growX.step(hov, 17, .42f, dt);
            growY.step(hov, 12, .34f, dt);
            scale.step(held ? grown : over ? Math.min(HOVER_SCALE, limit) : 1, 16, .6f, dt);
            // pull: small glass follows from the point it was pressed at, larger glass once the pointer is past its edge
            float size = Math.max(w, h) / u, tx = 0, ty = 0;
            boolean little = size <= 72, pulled = held && pulls;
            if (pulled) {
                float reach = (little ? 4 + .15f * size : Math.min(10, 3 + .04f * size)) * u;
                tx = rubberBand(little ? mx - pressX : mx - Math.max(x, Math.min(x + w, mx)), reach);
                ty = rubberBand(little ? my - pressY : my - Math.max(y, Math.min(y + h, my)), reach);
            }
            float omega = pulled ? TAU / (.18f + 5e-4f * size) : TAU / .5f, zeta = pulled ? 1 : .58f;
            pullX.step(tx, omega, zeta, dt);
            pullY.step(ty, omega, zeta, dt);
            // the light under a held press comes up in about .24 s with a little overshoot and sinks back in .42 s
            if (held) light.step(1, TAU / .24f, .8f, dt);
            else light.step(0, TAU / .42f, 1, dt);
            // the flash of a press: up fast, held at least .2 s, then fading as it spreads
            boolean lit = held || hold > 0;
            hold = Math.max(0, hold - dt);
            flash.step(lit ? level : 0, lit ? mix(60, 24, small) : 5.5f, 1, dt);
            spread.step(lit || flash.x > .004f ? 1 : 0, 5, 1, dt);
        }

        // along a pull the glass stretches, and thins across it by the square root of that
        float most = Math.max(w, h) / u <= 72 ? .2f : .12f;
        float kx = Math.min(most, .5f * Math.abs(pullX.x) / Math.max(w, 1e-3f) + 7e-5f * Math.abs(pullX.v) / u);
        float ky = Math.min(most, .5f * Math.abs(pullY.x) / Math.max(h, 1e-3f) + 7e-5f * Math.abs(pullY.v) / u);
        float stretchX = (1 + kx) / (float) Math.sqrt(1 + ky), stretchY = (1 + ky) / (float) Math.sqrt(1 + kx);
        float p = Math.max(-.12f, Math.min(1.15f, press.x)), k = mix(1, grown, p), grow = h * HOVER_GROW;
        float hx = (w * .5f * k + grow * growX.x) * stretchX, hy = (h * .5f * k + grow * growY.x) * stretchY;
        dx = pullX.x;
        dy = pullY.x;
        sx = scale.x * stretchX;
        sy = scale.x * stretchY;
        this.x = cx + dx - hx;
        this.y = cy + dy - hy;
        this.w = 2 * hx;
        this.h = 2 * hy;
        return this;
    }

    /** Clear glass; lit lifts it for keyboard focus (0..1), cover is how much dark tint lies over the scene. */
    void lens(float radius, float opacity, float lit, float cover) {
        tell();
        LiquidGlass.lens(x, y, w, h, corner(radius), opacity, lit, cover);
    }

    /** White glass for the primary action. */
    void lightLens(float radius, float opacity) {
        tell();
        LiquidGlass.lightLens(x, y, w, h, corner(radius), opacity, 0);
    }

    /** A pill stays a pill; square corners swell with the glass. */
    private float corner(float radius) {
        return radius >= Math.min(restW, restH) * .5f - .01f ? Math.min(w, h) * .5f : radius * h / Math.max(restH, 1e-3f);
    }

    private void tell() {
        float pc = Math.max(0, Math.min(1, press.x)), far = Math.max(0, Math.min(1, spread.x));
        float reach = restH * (mix(1.65f, .7f, small) + mix(3, .7f, small) * far);
        float radius = Math.max(36 * unit, Math.min(180 * unit, .9f * Math.max(w, h)));
        // 0.16: the light's strength on a dark page
        LiquidGlass.touch(pc, 0, mix(50.4f, 62, pc), 44,
                flashX, flashY, reach, Math.max(0, flash.x) * 3.55f,
                flashX, flashY, radius, Math.max(0, Math.min(1, light.x)) * .16f);
    }

    /** Enters the space of what lies on the glass. Pair with pop(). */
    void push() {
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx + dx, cy + dy, 0);
        GlStateManager.scale(sx, sy, 1);
        GlStateManager.translate(-cx, -cy, 0);
    }

    void pop() {
        GlStateManager.popMatrix();
    }

    /** A rubber band: a short pull follows almost one to one, a long one nears the limit and never reaches it. */
    static float rubberBand(float offset, float limit) {
        if (!(limit > 0)) return 0;
        return Math.signum(offset) * limit * (1 - 1 / (Math.abs(offset) * .55f / limit + 1));
    }

    static float mix(float a, float b, float t) { return a + (b - a) * t; }

    static float smooth(float a, float b, float t) {
        t = Math.max(0, Math.min(1, (t - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }
}
