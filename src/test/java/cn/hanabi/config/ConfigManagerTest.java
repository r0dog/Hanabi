package cn.hanabi.config;

import cn.hanabi.module.ClientModule;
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
        Files.write(file, "{\"modules\":{\"other\":true,\"fps\":\"bad value\"}}".getBytes(StandardCharsets.UTF_8));
        ConfigManager config = new ConfigManager(file);
        ModuleManager modules = new ModuleManager(config);
        ClientModule fps = modules.register(new ClientModule("fps", ClientModule.Category.RENDER, false));
        assertFalse(fps.isEnabled());
        modules.setEnabled("fps", true);
        config.setPanelPosition("RENDER", 41, 57);

        ConfigManager reopened = new ConfigManager(file);
        assertTrue(reopened.getEnabled("fps", false));
        assertTrue(reopened.getEnabled("other", false));
        assertEquals(new Point(41, 57), reopened.getPanelPosition("RENDER"));
        reopened.resetPanels();
        assertNull(new ConfigManager(file).getPanelPosition("RENDER"));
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
