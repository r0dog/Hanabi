package cn.hanabi.features;
import static org.lwjgl.glfw.GLFW.*;

import cn.hanabi.module.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.Callable;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.main.Main;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.*;
import net.minecraft.item.*;
import net.minecraft.util.*;
import net.minecraft.world.*;

public final class GameplaySmoke {
    static Minecraft mc;
    static <T> T run(Callable<T> c) throws Exception {
        return mc.addScheduledTask(c).get();
    }
    static void check(boolean b, String s) {
        if (!b)
            throw new AssertionError(s);
    }
    static void until(Callable<Boolean> c, String s) throws Exception {
        for (int i = 0; i < 240; i++) {
            if (run(c))
                return;
            Thread.sleep(100);
        }
        throw new AssertionError(s);
    }
    static void toggle(String id, boolean v) {
        mc.getHanabi().modules().setEnabled(id, v);
    }
    static void probe() throws Exception {
        while ((mc = Minecraft.getMinecraft()) == null)
            Thread.sleep(50);
        until(() -> mc.currentScreen instanceof GuiMainMenu, "menu");
        run(() -> {
            glfwHideWindow(glfwGetCurrentContext());
            for (ClientModule f : mc.getHanabi().modules().all()) {
                check(
                    !I18n.format("hanabi.module." + f.id).equals("hanabi.module." + f.id), "missing name " + f.id);
                for (Setting<?> s : f.settings())
                    check(!I18n.format("hanabi.setting." + s.id).equals("hanabi.setting." + s.id),
                        "missing setting " + s.id);
            }
            return null;
        });
        KnifeSkinSmoke.verifyMenuPreview(mc);
        run(() -> {
            mc.launchIntegratedServer("probe", "probe",
                new WorldSettings(73019, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT));
            return null;
        });
        until(() -> mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted > 8, "world");
        run(() -> {
            check(LocalRules.forPlayer(mc.thePlayer) != null, "integrated owner");
            mc.getIntegratedServer().addScheduledTask(() -> {
                net.minecraft.entity.player.EntityPlayerMP p =
                    mc.getIntegratedServer().getConfigurationManager().getPlayerByUsername("Hanabi");
                p.inventory.setInventorySlotContents(0, new ItemStack(Items.wooden_sword));
                p.inventory.setInventorySlotContents(12, new ItemStack(Items.diamond_sword));
                p.inventory.setInventorySlotContents(16, new ItemStack(Items.diamond_helmet));
                p.inventoryContainer.detectAndSendChanges();
            });
            toggle("inventorymanager", true);
            toggle("autoarmor", true);
            toggle("fly", true);
            toggle("timeshift", true);
            toggle("weather", true);
            check(mc.theWorld.getRainStrength(1) == 0, "rain override");
            check(mc.theWorld.getCelestialAngle(0) == mc.theWorld.provider.calculateCelestialAngle(6000, 0),
                "sky time");
            return null;
        });
        until(() -> mc.thePlayer.capabilities.allowFlying, "authoritative flight grant");
        until(() -> mc.thePlayer.inventory.armorItemInSlot(3) != null, "armor equip");
        until(()
                  -> mc.thePlayer.inventory.getStackInSlot(0) != null
                && mc.thePlayer.inventory.getStackInSlot(0).getItem() == Items.diamond_sword,
            "sword swap");
        KnifeSkinSmoke.verify(mc);
        run(() -> {
            toggle("waypoints", true);
            net.minecraft.client.settings.KeyBinding.onTick(mc.gameSettings.hanabiMarkWaypoint.getKeyCode());
            toggle("speed", true);
            float moving = mc.thePlayer.getAIMoveSpeed();
            toggle("speed", false);
            check(moving > mc.thePlayer.getAIMoveSpeed(), "player speed override");
            return null;
        });
        until(() -> mc.getHanabi().config().waypoints("local/probe/0").size() == 1, "mark waypoint");
        BlockPos crop = run(() -> mc.thePlayer.getPosition().east(2));
        mc.getIntegratedServer()
            .addScheduledTask(() -> {
                net.minecraft.entity.player.EntityPlayerMP owner =
                    mc.getIntegratedServer().getConfigurationManager().getPlayerByUsername("Hanabi");
                check(owner.inventory.armorItemInSlot(3).getItem() == Items.diamond_helmet, "server armor");
                check(owner.inventory.getStackInSlot(0).getItem() == Items.diamond_sword, "server hotbar");
                owner.worldObj.setBlockState(crop.down(),
                    Blocks.farmland.getDefaultState().withProperty(net.minecraft.block.BlockFarmland.MOISTURE, 7));
                owner.worldObj.setBlockState(
                    crop, Blocks.wheat.getDefaultState().withProperty(net.minecraft.block.BlockCrops.AGE, 7));
                owner.inventory.setInventorySlotContents(2, new ItemStack(Items.wheat_seeds, 4));
                owner.inventoryContainer.detectAndSendChanges();
            })
            .get();
        until(()
                  -> mc.theWorld.getBlockState(crop).getBlock() == Blocks.wheat
                && mc.thePlayer.inventory.getStackInSlot(2) != null,
            "crop sync");
        run(() -> {
            toggle("autofarm", true);
            return null;
        });
        until(()
                  -> mc.theWorld.getBlockState(crop).getBlock() == Blocks.wheat
                && mc.theWorld.getBlockState(crop).getValue(net.minecraft.block.BlockCrops.AGE) < 7,
            "crop harvested and replanted");
        run(() -> {
            toggle("autofarm", false);
            return null;
        });
        run(() -> {
            for (ClientModule f : mc.getHanabi().modules().all())
                if (f instanceof Feature)
                    toggle(f.id, true);
            mc.thePlayer.inventory.currentItem = 1;
            mc.thePlayer.inventory.setInventorySlotContents(1, new ItemStack(Items.snowball));
            return null;
        });
        until(() -> mc.getRenderViewEntity() != mc.thePlayer, "detached camera");
        Thread.sleep(900);
        run(() -> {
            check(mc.entityRenderer.getShaderGroup() != null, "motion blur loaded");
            check(org.lwjgl.opengl.GL11.glGetError() == 0, "GL state");
            for (ClientModule f : mc.getHanabi().modules().all())
                if (f instanceof Feature)
                    toggle(f.id, false);
            return null;
        });
        until(()
                  -> mc.getRenderViewEntity() == mc.thePlayer && !mc.thePlayer.capabilities.allowFlying
                && mc.entityRenderer.getShaderGroup() == null,
            "cleanup");
        run(() -> {
            mc.getHanabi().clickGui().open(mc, null);
            return null;
        });
        until(() -> mc.getHanabi().clickGui().glass() ? mc.currentScreen instanceof cn.hanabi.ui.GlassClickGui
                : mc.getHanabi().clickGui().modern()
                ? mc.currentScreen == mc.getHanabi().clickGui().interfaceScreen(mc)
                : mc.currentScreen instanceof cn.hanabi.ui.ClickGui, "ClickGUI entry");
        Files.write(Paths.get("verified"), Arrays.asList("PASS"));
        System.out.println("HANABI_GAMEPLAY_SMOKE_PASS");
    }
    public static void main(String[] args) {
        Thread t = new Thread(() -> {
            try {
                probe();
            } catch (Throwable failure) {
                failure.printStackTrace();
            } finally {
                if (mc != null)
                    mc.shutdown();
            }
        });
        t.setDaemon(true);
        t.start();
        Main.main(args);
    }
}
