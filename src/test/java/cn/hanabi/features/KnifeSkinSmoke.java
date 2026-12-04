package cn.hanabi.features;

import cn.hanabi.knife.KnifeSkins;
import cn.hanabi.knife.WeaponTarget;
import cn.hanabi.ui.WeaponSkinScreen;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiButton;
import java.io.File;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.Callable;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import static org.lwjgl.glfw.GLFW.*;

public final class KnifeSkinSmoke {
    private static <T> T run(Callable<T> action) throws Exception {
        return Minecraft.getMinecraft().addScheduledTask(action).get();
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static void until(Callable<Boolean> condition, String description) throws Exception {
        for (int i = 0; i < 240; i++) {
            if (run(condition)) return;
            Thread.sleep(100);
        }
        throw new AssertionError(description);
    }

    public static void main(String[] args) {
        Thread probe = new Thread(() -> {
            try {
                while (Minecraft.getMinecraft() == null) Thread.sleep(50);
                Minecraft game = Minecraft.getMinecraft();
                until(() -> game.currentScreen instanceof GuiMainMenu, "main menu");
                run(() -> { glfwHideWindow(glfwGetCurrentContext()); return null; });
                verifyMenuPreview(game);
                run(() -> {
                    game.launchIntegratedServer("probe", "probe",
                        new WorldSettings(73019, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT));
                    return null;
                });
                until(() -> game.thePlayer != null && game.currentScreen == null && game.thePlayer.ticksExisted > 8, "world");
                game.getIntegratedServer().addScheduledTask(() -> {
                    net.minecraft.entity.player.EntityPlayerMP player = game.getIntegratedServer()
                        .getConfigurationManager().getPlayerByUsername(game.getSession().getUsername());
                    player.inventory.setInventorySlotContents(0, new ItemStack(Items.diamond_sword));
                    player.inventoryContainer.detectAndSendChanges();
                }).get();
                until(() -> game.thePlayer.getHeldItem() != null && game.thePlayer.getHeldItem().getItem() == Items.diamond_sword,
                    "held diamond sword");
                verify(game);
                Files.createFile(Paths.get("verified"));
            } catch (Throwable failure) {
                failure.printStackTrace();
            } finally {
                if (Minecraft.getMinecraft() != null) Minecraft.getMinecraft().shutdown();
            }
        }, "Weapon skin checks");
        probe.setDaemon(true);
        probe.start();
        net.minecraft.client.main.Main.main(args);
    }

    static void verifyMenuPreview(Minecraft game) throws Exception {
        GuiScreen parent = run(() -> game.currentScreen);
        run(() -> {
            check(game.thePlayer == null, "main menu preview without a player");
            game.displayGuiScreen(new WeaponSkinScreen(parent));
            press(game.currentScreen, 300);
            return null;
        });
        for (int id = 9; id <= 11; id++) {
            final int action = id;
            run(() -> { press(game.currentScreen, action); return null; });
            Thread.sleep(150);
            File first = capture(game, "preview-" + id + "-start");
            Thread.sleep(420);
            File second = capture(game, "preview-" + id);
            check(stageChanged(game, first, second), "animated preview pixels for action " + id);
        }
        run(() -> { press(game.currentScreen, 3); return null; });
        Thread.sleep(150);
        File empty = capture(game, "preview-empty");
        KnifeSkins skins = game.getHanabi().knives();
        for (String skin : skins.choices) {
            run(() -> {
                skins.assign(WeaponTarget.ALL, skin);
                game.displayGuiScreen(new WeaponSkinScreen(parent));
                press(game.currentScreen, 300 + skins.choices.indexOf(skin));
                press(game.currentScreen, 11);
                return null;
            });
            Thread.sleep(650);
            check(stageChanged(game, empty, capture(game, "preview-" + skin)), "visible menu preview " + skin);
        }
        run(() -> {
            press(game.currentScreen, 3);
            press(game.currentScreen, 1);
            check(game.currentScreen == parent && GL11.glGetError() == GL11.GL_NO_ERROR, "menu preview cleanup");
            return null;
        });
    }

    private static boolean stageChanged(Minecraft game, File before, File after) throws Exception {
        java.awt.image.BufferedImage a = javax.imageio.ImageIO.read(before), b = javax.imageio.ImageIO.read(after);
        int[] bounds = run(() -> {
            String[] fields = {"stageX", "stageY", "stageWidth", "stageHeight"};
            int[] result = new int[5];
            int scale = new net.minecraft.client.gui.ScaledResolution(game).getScaleFactor();
            for (int i = 0; i < fields.length; i++) {
                java.lang.reflect.Field field = WeaponSkinScreen.class.getDeclaredField(fields[i]);
                field.setAccessible(true);
                result[i] = field.getInt(game.currentScreen) * scale;
            }
            result[4] = scale;
            return result;
        });
        int changed = 0;
        for (int y = bounds[1]+17*bounds[4]; y < bounds[1]+bounds[3]-2; y++) {
            for (int x = bounds[0]+2; x < bounds[0]+bounds[2]-2; x++) {
                if (a.getRGB(x,y) != b.getRGB(x,y) && ++changed > 40) return true;
            }
        }
        return false;
    }

    static void verify(Minecraft game) throws Exception {
        check(game.getResourceManager().getResourceDomains().contains("wtyj"), "built-in knife assets");
        KnifeSkins knives = game.getHanabi().knives();
        run(() -> {
            GuiScreen options = new net.minecraft.client.gui.GuiOptions(null, game.gameSettings);
            game.displayGuiScreen(options);
            java.lang.reflect.Field buttons = GuiScreen.class.getDeclaredField("buttonList");
            buttons.setAccessible(true);
            for (Object button : (java.util.List<?>)buttons.get(options))
                check(((GuiButton)button).id != 211, "weapon skin entry removed from Options");
            game.displayGuiScreen(null);
            game.inGameHasFocus = true; // The smoke client hides its window.
            game.gameSettings.weaponSkinSettings.menuKey.set(25);
            sendKey(GLFW_KEY_K);
            sendKey(GLFW_KEY_P);
            game.thePlayer.inventory.currentItem = 0;
            knives.assign(WeaponTarget.AXES, "eternal_axe");
            check(knives.display(new ItemStack(Items.wooden_axe), "ground"), "axe group render");
            knives.assign(WeaponTarget.AXES, null);
            knives.assign(WeaponTarget.BOW, "future_butterfly");
            ItemStack bow = new ItemStack(Items.bow);
            check(knives.display(bow, "fixed"), "bow skin render");
            game.thePlayer.setItemInUse(bow, 5);
            check(!knives.firstPerson(game, bow, 0, 0), "vanilla bow draw");
            game.thePlayer.clearItemInUse();
            knives.assign(WeaponTarget.BOW, null);
            check(!knives.display(new ItemStack(Items.apple), "ground"), "non-weapon fallback");
            return null;
        });
        until(() -> game.currentScreen instanceof WeaponSkinScreen, "weapon skin shortcut");
        run(() -> {
            press(game.currentScreen, 301); // RGX Dagger for the held diamond sword.
            check("future_dagger".equals(knives.assigned(WeaponTarget.DIAMOND_SWORD)), "held weapon mapping");
            press(game.currentScreen, 100 + WeaponTarget.IRON_SWORD.ordinal());
            press(game.currentScreen, 300);
            check("future_butterfly".equals(knives.effective(WeaponTarget.IRON_SWORD)), "second weapon mapping");
            return null;
        });
        until(game::isGamePaused, "weapon screen paused the singleplayer world");
        run(() -> { press(game.currentScreen, 11); return null; });
        Thread.sleep(150);
        File paused = capture(game, "paused-preview-start");
        Thread.sleep(420);
        check(stageChanged(game, paused, capture(game, "weapon-skins")), "inspect animates while paused");
        run(() -> {
            press(game.currentScreen, 2); // Return to the held weapon.
            press(game.currentScreen, 4); // Restore inheritance.
            press(game.currentScreen, 1);
            check(game.currentScreen == null, "return to world");
            return null;
        });
        for (String skin : knives.choices) {
            run(() -> {
                knives.assign(WeaponTarget.SWORDS, skin);
                check(knives.display(game.thePlayer.getHeldItem(), "ground"), "ground model " + skin);
                check(knives.display(game.thePlayer.getHeldItem(), "fixed"), "frame model " + skin);
                return null;
            });
            int equippedTick = run(() -> game.thePlayer.ticksExisted);
            until(() -> game.thePlayer.ticksExisted > equippedTick + 42, "draw " + skin);
            capture(game, skin);
        }
        run(() -> {
            knives.assign(WeaponTarget.SWORDS, "future_butterfly");
            game.inGameHasFocus = true;
            game.gameSettings.weaponSkinSettings.inspectKey.set(35);
            sendKey(GLFW_KEY_H);
            ResourceLocation inspect = new ResourceLocation("wtyj:melee/future_butterfly/future_butterfly_inspect");
            check(game.getSoundHandler().getSound(inspect) != null, "inspect sound event");
            return null;
        });
        Thread.sleep(1250);
        capture(game, "inspect");
        java.lang.reflect.Field playing = KnifeSkins.class.getDeclaredField("playing");
        playing.setAccessible(true);
        net.minecraft.client.audio.ISound inspectSound = run(() -> {
            for (Object cue : (java.util.List<?>)playing.get(knives)) {
                net.minecraft.client.audio.ISound sound = (net.minecraft.client.audio.ISound)cue;
                if (sound.getSoundLocation().getResourcePath().endsWith("future_butterfly_inspect")) return sound;
            }
            throw new AssertionError("inspect timeline cue");
        });
        run(() -> { KeyBinding.onTick(game.gameSettings.keyBindAttack.getKeyCode()); return null; });
        Thread.sleep(250);
        capture(game, "swing");
        until(() -> !game.getSoundHandler().isSoundPlaying(inspectSound), "swing interrupted inspect sound");
        run(() -> { KeyBinding.onTick(game.gameSettings.knifeHeavy.getKeyCode()); return null; });
        Thread.sleep(300);
        capture(game, "heavy");
        run(() -> { game.gameSettings.thirdPersonView = 1; return null; });
        Thread.sleep(200);
        capture(game, "third-person");
        run(() -> {
            game.gameSettings.thirdPersonView = 0;
            game.thePlayer.inventory.currentItem = 1;
            return null;
        });
        Thread.sleep(300);
        run(() -> {
            check(((java.util.List<?>)playing.get(knives)).isEmpty(), "switching slots cleared knife audio");
            game.thePlayer.inventory.currentItem = 0;
            net.optifine.shaders.Shaders.setShaderPack("(internal)");
            net.optifine.shaders.Shaders.uninit();
            return null;
        });
        until(() -> net.optifine.Config.isShaders(), "OptiFine internal shaders");
        Thread.sleep(700);
        capture(game, "internal-shaders");
        run(() -> {
            net.optifine.shaders.Shaders.setShaderPack("OFF");
            net.optifine.shaders.Shaders.uninit();
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "knife render GL state");
            return null;
        });
        verifyAutoInspect(game, knives);
        run(() -> {
            game.refreshResources();
            check(knives.display(new ItemStack(Items.iron_sword), "fixed"), "knife resource reload");
            knives.assign(WeaponTarget.SWORDS, null);
            knives.assign(WeaponTarget.IRON_SWORD, null);
            check(!knives.display(new ItemStack(Items.iron_sword), "fixed"), "disabled fallback");
            game.thePlayer.inventory.currentItem = 0;
            return null;
        });
    }

