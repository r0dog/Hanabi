package cn.hanabi.module;

public final class MenuAnimations extends ClientModule {
    public final Setting.Slider duration = setting(new Setting.Slider("duration", 40, 160, 100));

    public final Setting.Option hand = setting(new Setting.Option("hand_animation", false));
    public final Setting.Slider easing = setting("general", new Setting.Slider("hand_easing", 0, 100, 80), hand::get);

    public float handProgress(float progress) {
        if (!isEnabled() || !hand.get()) return progress;
        float smooth = progress * progress * (3f - 2f * progress);
        return progress + (smooth - progress) * easing.get().floatValue() / 100f;
    }

    public MenuAnimations() {
        super("animations", Category.RENDER, true);
    }

    public float halfLife(float milliseconds) {
        return milliseconds * duration.get().floatValue() / 100f;
    }
}
