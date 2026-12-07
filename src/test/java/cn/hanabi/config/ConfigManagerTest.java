package cn.hanabi.config;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ClickGuiModule;
import cn.hanabi.module.ModuleManager;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Point;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ConfigManagerTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void togglesAndLayoutSurviveReopeningWithoutLosingUnknownModules() throws Exception {
        Path file = temp.newFile().toPath();
        Files.write(file, "{\"modules\":{\"other\":true,\"chat\":\"bad value\"}}".getBytes(StandardCharsets.UTF_8));
        ConfigManager config = new ConfigManager(file);
        ModuleManager modules = new ModuleManager(config);
        ClientModule chat = modules.register(new ClientModule("chat", ClientModule.Category.RENDER, false));
        assertFalse(chat.isEnabled());
        modules.setEnabled("chat", true);
        config.setPanelPosition("RENDER", 41, 57);

        ConfigManager reopened = new ConfigManager(file);
        assertTrue(reopened.getEnabled("chat", false));
        assertTrue(reopened.getEnabled("other", false));
        assertEquals(new Point(41, 57), reopened.getPanelPosition("RENDER"));
        reopened.resetPanels();
        assertNull(new ConfigManager(file).getPanelPosition("RENDER"));
    }

    @Test
    public void freshClickGuiUsesModernWithLegacyControlsHidden() {
        ClickGuiModule ui = new ClickGuiModule();
        assertTrue(ui.modern());
        assertFalse(ui.blur.visible());
        assertFalse(ui.inline.visible());
    }

    @Test
    public void clickGuiMigratesTheOldThemeAndKeepsIndependentModeOptions() throws Exception {
        Path file = temp.newFile("ui.json").toPath();
        Files.write(file, ("{\"clickGui\":\"azureware\",\"settings\":{" +
                "\"animations\":{\"blur\":false,\"sheet_opacity\":60,\"duration\":120}," +
                "\"click_gui\":{\"sheet_opacity\":85}}}").getBytes(StandardCharsets.UTF_8));
        ConfigManager config = new ConfigManager(file);
        ClickGuiModule ui = new ClickGuiModule();
        new ModuleManager(config).register(ui);
        assertTrue(ui.azure());
        assertTrue(ui.inline.visible());
        assertFalse(ui.inline.get());
        assertFalse(ui.blur.visible());
        assertFalse(ui.blur.get());
        assertEquals(85, ui.sheetOpacity.get(), 0);
        ui.cardWidth.set(180);
        ui.inline.set(true);
        ui.mode.set("classic");
        ui.searchBar.set(false);
        config.save();

        ConfigManager reopened = new ConfigManager(file);
        ClickGuiModule restored = new ClickGuiModule();
        new ModuleManager(reopened).register(restored);
        assertFalse(restored.azure());
        assertFalse(restored.searchBar.get());
        assertTrue(restored.blur.visible());
        assertFalse(restored.cardWidth.visible());
        restored.mode.set("azureware");
        assertTrue(restored.inline.get());
        assertEquals(180, restored.cardWidth.get(), 0);
        JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
        assertFalse(root.has("clickGui"));
        assertEquals(120, root.getAsJsonObject("settings").getAsJsonObject("animations").get("duration").getAsInt());
    }

    @Test
    public void malformedConfigIsBackedUpBeforeDefaultsAreSaved() throws Exception {
        Path file = temp.newFile("config.json").toPath();
        byte[] original = "{broken".getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);
        ConfigManager config = new ConfigManager(file);
        assertTrue(config.getEnabled("animations", true));
        config.save();
        try (Stream<Path> siblings = Files.list(file.getParent())) {
            Path backup = siblings.filter(p -> p.getFileName().toString().startsWith("config-invalid-")).findFirst().get();
            assertArrayEquals(original, Files.readAllBytes(backup));
        }
        JsonObject root = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
        assertTrue(root.getAsJsonObject("modules").get("animations").getAsBoolean());
    }
}
