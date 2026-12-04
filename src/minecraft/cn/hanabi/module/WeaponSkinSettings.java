package cn.hanabi.module;

public final class WeaponSkinSettings extends ClientModule {
    public final Setting.Option animations = setting(new Setting.Option("skin_animations", true));
    public final Setting.Option autoInspect = setting(new Setting.Option("auto_inspect", true));
    public final KeybindSetting menuKey = setting(new KeybindSetting("weapon_skin_menu", 37));
    public final KeybindSetting inspectKey = setting(new KeybindSetting("knife_inspect", 34));

    public WeaponSkinSettings() {
        super("weapon_skins", Category.RENDER, true);
    }
}
