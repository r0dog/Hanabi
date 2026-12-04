package cn.hanabi.command;

import cn.hanabi.config.ConfigManager;
import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ModuleManager;
import cn.hanabi.module.Setting;
import net.minecraft.client.platform.Keyboard;
import cn.hanabi.module.KeybindSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.function.Consumer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;

public final class ClientCommands {
    private enum Command {
        HELP(0, 1), BIND(1, 2, true), UNBIND(1, 1, true), BINDS(0, 0), TOGGLE(1, 1, true),
        MODULES(0, 0), PREFIX(0, 1), ENABLE(1, 1, true), DISABLE(1, 1, true), ENABLED(0, 0),
        SEARCH(1, Integer.MAX_VALUE), SETTINGS(1, 1, true), GET(2, 2, true), SET(3, 3, true),
        RESET(2, 2, true), GUI(0, 0);

        final String name = name().toLowerCase(Locale.ROOT);
        final int minArgs, maxArgs;
        final boolean moduleArgument;

        Command(int minArgs, int maxArgs) {
            this(minArgs, maxArgs, false);
        }

        Command(int minArgs, int maxArgs, boolean moduleArgument) {
            this.minArgs = minArgs;
            this.maxArgs = maxArgs;
            this.moduleArgument = moduleArgument;
        }

        static Command find(String name) {
            for (Command command : values())
                if (command.name.equalsIgnoreCase(name)) return command;
            return null;
        }
    }

    private final ModuleManager modules;
    private final ConfigManager config;

    public ClientCommands(ModuleManager modules, ConfigManager config) {
        this.modules = modules;
        this.config = config;
    }

    public boolean matches(String text) {
        return text.startsWith(config.commandPrefix());
    }

    /** Called only for text submitted by the player in the chat field. */
    public void execute(String text, Consumer<ChatComponentTranslation> reply) {
        String prefix = config.commandPrefix();
        if (!text.startsWith(prefix)) return;
        String body = text.substring(prefix.length()).trim();
        // The fourth field is the complete setting value, including any spaces it contains.
        String[] words = body.split("\\s+", 4);
        Command command = body.isEmpty() ? Command.HELP : Command.find(words[0]);
        if (command == null) {
            reply.accept(message("unknown", words[0], prefix));
            return;
        }
        int args = words.length - 1;
        if (args < command.minArgs || args > command.maxArgs) {
            reply.accept(help(command, prefix));
            return;
        }
        if (command.moduleArgument) {
            ClientModule module = findModule(words[1]);
            if (module == null) reply.accept(message("unknown_module", words[1], prefix));
            else runModule(command, module, words, reply);
            return;
        }
        switch (command) {
            case HELP:
                if (args == 0) {
                    for (Command entry : Command.values()) reply.accept(help(entry, prefix));
                } else {
                    Command entry = Command.find(words[1]);
                    reply.accept(entry == null ? message("unknown", words[1], prefix) : help(entry, prefix));
                }
                break;
            case PREFIX:
                if (args == 1 && !config.setCommandPrefix(words[1])) reply.accept(message("invalid_prefix"));
                else reply.accept(message("prefix", config.commandPrefix()));
                break;
            case MODULES:
                for (ClientModule.Category category : ClientModule.Category.values()) {
                    StringJoiner ids = new StringJoiner(", ");
                    for (ClientModule module : modules.all())
                        if (module.category == category) ids.add(module.id);
                    if (ids.length() > 0)
                        reply.accept(message("modules", new ChatComponentTranslation(category.translationKey), ids.toString()));
                }
                break;
            case BINDS:
                boolean found = false;
                for (ClientModule module : modules.all()) {
                    if (module.keybind.get() == Keyboard.KEY_NONE) continue;
                    reply.accept(binding(module));
                    found = true;
                }
                if (!found) reply.accept(message("no_binds"));
                break;
            case GUI:
                modules.setEnabled("click_gui", true);
                break;
            case ENABLED:
                StringJoiner enabled = new StringJoiner(", ");
                for (ClientModule module : modules.all())
                    if (module.isEnabled()) enabled.add(module.id);
                reply.accept(enabled.length() == 0 ? message("none_enabled") : message("active_modules", enabled.toString()));
                break;
            case SEARCH:
                String query = body.substring(words[0].length()).trim().toLowerCase(Locale.ROOT);
                StringJoiner matches = new StringJoiner(", ");
                for (ClientModule module : modules.all()) {
                    String name = StatCollector.translateToLocal("hanabi.module." + module.id);
                    if (module.id.replace("_", "").contains(query.replace("_", "")) ||
                            name.toLowerCase(Locale.ROOT).contains(query)) matches.add(module.id);
                }
                reply.accept(matches.length() == 0 ? message("no_matches", query) : message("matches", matches.toString()));
                break;
        }
    }

    private void runModule(Command command, ClientModule module, String[] words, Consumer<ChatComponentTranslation> reply) {
        switch (command) {
            case ENABLE:
            case DISABLE:
            case TOGGLE:
                boolean enable = command == Command.ENABLE || (command == Command.TOGGLE && !module.isEnabled());
                modules.setEnabled(module.id, enable);
                if (!(module instanceof ClickGuiModule)) reply.accept(message(module.isEnabled() ? "enabled" : "disabled", module.id));
                else if (!enable) reply.accept(message("launcher", config.commandPrefix()));
                return;
            case BIND:
            case UNBIND:
                if (command == Command.UNBIND || words.length == 3) {
                    int key = command == Command.UNBIND ? Keyboard.KEY_NONE : KeybindSetting.keyByName(words[2]);
                    if (key == -1) {
                        reply.accept(message("unknown_key", words[2]));
                        return;
                    }
                    module.keybind.set(key);
                    config.save();
                }
                reply.accept(binding(module));
                return;
            case SETTINGS:
                for (Setting<?> setting : module.settings()) reply.accept(settingValue(module, setting));
                return;
            default:
                Setting<?> setting = findSetting(module, words[2]);
                if (setting == null) {
                    reply.accept(message("unknown_setting", words[2], config.commandPrefix(), module.id));
                    return;
                }
                if (command == Command.SET) {
                    ChatComponentTranslation error = SettingValues.write(setting, words[3]);
                    if (error != null) {
                        reply.accept(error);
                        return;
                    }
                } else if (command == Command.RESET) {
                    setting.reset();
                }
                if (command != Command.GET) config.save();
                reply.accept(settingValue(module, setting));
        }
    }

