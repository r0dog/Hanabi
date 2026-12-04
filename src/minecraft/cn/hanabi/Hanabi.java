package cn.hanabi;

import cn.hanabi.config.ConfigManager;
import cn.hanabi.module.FpsDisplay;
import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ItemCounter;
import cn.hanabi.module.MenuAnimations;
import cn.hanabi.module.ModuleManager;
import java.nio.file.Path;

public final class Hanabi {
    public static final String NAME = "Hanabi";
    public static final String VERSION = "6.0";
    public static final String TITLE = NAME + " " + VERSION;
    public static final int CLICK_GUI_KEY = 54; // MCP right Shift
    private final ConfigManager config;
    private final ModuleManager modules;
    private final MenuAnimations animations = new MenuAnimations();
    private final ClickGuiModule clickGui = new ClickGuiModule();

    public Hanabi(Path gameDir) {
        config = new ConfigManager(gameDir.resolve(NAME).resolve("config.json"));
        modules = new ModuleManager(config);
        modules.register(new FpsDisplay());
        modules.register(new ItemCounter());
        modules.register(animations);
        modules.register(clickGui);
        config.save();
    }

    public ModuleManager modules() {
        return modules;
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
