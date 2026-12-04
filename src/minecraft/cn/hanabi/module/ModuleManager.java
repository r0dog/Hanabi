package cn.hanabi.module;

import cn.hanabi.config.ConfigManager;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

public final class ModuleManager {
    private final Map<String, ClientModule> modules = new LinkedHashMap<>();
    private final Collection<ClientModule> view = Collections.unmodifiableCollection(modules.values());
    private final ConfigManager config;
    private final Consumer<ClientModule> onChange;

    public ModuleManager(ConfigManager config) {
        this(config, module -> {});
    }

    public ModuleManager(ConfigManager config, Consumer<ClientModule> onChange) {
        this.config = config;
        this.onChange = onChange;
    }

    public ClientModule register(ClientModule module) {
        if (modules.containsKey(module.id))
            throw new IllegalArgumentException("Duplicate module: " + module.id);
        modules.put(module.id, module);
        module.registerHudDetail();
        config.bindSettings(module);
        if (!(module instanceof ClickGuiModule)) module.setEnabled(config.getEnabled(module.id, module.defaultEnabled));
        return module;
    }

    public Collection<ClientModule> all() {
        return view;
    }

    public ClientModule get(String id) {
        return modules.get(id);
    }

    public void onKeyPress(int key) {
        for (ClientModule module : modules.values())
            if (module.keybind.matches(key)) setEnabled(module.id, !module.isEnabled());
    }

    public void setEnabled(String id, boolean enabled) {
        ClientModule module = modules.get(id);
        if (module == null)
            throw new IllegalArgumentException("Unknown module: " + id);
        if (module instanceof ClickGuiModule) {
            if (enabled) {
                Minecraft mc = Minecraft.getMinecraft();
                ((ClickGuiModule)module).open(mc, mc.currentScreen);
            }
            return;
        }
        if (module.isEnabled() == enabled)
            return;
        module.setEnabled(enabled);
        config.setEnabled(id, enabled);
        onChange.accept(module);
    }

    public void renderHud(Minecraft mc) {
        for (ClientModule module : modules.values()) {
            if (module.isEnabled())
                module.renderHud(mc);
        }
    }
}