    private static void verifyAutoInspect(Minecraft game, KnifeSkins knives) throws Exception {
        java.lang.reflect.Field idle = KnifeSkins.class.getDeclaredField("idleInspectTicks");
        idle.setAccessible(true);
        java.lang.reflect.Field action = KnifeSkins.class.getDeclaredField("action");
        action.setAccessible(true);
        java.lang.reflect.Method tickIdle = KnifeSkins.class.getDeclaredMethod("tickIdleInspect", Minecraft.class, boolean.class);
        tickIdle.setAccessible(true);
        until(() -> game.thePlayer.onGround && action.get(knives) == null, "weapon equipped and stationary");
        run(() -> {
            game.inGameHasFocus = true; // Simulate focused gameplay without raising the smoke client window.
            idle.setInt(knives, 0);
            tickIdle.invoke(knives, game, true);
            check(idle.getInt(knives) >= 299 && idle.getInt(knives) <= 699, "idle inspect countdown range");
            tickIdle.invoke(knives, game, false);
            check(idle.getInt(knives) == 0 && action.get(knives) == null, "no automatic inspect while unfocused");

            idle.setInt(knives, 1);
            game.gameSettings.thirdPersonView = 1;
            tickIdle.invoke(knives, game, true);
            check(idle.getInt(knives) == 0 && action.get(knives) == null, "no automatic inspect in third person");
            game.gameSettings.thirdPersonView = 0;

            game.gameSettings.weaponSkinSettings.autoInspect.set(false);
            idle.setInt(knives, 1);
            tickIdle.invoke(knives, game, true);
            check(idle.getInt(knives) == 0 && action.get(knives) == null, "automatic inspect respects its setting");

            game.gameSettings.weaponSkinSettings.autoInspect.set(true);
            idle.setInt(knives, 1);
            tickIdle.invoke(knives, game, true);
            check(action.get(knives) != null, "stationary weapon plays the scheduled inspect");
            return null;
        });
    }

