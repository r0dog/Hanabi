package cn.hanabi.module;

public final class MenuAnimations extends ClientModule {
    public final Setting.Slider duration = setting(new Setting.Slider("duration", 40, 160, 100));
    public final Setting.Toggle blur = setting(new Setting.Toggle("blur", true));
    public final Setting.Slider sheetOpacity = setting(new Setting.Slider("sheet_opacity", 30, 95, 5, 75));

    public MenuAnimations() {
        super("animations", Category.RENDER, true);
    }

    public float halfLife(float milliseconds) {
        return milliseconds * duration.get().floatValue() / 100f;
    }
}
