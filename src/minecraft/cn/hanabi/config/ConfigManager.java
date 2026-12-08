package cn.hanabi.config;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.Setting;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonIOException;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.awt.Point;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.util.ChatAllowedCharacters;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Client-thread storage. Keep unknown keys so changing the installed modules is reversible. */
public final class ConfigManager {
    private static final Logger LOG = LogManager.getLogger("Hanabi");
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private JsonObject root = new JsonObject();
    private final JsonObject modules;
    private boolean writable = true;
    private boolean dirty;

    public ConfigManager(Path file) {
        this.file = file.toAbsolutePath();
        try (Reader reader = Files.newBufferedReader(this.file, StandardCharsets.UTF_8)) {
            JsonElement document = new JsonParser().parse(reader);
            if (!document.isJsonObject())
                throw new JsonParseException("Expected a config object");
            JsonElement entries = document.getAsJsonObject().get("modules");
            if (entries != null && !entries.isJsonObject())
                throw new JsonParseException("Expected a modules object");
            root = document.getAsJsonObject();
        } catch (NoSuchFileException missing) {
            // First launch. Registration below fills in the defaults.
        } catch (JsonIOException failure) {
            disableWrites(failure);
        } catch (JsonParseException invalid) {
            try {
                Path backup = Files.createTempFile(this.file.getParent(), "config-invalid-", ".json");
                Files.copy(this.file, backup, StandardCopyOption.REPLACE_EXISTING);
                LOG.warn("Invalid Hanabi config. Original saved to " + backup, invalid);
            } catch (IOException failure) {
                disableWrites(failure);
            }
        } catch (IOException failure) {
            disableWrites(failure);
        }
        modules = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
        root.add("modules", modules);
        JsonObject settings = object(root, "settings");
        migrateSupplies(settings);
        if (settings.has("inventorymove") && settings.get("inventorymove").isJsonObject()) {
            JsonObject movement = settings.getAsJsonObject("inventorymove");
            if (!movement.has("movement_screens")) {
                movement.addProperty("movement_screens", "all_screens");
                dirty = true;
            }
        }
        for (JsonObject section : new JsonObject[]{modules, settings}) {
            JsonElement previous = section.remove("damageparticles");
            if (previous != null) {
                if (!section.has("hitmarker")) section.add("hitmarker", previous);
                dirty = true;
            }
        }
        if (modules.remove("fps") != null) dirty = true;
        if (settings.remove("fps") != null) dirty = true;
        JsonObject ui = object(settings, "click_gui");
        if (settings.has("animations") && settings.get("animations").isJsonObject()) {
            JsonObject previous = settings.getAsJsonObject("animations");
            for (String key : new String[]{"blur", "sheet_opacity"}) {
                JsonElement old = previous.remove(key);
                if (old != null) {
                    if (!ui.has(key)) ui.add(key, old);
                    dirty = true;
                }
            }
        }
        JsonElement oldKnifeEnabled = modules.remove("knife_skins");
        JsonElement oldKnifeSettings = settings.remove("knife_skins");
        if (oldKnifeEnabled != null || oldKnifeSettings != null) {
            JsonObject mappings = object(root, "weaponSkins");
            if (!mappings.has("swords") && oldKnifeEnabled != null && oldKnifeEnabled.isJsonPrimitive()
                    && oldKnifeEnabled.getAsBoolean()) {
                JsonElement skin = oldKnifeSettings != null && oldKnifeSettings.isJsonObject()
                    ? oldKnifeSettings.getAsJsonObject().get("knife_skin") : null;
                mappings.addProperty("swords", skin != null && skin.isJsonPrimitive() ? skin.getAsString() : "future_butterfly");
            }
            dirty = true;
        }
        JsonElement legacyStyle = root.remove("clickGui");
        if (legacyStyle != null) {
            if (!ui.has("mode") && legacyStyle.isJsonPrimitive())
                ui.add("mode", legacyStyle);
            dirty = true;
        }
        // Liquid glass replaced "modern" as the default look. Once, move configs that were still on the
        // old default over to it; a deliberately chosen classic or AzureWare look is kept.
        if (!isNumber(root.get("interface")) || root.get("interface").getAsInt() < 2) {
            if (isText(ui.get("mode"), "modern")) ui.remove("mode");
            JsonObject hud = object(settings, "hud");
            if (!hud.has("hud_style") || isText(hud.get("hud_style"), "modern")) {
                hud.remove("hud_style");
                if (isText(hud.get("list_style"), "text_only")) hud.remove("list_style");
            }
            root.addProperty("interface", 2);
            dirty = true;
        }
    }

    private static boolean isText(JsonElement value, String text) {
        return value != null && value.isJsonPrimitive() && text.equals(value.getAsString());
    }

