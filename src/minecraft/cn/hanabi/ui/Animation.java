package cn.hanabi.ui;

/** Exponential easing with a half-life in milliseconds. Reversing the target preserves continuity. */
public final class Animation {
    private float value;
    private long previous = System.nanoTime();

    public Animation(float initial) {
        value = initial;
    }

    float toward(net.minecraft.client.Minecraft mc, float target, float halfLife) {
        return update(target, mc.getHanabi().animations().halfLife(halfLife), mc.getHanabi().animate());
    }

    public float update(float target, float halfLifeMs, boolean animate) {
        long now = System.nanoTime();
        double elapsedMs = (now - previous) / 1_000_000.0;
        previous = now;
        value = animate && halfLifeMs > 0
                ? (float) (target + (value - target) * Math.pow(0.5, elapsedMs / halfLifeMs))
                : target;
        if (Math.abs(target - value) < .001f) value = target;
        return value;
    }
}