    private static ChatComponentTranslation settingValue(ClientModule module, Setting<?> setting) {
        return message("setting", module.id, setting.id, SettingValues.format(setting));
    }

    private static Setting<?> findSetting(ClientModule module, String id) {
        for (Setting<?> setting : module.settings())
            if (setting.id.equalsIgnoreCase(id)) return setting;
        return null;
    }

    private ClientModule findModule(String name) {
        String normalized = name.replace("_", "");
        for (ClientModule module : modules.all())
            if (module.id.replace("_", "").equalsIgnoreCase(normalized)) return module;
        return null;
    }

    private static ChatComponentTranslation binding(ClientModule module) {
        return message("binding", module.id, module.keybind.keyName());
    }

    static ChatComponentTranslation message(String key, Object... args) {
        return new ChatComponentTranslation("hanabi.command." + key, args);
    }

    private static ChatComponentTranslation help(Command command, String prefix) {
        return message("help." + command.name, prefix, message("about." + command.name));
    }

    public String suggestionDetail(String context, String candidate) {
        String prefix = config.commandPrefix();
        String line = context + candidate;
        if (!line.startsWith(prefix)) return "";
        String[] words = line.substring(prefix.length()).split("\\s+");
        Command command = Command.find(words[0]);
        if (command == null) return "";
        if (context.isEmpty() || command == Command.HELP) {
            Command entry = context.isEmpty() ? command : Command.find(candidate);
            return entry == null ? "" : StatCollector.translateToLocal("hanabi.command.about." + entry.name);
        }
        ClientModule module = words.length > 1 ? findModule(words[1]) : null;
        if (module == null) return "";
        if (words.length == 2) return StatCollector.translateToLocal(module.category.translationKey);
        if (words.length == 3 && (command == Command.SET || command == Command.GET || command == Command.RESET)) {
            Setting<?> setting = findSetting(module, words[2]);
            if (setting != null) return SettingValues.format(setting);
        }
        if (words.length == 4 && command == Command.SET) {
            String valueKey = "hanabi.value." + candidate;
            if (StatCollector.canTranslate(valueKey)) return StatCollector.translateToLocal(valueKey);
        }
        return "";
    }

    /** Explain the highlighted completion, including the live value when editing a setting. */
    public String previewHint(String line) {
        String prefix = config.commandPrefix();
        if (!line.startsWith(prefix)) return "";
        String[] words = line.substring(prefix.length()).split("\\s+", 4);
        Command command = Command.find(words[0]);
        if (command == null) return "";
        if ((command == Command.GET || command == Command.SET || command == Command.RESET) && words.length >= 3) {
            ClientModule module = findModule(words[1]);
            Setting<?> setting = module == null ? null : findSetting(module, words[2]);
            if (setting != null) {
                String current = StatCollector.translateToLocalFormatted("hanabi.command.setting", module.id, setting.id, SettingValues.format(setting));
                if (setting instanceof Setting.Slider) {
                    Setting.Slider slider = (Setting.Slider)setting;
                    return current + "  ·  " + slider.min + " – " + slider.max;
                }
                if (setting instanceof Setting.Mode) return current + "  ·  " + String.join(" / ", ((Setting.Mode)setting).choices);
                return current;
            }
        }
        return help(command, prefix).getUnformattedText();
    }

    /** Suggestions replace the word before the cursor, just like vanilla chat completions. */
    public List<String> complete(String beforeCursor) {
        List<String> result = new ArrayList<>();
        String prefix = config.commandPrefix();
        if (!beforeCursor.startsWith(prefix)) return result;
        String[] words = beforeCursor.substring(prefix.length()).split("\\s+", -1);
        if (words.length == 1) {
            for (Command command : Command.values()) suggest(result, prefix + command.name, beforeCursor);
        } else {
            Command command = Command.find(words[0]);
            if (command == null) return result;
            if (words.length == 2 && (command.moduleArgument || command == Command.SEARCH)) {
                for (ClientModule module : modules.all()) suggest(result, module.id, words[1]);
            } else if (words.length == 2 && command == Command.HELP) {
                for (Command entry : Command.values()) suggest(result, entry.name, words[1]);
            } else if (words.length == 3 && command == Command.BIND) {
                for (String key : KeybindSetting.keyNames()) suggest(result, key, words[2]);
            } else if (command == Command.GET || command == Command.SET || command == Command.RESET) {
                ClientModule module = findModule(words[1]);
                if (module == null) return result;
                if (words.length == 3) {
                    for (Setting<?> setting : module.settings()) suggest(result, setting.id, words[2]);
                } else if (command == Command.SET && words.length == 4) {
                    Setting<?> setting = findSetting(module, words[2]);
                    for (String choice : SettingValues.choices(setting)) suggest(result, choice, words[3]);
                }
            }
        }
        return result;
    }

    private static void suggest(List<String> result, String candidate, String partial) {
        if (candidate.regionMatches(true, 0, partial, 0, partial.length())) result.add(candidate);
    }
}
