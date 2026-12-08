package cn.hanabi.ui;

import net.minecraft.client.Minecraft;

/**
 * The knob of a switch and the thumb of a slider: a white pill at rest that clears into a lens while it
 * is held or on its way across, bending the track under it, and settles back.
 *
 * Proportions, springs and optics are ported from Liquid Glass UI (https://github.com/bilalgursen/liquid-glass,
 * controls/Switch.tsx, controls/RangeSlider.tsx and controls/glass/physics.ts): MIT License, Copyright (c)
 * 2026 Bilal Abdullah Gürşen; the full licence text is in assets/hanabi/shaders/LICENSE-liquid-glass.txt.
 */
final class GlassKnob {
    /** A switch's width for a track h tall (the reference's 137 by 60). */
    static float switchWidth(float h) { return h * 137 / 60; }

    private final GlassTouch.Spring place = new GlassTouch.Spring(0), press = new GlassTouch.Spring(0);
    private final long[] clock = new long[1];
    private long seen;
    private float stretch;

    private float tick(Minecraft mc, float target) {
        long now = System.nanoTime();
        boolean fresh = seen != 0 && now - seen < 250_000_000L;
        seen = now;
        float dt = GlassTouch.elapsed(mc, clock);
        if (!fresh || !mc.getHanabi().animate()) {
            place.set(target);
            press.set(0);
            stretch = 0;
            return 0;
        }
        return dt;
    }

    /** A switch with its top left at x, y and a track h tall. off and on are the track's two colours. */
    void toggle(Minecraft mc, float x, float y, float h, boolean on, int offColor, int onColor, float opacity) {
        float target = on ? 1 : 0, dt = tick(mc, target);
        if (dt > 0) {
            // the knob swells into the clear lens while it crosses the track, then settles
            boolean travelling = Math.abs(place.x - target) > .08f;
            place.step(target, 15, .7f, dt);
            press.step(travelling ? 1 : 0, 16, .6f, dt);
        }
        // design: a track 137 by 60 with a knob 81 by 51; pressed, the lens is 1.55 times the knob
        float u = h / 60, p = Math.max(-.12f, Math.min(1.15f, press.x)), pc = Math.max(0, Math.min(1, press.x));
        Glass.fill(x, y, 137 * u, h, h * .5f, ControlStyle.mix(offColor, onColor, Math.max(0, Math.min(1, place.x))));
        float hx = GlassTouch.mix(40.5f, 40.5f * 1.55f, p) * u, hy = GlassTouch.mix(25.5f, 25.5f * 1.55f, p) * u;
        lens(x + (45 + place.x * 47) * u, y + h * .5f, hx, hy, pc, 9.3f, 39.5f, opacity);
    }

    /** Moves a slider's thumb toward a value (0..1) and returns where it is now, for the filled part of the track. */
    float glide(Minecraft mc, float fraction, float length, float trackHeight, boolean held) {
        float dt = tick(mc, fraction);
        if (dt > 0) {
            place.step(fraction, 30, 1, dt);
            press.step(held ? 1 : 0, 16, .6f, dt);
            // moving fast, the thumb stretches along the track and thins across it
            float speed = place.v * length * 32 / trackHeight;
            float aim = Math.max(-.04f, Math.min(.04f, speed * 9e-5f));
            stretch += (aim - stretch) * Math.min(1, dt * 18);
        } else if (mc.getHanabi().animate()) {
            press.set(held ? 1 : 0);
        }
        return Math.max(0, Math.min(1, place.x));
    }

    /** Draws the thumb of a slider that starts at x, is length long and has its track's middle at cy. Call glide() first. */
    void thumb(float x, float cy, float length, float trackHeight, float opacity) {
        // design: a track 32 tall with a thumb 132 by 68; held, the lens is 245 by 120 and leads the value by 22
        float u = trackHeight / 32, p = Math.max(-.12f, Math.min(1.15f, press.x)), pc = Math.max(0, Math.min(1, press.x));
        float hx = GlassTouch.mix(66, 122.5f, p) * u, hy = GlassTouch.mix(34, 60, p) * u;
        float inset = Math.min(hx * (1 - .44f * pc), length * .5f);
        float at = Math.max(inset, Math.min(length - inset, place.x * length - 22 * u * pc));
        lens(x + at, cy, hx * (1 + Math.abs(stretch)), hy * (1 - Math.abs(stretch) * .45f), pc, 10.6f, 37, opacity);
    }

    private static void lens(float cx, float cy, float hx, float hy, float pc, float restBend, float pressedBend, float opacity) {
        // clear, the lens bends what lies under it now: its track and the panel that is on
        if (pc > .004f) LiquidGlass.capture();
        LiquidGlass.touch(pc, 1 - pc, GlassTouch.mix(50.4f, 62, pc), GlassTouch.mix(restBend, pressedBend, pc) * GlassTouch.mix(.06f, 1, pc),
                0, 0, 1, 0, 0, 0, 1, 0);
        LiquidGlass.lens(cx - hx, cy - hy, 2 * hx, 2 * hy, hy, opacity, 0, 0);
    }
}
