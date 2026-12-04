package cn.hanabi;

import cn.hanabi.knife.KnifeSkins;
import cn.hanabi.command.ClientCommands;
import cn.hanabi.config.ConfigManager;
import cn.hanabi.module.FpsDisplay;
import cn.hanabi.module.ChatSettings;
import cn.hanabi.module.TextShadows;
import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ItemCounter;
import cn.hanabi.module.MenuAnimations;
import cn.hanabi.module.ModuleManager;
import cn.hanabi.module.WeaponSkinSettings;
import cn.hanabi.ui.HudOverlay;
import cn.hanabi.ui.Notifications;
import java.nio.file.Path;

public final class Hanabi {
    public static final String NAME = "Hanabi";
    public static final String VERSION = "6.0";
    public static final String TITLE = NAME + " " + VERSION;
    private final ConfigManager config;
    private final KnifeSkins knives;
    public KnifeSkins knives() { return knives; }
    private final cn.hanabi.features.Features features;
    private final ModuleManager modules;
    private final ClientCommands commands;
    private final MenuAnimations animations = new MenuAnimations();
    private final ClickGuiModule clickGui = new ClickGuiModule();
    public final HudOverlay hud = new HudOverlay();
    public final Notifications notifications = new Notifications();
    public final FpsDisplay fps = new FpsDisplay();
    public final ChatSettings chat = new ChatSettings();
    public final TextShadows shadows = new TextShadows();

    public Hanabi(Path gameDir) {
        this(gameDir, java.util.Collections.emptyList());
    }

    public Hanabi(Path gameDir, java.util.List<String> externalKnives) {
        this(gameDir, externalKnives, new WeaponSkinSettings());
    }

    public Hanabi(Path gameDir, java.util.List<String> externalKnives, WeaponSkinSettings weaponSkinSettings) {
        config = new ConfigManager(gameDir.resolve(NAME).resolve("config.json"));
        knives = new KnifeSkins(config, externalKnives, weaponSkinSettings);
        modules = new ModuleManager(config, notifications::moduleChanged);
        commands = new ClientCommands(modules, config);
        modules.register(fps);
        modules.register(new ItemCounter());
        modules.register(animations);
        modules.register(clickGui);
        modules.register(hud);
        modules.register(notifications);
        modules.register(chat);
        modules.register(shadows);
        modules.register(weaponSkinSettings);
        features = new cn.hanabi.features.Features(modules);
        config.save();
    }

    public cn.hanabi.features.Features features() { return features; }

    public ModuleManager modules() {
        return modules;
    }
    public ClientCommands commands() {
        return commands;
    }
    public ConfigManager config() {
        return config;
    }
    public boolean animate() {
        return animations.isEnabled();
    }
    public MenuAnimations animations() {
        return animations;
    }

    public ClickGuiModule clickGui() {
        return clickGui;
    }
    public void shutdown() {
        config.save();
    }
}
