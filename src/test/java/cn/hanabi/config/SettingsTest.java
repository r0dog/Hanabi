package cn.hanabi.config;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.ModuleManager;
import cn.hanabi.module.Setting;
import cn.hanabi.module.WeaponSkinSettings;
import java.awt.geom.Point2D;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SettingsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static final class Example extends ClientModule {
        final Setting.Option enabled = setting("layout", new Setting.Option("label_enabled", true));
        final Setting.Text label = setting("layout", new Setting.Text("label", "", 8), enabled::get);
        final Setting.Slider distance = setting("layout", new Setting.Slider("distance", -1, 2, .25, 0));
        final Setting.Mode mode = setting("items", new Setting.Mode("mode", "single", "single", "multiple"));
        final ItemSetting items = setting(
                "items", new ItemSetting("items", true, "minecraft:apple"), () -> mode.get().equals("multiple"));
        final ColorSetting tint = setting("layout", new ColorSetting("tint", 0xffffffff));
        Example() {
            super("example", Category.RENDER, false);
        }
    }

    @Test
    public void typedControlsAndFractionalLayoutRoundTrip() throws Exception {
        Path file = temp.getRoot().toPath().resolve("Hanabi/config.json");
        ConfigManager config = new ConfigManager(file);
        Example original = new Example();
        new ModuleManager(config).register(original);
        original.label.set("测试 HUD");
        original.enabled.set(false);
        original.distance.set(.73);
        original.mode.set("multiple");
        original.items.select("minecraft:wool@14");
        original.tint.set(ColorSetting.Mode.GRADIENT, 0x80442211, 0xffeeddcc, true, 1600);
        config.setPanelPosition("RENDER", 31.375f, 90.625f);

        ConfigManager reopened = new ConfigManager(file);
        Example restored = new Example();
        new ModuleManager(reopened).register(restored);
        assertFalse(restored.label.visible());
        assertEquals("测试 HUD", restored.label.get());
        assertEquals(.75, restored.distance.get(), 0);
        assertTrue(restored.items.visible());
        assertEquals(
                new LinkedHashSet<>(Arrays.asList("minecraft:apple", "minecraft:wool@14")), restored.items.get());
        assertEquals(new Point2D.Float(31.375f, 90.625f), reopened.panelPosition("RENDER"));
        assertEquals(0x80442211, restored.tint.get().sample(0, 0));
        assertEquals(0xffeeddcc, restored.tint.get().sample(1, 0));
        assertTrue(restored.tint.get().glow);
        restored.enabled.set(true);
        assertTrue(restored.label.visible());
    }

    @Test
    public void weaponActionBindingsRestoreIndependentlyAndOverrideLegacyDefaults() {
        Path file = temp.getRoot().toPath().resolve("Hanabi/config.json");
        ConfigManager config = new ConfigManager(file);
        WeaponSkinSettings original = new WeaponSkinSettings();
        original.menuKey.set(25); // Simulate options.txt loading first.
        new ModuleManager(config).register(original);
        assertTrue(original.menuKey.matches(25));
        original.inspectKey.set(-96);
        original.autoInspect.set(false);
        config.save();

        WeaponSkinSettings restored = new WeaponSkinSettings();
        restored.menuKey.set(37);
        new ModuleManager(new ConfigManager(file)).register(restored);
        assertTrue(restored.menuKey.matches(25));
        assertTrue(restored.inspectKey.matches(-96));
        assertEquals("MOUSE5", restored.inspectKey.keyName());
        assertFalse(restored.autoInspect.get());
        assertFalse(restored.keybind.matches(25));
        restored.menuKey.reset();
        assertTrue(restored.menuKey.matches(37));
    }

    @Test
    public void rainbowKeepsOpacityAndRepeatsAtConfiguredPeriod() {
        ColorSetting.Paint paint = new ColorSetting.Paint(ColorSetting.Mode.RAINBOW, 0x7f000000, -1, true, 2000);
        assertEquals(0x7f, paint.sample(.25f, 100) >>> 24);
        assertNotEquals(paint.sample(.25f, 100), paint.sample(.25f, 1100));
        assertEquals(paint.sample(.25f, 100), paint.sample(.25f, 2100));
    }

    @Test
    public void singleItemReplacesSelectionAndMultipleCanBeEmpty() {
        ItemSetting one = new ItemSetting("item", false, "minecraft:apple");
        one.select("minecraft:wool@14");
        one.select("minecraft:wool@5");
        assertEquals(java.util.Collections.singleton("minecraft:wool@5"), one.get());
        ItemSetting multi = new ItemSetting("items", true, "minecraft:apple");
        multi.select("minecraft:apple");
        assertTrue(multi.get().isEmpty());
    }
}
