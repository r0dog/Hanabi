package cn.hanabi.module;

import cn.hanabi.platform.Keyboard;
import net.minecraft.client.Minecraft;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

public class ClientModule {
    public enum Category {
        COMBAT("hanabi.category.combat"),
        MOVEMENT("hanabi.category.movement"),
        PLAYER("hanabi.category.player"),
        RENDER("hanabi.category.render"),
        WORLD("hanabi.category.world"),
        GHOST("hanabi.category.ghost");

        /** Interface modules share the Classic Render panel. */
        @Deprecated public static final Category INTERFACE = RENDER;

        public final String translationKey;
        Category(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    public final String id;
    public final Category category;
    final boolean defaultEnabled;
    private volatile boolean enabled;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final List<Setting<?>> settingsView = Collections.unmodifiableList(settings);
    public final KeybindSetting keybind;

    public ClientModule(String id, Category category, boolean defaultEnabled) {
        this(id, category, defaultEnabled, Keyboard.KEY_NONE);
    }

    protected ClientModule(String id, Category category, boolean defaultEnabled, int defaultKey) {
        this.id = id;
        this.category = category;
        this.defaultEnabled = defaultEnabled;
        keybind = setting(new KeybindSetting("keybind", defaultKey));
    }

    public final boolean isEnabled() {
        return enabled;
    }

    protected final <S extends Setting<?>> S setting(S option) {
        return setting("general", option, () -> true);
    }

    protected final <S extends Setting<?>> S setting(String group, S option) {
        return setting(group, option, () -> true);
    }

    protected final <S extends Setting<?>> S setting(String group, S option, BooleanSupplier visibility) {
        option.group = group;
        option.visibility = visibility;
        for (Setting<?> existing : settings) {
            if (existing.id.equals(option.id))
                throw new IllegalArgumentException("Duplicate setting: " + option.id);
        }
        settings.add(option);
        return option;
    }

    public final void groupSettings(String name, Setting<?>... members) {
        for (Setting<?> member : members) {
            if (!settings.contains(member)) throw new IllegalArgumentException(member.id);
            member.group = name;
        }
    }

    public final List<Setting<?>> settings() {
        return settingsView;
    }

    private Setting.Mode detailChoice;

    void registerHudDetail() {
        if (detailChoice != null || this instanceof ClickGuiModule) return;
        List<String> choices = new ArrayList<>();
        choices.add("none");
        for (Setting<?> s : settings) {
            if (!(s instanceof ModuleSelection)) choices.add(s.id);
        }
        detailChoice = setting("module_list", new Setting.Mode("hud_detail", "none", choices.toArray(new String[0])));
    }

    public final Setting<?> hudDetail() {
        if (detailChoice == null || "none".equals(detailChoice.get())) return null;
        for (Setting<?> s : settings)
            if (s.id.equals(detailChoice.get())) return s.visible() ? s : null;
        return null;
    }

    final void setEnabled(boolean next) {
        if (enabled == next)
            return;
        enabled = next;
        if (next)
            onEnable();
        else
            onDisable();
    }

    protected void onEnable() {}
    protected void onDisable() {}
    protected void renderHud(Minecraft mc) {}
}