    private static void sendKey(int key) throws Exception {
        java.lang.reflect.Method input = net.minecraft.client.platform.Keyboard.class
            .getDeclaredMethod("onKey", int.class, int.class, int.class);
        input.setAccessible(true);
        int scan = glfwGetKeyScancode(key);
        input.invoke(null, key, scan, GLFW_PRESS);
        input.invoke(null, key, scan, GLFW_RELEASE);
    }

    private static void press(GuiScreen screen, int id) throws Exception {
        java.lang.reflect.Field field = GuiScreen.class.getDeclaredField("buttonList");
        field.setAccessible(true);
        for (Object element : (java.util.List<?>)field.get(screen)) {
            GuiButton button = (GuiButton)element;
            if (button.id != id || !button.enabled) continue;
            java.lang.reflect.Method click = GuiScreen.class.getDeclaredMethod("mouseClicked", int.class, int.class, int.class);
            click.setAccessible(true);
            click.invoke(screen, button.xPosition + 3, button.yPosition + 3, 0);
            return;
        }
        throw new AssertionError("Missing screen control " + id);
    }

    private static File capture(Minecraft game, String name) throws Exception {
        return run(() -> {
            File dir = game.mcDataDir;
            String file = "knife-" + name.replace(':', '-').replace('/', '-') + ".png";
            ScreenShotHelper.saveScreenshot(dir, file, game.displayWidth, game.displayHeight, game.getFramebuffer());
            File shot = new File(new File(dir, "screenshots"), file);
            check(shot.isFile(), "knife screenshot " + name);
            return shot;
        });
    }
}
