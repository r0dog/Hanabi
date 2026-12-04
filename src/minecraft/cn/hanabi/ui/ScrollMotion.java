package cn.hanabi.ui;

/** Pixel scrolling with an analytic damped spring and a bounded edge impulse. */
final class ScrollMotion {
    private double position, target, velocity;
    private int limit;
    private long last;

    int offset(int content, int viewport) {
        limit = Math.max(0, content - viewport);
        target = Math.max(0, Math.min(limit, target));
        long now = System.nanoTime();
        double dt = last == 0 ? 0 : Math.min(.1, (now-last) * 1e-9);
        last = now;
        double displacement = position-target;
        double decay = Math.exp(-19 * dt);
        double impulse = velocity + 19 * displacement;
        position = target + (displacement + impulse * dt) * decay;
        velocity = (velocity - 19 * impulse * dt) * decay;
        return (int)Math.round(position);
    }

    void wheel(double direction, int pixels) {
        double next = target + direction * pixels;
        target = Math.max(0, Math.min(limit, next));
        if (limit > 0 && target != next)
            velocity = Math.max(-670, Math.min(670, velocity + direction * 430));
    }

    void seek(int pixels) {
        target = position = pixels;
        velocity = 0;
        last = 0;
    }

    void reset() {
        position = target = velocity = 0;
        last = 0;
    }
}
