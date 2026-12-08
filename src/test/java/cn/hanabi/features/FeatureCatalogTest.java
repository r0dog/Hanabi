package cn.hanabi.features;

import static org.junit.Assert.*;

import cn.hanabi.Hanabi;
import cn.hanabi.config.ConfigManager;
import cn.hanabi.module.ClientModule;
import cn.hanabi.module.Setting;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Deque;
import java.util.Properties;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FeatureCatalogTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void gameModulesStartOptInAndHaveTranslatedControls() throws Exception {
        Hanabi client = new Hanabi(temp.getRoot().toPath());
        for (String removed : Arrays.asList("autototem", "auto32k", "autocrystal"))
            assertNull(removed, client.modules().get(removed));
        for (String locale : Arrays.asList("en_US", "zh_CN")) {
            Properties labels = new Properties();
            try (InputStream in = getClass().getResourceAsStream("/assets/hanabi/lang/" + locale + ".lang")) {
                assertNotNull(in);
                labels.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
            for (ClientModule module : client.modules().all()) {
                if (module instanceof Feature)
                    assertFalse(module.id, module.isEnabled());
                assertEquals(module.id, locale.equals("en_US") || module.id.equals("weapon_skins"),
                        labels.containsKey("hanabi.module." + module.id));
                for (Setting<?> setting : module.settings()) {
                    assertTrue(module.id + "." + setting.id, labels.containsKey("hanabi.setting." + setting.id));
                    if (module instanceof Feature && setting instanceof Setting.Mode)
                        for (String choice : ((Setting.Mode) setting).choices)
                            assertTrue(locale + " " + module.id + "." + choice,
                                labels.containsKey(((Setting.Mode) setting).choiceKey(choice)));
                }
            }
        }
    }

    @Test
    public void combatAndBridgeModesRestoreTheirDependentControls() {
        Path path = temp.getRoot().toPath();
        Hanabi first = new Hanabi(path);
        Feature aura = first.features().actions.aura;
        assertTrue(control(aura, "attacks_per_second").visible());
        ((Setting.Option) control(aura, "auto_block")).set(true);
        ((Setting.Mode) control(aura, "target_policy")).set("cycle_targets");
        ((Setting.Mode) control(aura, "attack_timing")).set("per_second");
        ((Setting.Slider) control(aura, "attack_range")).set(2.7);
        first.features().building.scaffold.mode.set("extend");
        first.shutdown();

        Hanabi reopened = new Hanabi(path);
        Feature combat = reopened.features().actions.aura;
        assertEquals(2.7, ((Setting.Slider) control(combat, "attack_range")).get(), .001);
        assertTrue(((Setting.Option) control(combat, "auto_block")).get());
        assertTrue(control(combat, "switch_ticks").visible());
        assertTrue(control(combat, "attacks_per_second").visible());
        assertFalse(control(combat, "interval_ticks").visible());
        Feature bridge = reopened.features().building.scaffold;
        Setting.Option tower = (Setting.Option) control(bridge, "tower");
        Setting.Option moveTower = (Setting.Option) control(bridge, "move_tower");
        assertTrue(tower.get());
        assertFalse(moveTower.get());
        tower.set(false);
        assertFalse(moveTower.visible());
        tower.set(true);
        assertTrue(moveTower.visible());
        moveTower.set(true);
        assertTrue(control(bridge, "extend_blocks").visible());
        assertFalse(control(bridge, "lead_ticks").visible());
        assertFalse(bridge.items.visible());
        ((Setting.Option) control(bridge, "filter_blocks")).set(true);
        assertTrue(bridge.items.visible());
        assertFalse(control(bridge, "telly_takeoff").visible());
        bridge.mode.set("telly");
        assertTrue(control(bridge, "telly_takeoff").visible());
        assertFalse(control(bridge, "extend_blocks").visible());
        assertFalse(control(bridge, "keep_level").visible());
        ((Setting.Mode) control(bridge, "telly_takeoff")).set("side_jump");
        reopened.shutdown();
        Feature restored = new Hanabi(path).features().building.scaffold;
        assertTrue(restored.using("telly"));
        assertTrue(((Setting.Option) control(restored, "move_tower")).get());
        assertEquals("side_jump", ((Setting.Mode) control(restored, "telly_takeoff")).get());
    }

    private static Setting<?> control(Feature module, String id) {
        return module.settings().stream().filter(s -> id.equals(s.id)).findFirst().get();
    }

    @Test
    public void endMessagesRequireAnEntireConfiguredLine() {
        assertTrue(PlayerActions.matchesMessage("victory!", "Game Over | Victory!"));
        assertFalse(PlayerActions.matchesMessage("<Alex> victory!", "Game Over | Victory!"));
        assertFalse(PlayerActions.matchesMessage("", " | "));
    }

    @Test
    public void configuredRulesSurviveRestart() {
        Path path = temp.getRoot().toPath();
        Hanabi first = new Hanabi(path);
        first.features().rules.stepHeight.set(2);
        first.modules().setEnabled("step", true);
        first.shutdown();
        Hanabi second = new Hanabi(path);
        assertTrue(second.features().rules.step.isEnabled());
        assertEquals(2, second.features().rules.stepHeight.get(), .001);
        assertFalse(second.features().rules.flight.isEnabled());
    }

    @Test
    public void flagRecordingIsOptInAndCreatesNoDirectoryWhileIdle() {
        Path path = temp.getRoot().toPath();
        Hanabi client = new Hanabi(path);
        assertFalse(((Setting.Option) control(client.features().building.scaffold, "flag_record")).get());
        assertFalse(client.features().rules.flagRecord.get());
        assertFalse(Files.exists(path.resolve("Hanabi").resolve("flag-records")));
        client.shutdown();
    }

    @Test
    public void scaffoldPlacementWaitsForServerConfirmationBeforeARevert() throws Exception {
        FlagRecorder recorder = new FlagRecorder(temp.getRoot().toPath());
        try {
            BlockPos target = new BlockPos(4, 64, 9);
            FlagRecorder.Placement placement = new FlagRecorder.Placement(
                target, target.down(), EnumFacing.UP, Blocks.air.getDefaultState(),
                new ItemStack(Blocks.stone), 20, 100L, 4.5, 64, 8.5, 0, 0);
            assertFalse(placement.confirmed);
            assertTrue(placement.matches(Blocks.stone.getDefaultState()));

            java.lang.reflect.Field field = FlagRecorder.class.getDeclaredField("placements");
            field.setAccessible(true);
            Deque<FlagRecorder.Placement> placements = (Deque<FlagRecorder.Placement>) field.get(recorder);
            placements.add(placement);

            assertNull(recorder.placementChange(target, Blocks.air.getDefaultState(), true, 1L));
            assertTrue(placements.isEmpty());

            placement = new FlagRecorder.Placement(
                target, target.down(), EnumFacing.UP, Blocks.air.getDefaultState(),
                new ItemStack(Blocks.stone), 21, 101L, 4.5, 64, 8.5, 0, 0);
            placements.add(placement);
            assertNull(recorder.placementChange(target, Blocks.stone.getDefaultState(), false, 2L));
            assertFalse(placement.confirmed);
            assertNull(recorder.placementChange(target, Blocks.stone.getDefaultState(), true, 2L));
            assertTrue(placement.confirmed);
            FlagRecorder.PlacementEvent event =
                recorder.placementChange(target, Blocks.air.getDefaultState(), true, 3L);
            assertNotNull(event);
            assertSame(placement, event.placement);
            assertSame(Blocks.air.getDefaultState(), event.actual);
            assertTrue(placements.isEmpty());

            FlagRecorder.Placement expiring = new FlagRecorder.Placement(
                target, target.down(), EnumFacing.UP, Blocks.air.getDefaultState(),
                new ItemStack(Blocks.stone), 22, 102L, 4.5, 64, 8.5, 0, 0);
            placements.add(expiring);
            java.lang.reflect.Method prune = FlagRecorder.class.getDeclaredMethod("pruneSlowState", long.class);
            prune.setAccessible(true);
            prune.invoke(recorder, expiring.at + 19_999L);
            assertEquals(1, placements.size());
            prune.invoke(recorder, expiring.at + 20_000L);
            assertTrue(placements.isEmpty());

            FlagRecorder.Placement confirmed = new FlagRecorder.Placement(
                target, target.down(), EnumFacing.UP, Blocks.air.getDefaultState(),
                new ItemStack(Blocks.stone), 23, 103L, 4.5, 64, 8.5, 0, 0);
            confirmed.confirmed = true;
            placements.add(confirmed);
            prune.invoke(recorder, confirmed.at + 60_000L);
            assertEquals(1, placements.size());
        } finally {
            recorder.shutdown();
        }
    }

    @Test
    public void packetCombatAndStepModesExposeTheirOffsets() {
        assertArrayEquals(new double[] {0.0625, 0.0, 1.0E-4, 0.0},
            LocalRules.criticalPacketOffsets(), 0);
        assertArrayEquals(new double[] {.41999998688698, .7531999805212},
            LocalRules.stepPacketOffsets(1, 1), 1e-9);
        assertArrayEquals(new double[] {.41999998688698, .7531999805212, 1.00133597911214, 1.16610926093821},
            LocalRules.stepPacketOffsets(1.25, 1.25), 1e-9);
        assertArrayEquals(new double[] {.41999998688698, .7531999805212, 1.00133597911214, 1.16610926093821,
                1.24918707874468},
            LocalRules.stepPacketOffsets(1.5, 1.5), 1e-9);
        assertArrayEquals(new double[] {.41999998688698, .7531999805212},
            LocalRules.stepPacketOffsets(.9, 1), 1e-9);
        assertArrayEquals(new double[] {.41999998688698},
            LocalRules.stepPacketOffsets(.7, 1), 1e-9);
        assertArrayEquals(new double[] {1.25 * .42, 1.25 * .75, 1.25},
            LocalRules.aacStepOffsets(1.25, 1.25), 1e-9);
    }

    @Test
    public void rotationSyncWaitsForThePreviousMovementPacket() {
        assertTrue(ActionRotation.sameRotation(90, 20, 90.9f, 20.9f));
        assertTrue(ActionRotation.sameRotation(-180, 0, 180, 0));
        assertTrue(ActionRotation.sameRotation(0, 0, -359.5f, 0));
        assertFalse(ActionRotation.sameRotation(90, 20, 92, 20));
        assertFalse(ActionRotation.sameRotation(90, 20, 90, 24));

        ActionRotation.PacketState state = new ActionRotation.PacketState();
        assertFalse(state.rotationReady(7, 91, 21));
        state.observe(new net.minecraft.network.play.client.C03PacketPlayer.C06PacketPlayerPosLook(
            1, 64, 2, 90, 20, true), 7);
        assertFalse(state.rotationReady(7, 90.5f, 20.5f));
        assertTrue(state.rotationReady(8, 90, 20));
        assertFalse(state.rotationReady(8, 92, 20));

        state.observe(new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
            1, 64, 2, false), 9);
        assertTrue(state.rotationReady(10, 90, 20));
        assertFalse(state.jumpReady(10, 90, 20, true, false));
        assertTrue(state.jumpReady(10, 90, 20, false, false));
        assertFalse(state.jumpReady(10, 90, 20, true, true));
        assertFalse(state.jumpReady(10, 90, 20, false, true));
        state.observe(new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
            1, 64, 2, false), 10);
        assertTrue(state.jumpReady(10, 90, 20, false, true));

        state.observe(new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
            1, 64, 2, true), 11);
        assertTrue(state.jumpReady(12, 90, 20, true, false));
        assertTrue(state.jumpReady(11, 90, 20, true, true));
        assertFalse(state.jumpReady(13, 90, 20, true, false));
        assertEquals(7, state.rotationTick());

        state.observe(new net.minecraft.network.play.client.C03PacketPlayer.C06PacketPlayerPosLook(
            1, 64, 2, 90, 20, true), 12);
        assertTrue(state.jumpReady(13, 90, 20, true, false));
        assertFalse(state.jumpReady(13, 90, 20, false, false));

        state.reset();
        assertFalse(state.rotationReady(13, 90, 20));
    }

    @Test
    public void waypointListsStayInTheirWorldAndDimension() {
        Path path = temp.getRoot().toPath().resolve("config.json");
        ConfigManager config = new ConfigManager(path);
        BlockPos a = new BlockPos(-17, 64, 42);
        BlockPos b = new BlockPos(20000, 127, -87000);
        config.saveWaypoints("local/test/0", Arrays.asList(a, b));
        config.saveWaypoints("local/test/-1", Arrays.asList(b));
        ConfigManager reopened = new ConfigManager(path);
        assertEquals(Arrays.asList(a, b), reopened.waypoints("local/test/0"));
        assertEquals(Arrays.asList(b), reopened.waypoints("local/test/-1"));
        assertTrue(reopened.waypoints("server/test/0").isEmpty());
    }
}