    private void migrateSupplies(JsonObject settings) {
        JsonObject merged = object(settings, "autouse");
        boolean wasEnabled = getEnabled("autouse", false);
        boolean migrated = false, active = wasEnabled;
        String[][] rules = {
            {"autoeat", "use_food", "mode", "food_choice", "hunger", "hunger"},
            {"autopot", "use_potions", "mode", "potion_choice", "health", "potion_health", "splash_at_feet", "splash_at_feet"},
            {"autosoup", "use_soup", "mode", "soup_trigger", "health", "soup_health", "hunger", "soup_hunger"},
            {"autoheal", "use_healing_apple", "health", "apple_health"}
        };
        for (String[] rule : rules) {
            JsonElement old = settings.remove(rule[0]);
            JsonElement state = modules.remove(rule[0]);
            if (old == null && state == null) continue;
            migrated = true;
            boolean enabled = state != null && state.isJsonPrimitive() && state.getAsBoolean();
            active |= enabled;
            if (!merged.has(rule[1])) merged.addProperty(rule[1], enabled);
            if (old == null || !old.isJsonObject()) continue;
            JsonObject previous = old.getAsJsonObject();
            for (int i = 2; i < rule.length; i += 2) {
                if (previous.has(rule[i]) && !merged.has(rule[i+1])) merged.add(rule[i+1], previous.get(rule[i]));
            }
            JsonElement binding = merged.get("keybind");
            if ((binding == null || !binding.isJsonPrimitive() || "NONE".equals(binding.getAsString())) && previous.has("keybind"))
                merged.add("keybind", previous.get("keybind"));
        }
        if (migrated) {
            if (!merged.has("use_selected")) merged.addProperty("use_selected", wasEnabled || !active);
            modules.addProperty("autouse", active);
            dirty = true;
        }
    }

    private void disableWrites(Exception failure) {
        writable = false;
        LOG.warn("Could not read or back up " + file + ". Using in-memory settings for this session.", failure);
    }

    public boolean getEnabled(String id, boolean fallback) {
        JsonElement value = modules.get(id);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        modules.addProperty(id, fallback);
        dirty = true;
        return fallback;
    }

    public String commandPrefix() {
        JsonElement value = root.get("commandPrefix");
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String prefix = value.getAsString();
            if (validPrefix(prefix)) return prefix;
        }
        return ".";
    }

    public boolean setCommandPrefix(String prefix) {
        if (!validPrefix(prefix)) return false;
        root.addProperty("commandPrefix", prefix);
        dirty = true;
        save();
        return true;
    }

    private static boolean validPrefix(String prefix) {
        // The 1.8.9 chat field must still have room to enter a prefix reset.
        if (prefix.isEmpty() || prefix.length() + "prefix .".length() > 100) return false;
        for (int i = 0; i < prefix.length(); i++) {
            char ch = prefix.charAt(i);
            if (!ChatAllowedCharacters.isAllowedCharacter(ch) || Character.isWhitespace(ch) || Character.isSpaceChar(ch))
                return false;
        }
        return true;
    }

    public String weaponSkin(String target) {
        JsonElement value = object(root, "weaponSkins").get(target);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    public void setWeaponSkin(String target, String skin) {
        JsonObject mappings = object(root, "weaponSkins");
        if (skin == null) mappings.remove(target);
        else mappings.addProperty(target, skin);
        dirty = true;
        save();
    }

    public void setEnabled(String id, boolean enabled) {
        modules.addProperty(id, enabled);
        dirty = true;
        save();
    }

    public void bindSettings(ClientModule module) {
        if (module.settings().isEmpty())
            return;
        JsonObject values = object(object(root, "settings"), module.id);
        for (Setting<?> setting : module.settings()) {
            setting.bind(values.get(setting.id), next -> {
                if (!next.equals(values.get(setting.id))) {
                    values.add(setting.id, next);
                    dirty = true;
                }
            });
        }
    }

    private static JsonObject object(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject())
            parent.add(key, new JsonObject());
        return parent.getAsJsonObject(key);
    }

    public java.util.List<net.minecraft.util.BlockPos> waypoints(String world) {
        java.util.List<net.minecraft.util.BlockPos> result = new java.util.ArrayList<>();
        JsonElement values = object(root, "waypoints").get(world);
        if (values == null || !values.isJsonArray()) return result;
        for (JsonElement value : values.getAsJsonArray()) {
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber())
                result.add(net.minecraft.util.BlockPos.fromLong(value.getAsLong()));
        }
        return result;
    }

    public void saveWaypoints(String world, java.util.List<net.minecraft.util.BlockPos> points) {
        com.google.gson.JsonArray values = new com.google.gson.JsonArray();
        for (net.minecraft.util.BlockPos point : points) values.add(new com.google.gson.JsonPrimitive(point.toLong()));
        object(root, "waypoints").add(world, values);
        dirty = true;
        save();
    }

    public Point getPanelPosition(String id) {
        Point2D.Float point = panelPosition(id);
        return point == null ? null : new Point(Math.round(point.x), Math.round(point.y));
    }

    public Point2D.Float panelPosition(String id) {
        JsonElement layout = root.get("panels");
        if (layout == null || !layout.isJsonObject())
            return null;
        JsonElement panel = layout.getAsJsonObject().get(id);
        if (panel == null || !panel.isJsonObject())
            return null;
        JsonElement x = panel.getAsJsonObject().get("x");
        JsonElement y = panel.getAsJsonObject().get("y");
        if (!isNumber(x) || !isNumber(y))
            return null;
        float px = x.getAsFloat(), py = y.getAsFloat();
        return Float.isFinite(px) && Float.isFinite(py) ? new Point2D.Float(px, py) : null;
    }

    private static boolean isNumber(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }

    public void setPanelPosition(String id, float x, float y) {
        if (!root.has("panels") || !root.get("panels").isJsonObject())
            root.add("panels", new JsonObject());
        JsonObject panel = new JsonObject();
        panel.addProperty("x", x);
        panel.addProperty("y", y);
        root.getAsJsonObject("panels").add(id, panel);
        dirty = true;
        save();
    }

    public void resetPanels() {
        if (root.remove("panels") != null) {
            dirty = true;
            save();
        }
    }

    public void save() {
        if (!dirty || !writable)
            return;
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "config-", ".tmp");
            try {
                try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                    JSON.toJson(root, writer);
                }
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
                dirty = false;
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException failure) {
            LOG.warn("Could not save " + file, failure);
        }
    }
}
