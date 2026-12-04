package cn.hanabi.command;

import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.KeybindSetting;
import cn.hanabi.module.ModuleSelection;
import cn.hanabi.module.Setting;
import net.minecraft.client.platform.Keyboard;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import net.minecraft.util.ChatComponentTranslation;

public final class SettingValues {
    private SettingValues() {}

    static Collection<String> choices(Setting<?> setting) {
        if (setting instanceof Setting.Option) return Arrays.asList("true", "false", "on", "off");
        if (setting instanceof Setting.Mode) return ((Setting.Mode)setting).choices;
        if (setting instanceof KeybindSetting) return Keyboard.keyNames();
        if (setting instanceof ColorSetting) return Arrays.asList("solid", "gradient", "rainbow");
        return Collections.emptyList();
    }

    public static String format(Setting<?> setting) {
        if (setting instanceof Setting.Slider) return ((Setting.Slider)setting).formatted();
        if (setting instanceof KeybindSetting) return Keyboard.getKeyName(((KeybindSetting)setting).get());
        if (setting instanceof Setting.Text) return "\"" + setting.get() + "\"";
        if (setting instanceof ItemSetting || setting instanceof ModuleSelection) {
            String items = String.join(",", setting instanceof ItemSetting ?
                    ((ItemSetting)setting).get() : ((ModuleSelection)setting).get());
            return items.isEmpty() ? "none" : items;
        }
        if (setting instanceof ColorSetting) {
            ColorSetting.Paint paint = ((ColorSetting)setting).get();
            if (paint.mode == ColorSetting.Mode.RAINBOW) return "rainbow " + paint.periodMs;
            String colors = paint.mode.name().toLowerCase(Locale.ROOT) + " #" + ColorSetting.hex(paint.first);
            return paint.mode == ColorSetting.Mode.GRADIENT ? colors + " #" + ColorSetting.hex(paint.second) : colors;
        }
        return setting.get().toString();
    }

    /** Validate the whole value before changing a setting. Return a usage hint on failure. */
    static ChatComponentTranslation write(Setting<?> setting, String value) {
        if (setting instanceof Setting.Text) {
            Setting.Text text = (Setting.Text)setting;
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\""))
                value = value.substring(1, value.length() - 1);
            if (value.length() > text.limit) return ClientCommands.message("text_length", text.limit);
            text.set(value);
        } else if (setting instanceof Setting.Slider) {
            Setting.Slider slider = (Setting.Slider)setting;
            double number;
            try { number = Double.parseDouble(value); }
            catch (NumberFormatException e) { number = Double.NaN; }
            if (!Double.isFinite(number) || number < slider.min || number > slider.max)
                return ClientCommands.message("range", slider.min, slider.max, slider.step);
            slider.set(number);
        } else if (setting instanceof KeybindSetting) {
            int key = Keyboard.keyByName(value);
            if (key < 0) return ClientCommands.message("unknown_key", value);
            ((KeybindSetting)setting).set(key);
        } else if (setting instanceof ModuleSelection) {
            Collection<String> ids = "none".equalsIgnoreCase(value) ? Collections.emptyList() : Arrays.asList(value.split(",", -1));
            if (!((ModuleSelection)setting).replace(ids)) return ClientCommands.message("module_selection_usage");
        } else if (setting instanceof ItemSetting) {
            Collection<String> items = "none".equalsIgnoreCase(value) ? Collections.emptyList() :
                    Arrays.asList(value.split("\\s*,\\s*", -1));
            if (!((ItemSetting)setting).replaceSelection(items)) return ClientCommands.message("item_usage");
        } else if (setting instanceof ColorSetting) {
            if (!setColor((ColorSetting)setting, value)) return ClientCommands.message("color_usage");
        } else {
            for (String choice : choices(setting)) {
                if (!choice.equalsIgnoreCase(value)) continue;
                if (setting instanceof Setting.Mode) ((Setting.Mode)setting).set(choice);
                else ((Setting.Option)setting).set(choice.equals("true") || choice.equals("on"));
                return null;
            }
            return ClientCommands.message("choices", String.join(", ", choices(setting)));
        }
        return null;
    }

    private static boolean setColor(ColorSetting color, String value) {
        String[] parts = value.split("\\s+");
        ColorSetting.Paint old = color.get();
        if (parts[0].equalsIgnoreCase("rainbow")) {
            int period = old.periodMs;
            if (parts.length > 2) return false;
            if (parts.length == 2) {
                try { period = Integer.parseInt(parts[1]); }
                catch (NumberFormatException e) { return false; }
                if (period < 500 || period > 10000) return false;
            }
            color.set(ColorSetting.Mode.RAINBOW, old.first, old.second, old.glow, period);
            return true;
        }
        boolean gradient = parts[0].equalsIgnoreCase("gradient");
        int first = gradient || parts[0].equalsIgnoreCase("solid") ? 1 : 0;
        if (parts.length != first + (gradient ? 2 : 1)) return false;
        for (int i = first; i < parts.length; i++)
            if (!parts[i].matches("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) return false;
        color.set(gradient ? ColorSetting.Mode.GRADIENT : ColorSetting.Mode.SOLID,
                argb(parts[first]), gradient ? argb(parts[first + 1]) : old.second, old.glow, old.periodMs);
        return true;
    }

    private static int argb(String hex) {
        int value = (int)Long.parseLong(hex.substring(1), 16);
        return hex.length() == 7 ? value | 0xff000000 : value;
    }
}
