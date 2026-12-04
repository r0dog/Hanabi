package cn.hanabi.module;

public final class ChatSettings extends ClientModule {
    public final Setting.Option animation = setting(new Setting.Option("chat_animation", true));
    public final Setting.Option backdrop = setting(new Setting.Option("chat_backdrop", true));
    public final ColorSetting background = setting("layout", new ColorSetting("chat_background", 0xff11151a), backdrop::get);
    public final Setting.Slider opacity = setting("layout", new Setting.Slider("opacity", 0, 100, 30), backdrop::get);
    public final Setting.Slider inputOpacity = setting("layout", new Setting.Slider("chat_input_opacity", 0, 100, 38));

    public ChatSettings() { super("chat", Category.RENDER, false); }
}
