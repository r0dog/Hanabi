package cn.hanabi.features;

import static org.lwjgl.glfw.GLFW.*;

import cn.hanabi.module.ClientModule;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.concurrent.Callable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.main.Main;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

/** Opens each liquid glass screen in a real client and saves a screenshot of it for review. */
public final class GlassSmoke {
    static Minecraft mc;

    /** Runs on the client thread. If that thread does not get to it in a minute, says where it is stuck. */
    static <T> T run(Callable<T> c) throws Exception {
        try {
            return mc.addScheduledTask(c).get(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException stuck) {
            for (java.util.Map.Entry<Thread, StackTraceElement[]> thread : Thread.getAllStackTraces().entrySet()) {
                String name = thread.getKey().getName();
                if (!name.equals("Client thread") && !name.equals("main") && !name.equals("Server thread")) continue;
                System.out.println("STUCK " + name);
                for (StackTraceElement at : thread.getValue()) System.out.println("    at " + at);
            }
            throw new AssertionError("the client thread is stuck");
        }
    }

    static void until(Callable<Boolean> c, String what) throws Exception {
        for (int i = 0; i < 400; i++) {
            if (run(c)) return;
            Thread.sleep(100);
        }
        throw new AssertionError(what);
    }

    static void shot(String name) throws Exception {
        Thread.sleep(900);
        run(() -> {
            if (org.lwjgl.opengl.GL11.glGetError() != 0) throw new AssertionError("GL error before " + name);
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, name + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            return null;
        });
    }

    static Field field(Object target, String name) throws Exception {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    static void set(Object target, String name, Object value) throws Exception { field(target, name).set(target, value); }
    static Object get(Object target, String name) throws Exception { return field(target, name).get(target); }

    /** Design units per the interface's own rule: a 1280 x 760 area always fits the window. */
    static float unit() { return Math.max(.7f, Math.min(2.6f, Math.min(mc.displayWidth / 1280f, mc.displayHeight / 760f))); }
    static float unitsWide() { return mc.displayWidth / unit(); }
    static float unitsHigh() { return mc.displayHeight / unit(); }

    /** A real left click at a point given in design units, delivered through the window's input callbacks. */
    static void click(float x, float y) throws Exception {
        run(() -> {
            Class<?> mouse = Class.forName("cn.hanabi.platform.Mouse");
            java.lang.reflect.Method move = mouse.getDeclaredMethod("onPosition", double.class, double.class);
            java.lang.reflect.Method button = mouse.getDeclaredMethod("onButton", int.class, int.class);
            move.setAccessible(true);
            button.setAccessible(true);
            double toWindow = cn.hanabi.platform.GameWindow.getWidth() / (double) cn.hanabi.platform.GameWindow.getFramebufferWidth();
            move.invoke(null, x * unit() * toWindow, y * unit() * toWindow);
            button.invoke(null, 0, 1);
            button.invoke(null, 0, 0);
            return null;
        });
        Thread.sleep(250);
    }

    static String page() throws Exception {
        if (mc.currentScreen == null || !mc.currentScreen.getClass().getSimpleName().equals("GlassScreen")) return "";
        return get(mc.currentScreen, "page").getClass().getSimpleName();
    }

    /** Where the open list page drew its heading. */
    static float listTop() throws Exception {
        Thread.sleep(300);
        return run(() -> (Float) get(get(mc.currentScreen, "page"), "top"));
    }

    static void menuClicks() throws Exception {
        float top = unitsHigh() * .5f - .48f * 320.8f;
        click(72 + 135, top + 66.8f + 28);
        until(() -> page().equals("GlassWorlds"), "clicking Singleplayer opens the world list");
        click(72 + 23, listTop() + 23);
        until(() -> mc.currentScreen instanceof GuiMainMenu, "the back button returns to the menu");
        click(72 + 135, top + 66.8f + 66 + 28);
        until(() -> page().equals("GlassServers"), "clicking Multiplayer opens the server list");
        click(72 + 23, listTop() + 23);
        until(() -> mc.currentScreen instanceof GuiMainMenu, "the back button returns to the menu");
        click(72 + 135, top + 66.8f + 2 * 66 + 28);
        until(() -> mc.currentScreen instanceof net.minecraft.client.gui.GuiOptions, "clicking Options opens the options");
        run(() -> { mc.displayGuiScreen(new GuiMainMenu()); return null; });
    }

    static void clickGuiClicks(GuiScreen gui) throws Exception {
        Thread.sleep(500);
        float left = (unitsWide() - 998) * .5f, row = 160;
        ClientModule aura = module("killaura");
        boolean before = run(aura::isEnabled);
        click(left + 80, row);
        until(() -> aura.isEnabled() != before, "clicking a module row toggles it");
        click(left + 169, row);
        until(() -> get(gui, "picked") == aura, "clicking the arrow opens the settings beside the row");
        click(left + 198 + 250, 92 + 36);
        until(() -> aura.isEnabled() == before, "the switch in the settings panel toggles the module");
        click(left + 198 + 100, unitsHigh() - 12);
        until(() -> get(gui, "picked") == null, "clicking outside closes the settings");
    }

    static void fireworks(float[][] points) throws Exception {
        run(() -> {
            java.lang.reflect.Method poke = Class.forName("cn.hanabi.ui.LakeScene").getDeclaredMethod("poke", float.class, float.class);
            poke.setAccessible(true);
            for (float[] p : points) poke.invoke(null, p[0], p[1]);
            return null;
        });
    }

    /** Answers server list pings on a local port the way a server does, so the list has real data to show. */
    static void fakeServer(int port, String version, int protocol, int online, String motd, String[] names, int hue) throws Exception {
        java.awt.image.BufferedImage icon = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++)
            icon.setRGB(x, y, 0xff000000 | java.awt.Color.HSBtoRGB(hue / 360f + (x + y) / 900f, .55f, .35f + .5f * y / 64f));
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(icon, "png", png);
        StringBuilder sample = new StringBuilder();
        for (String name : names) sample.append(sample.length() == 0 ? "" : ",").append("{\"name\":\"").append(name).append("\",\"id\":\"00000000-0000-0000-0000-000000000000\"}");
        String json = "{\"version\":{\"name\":\"" + version + "\",\"protocol\":" + protocol + "},\"players\":{\"max\":200,\"online\":" + online
                + ",\"sample\":[" + sample + "]},\"description\":{\"text\":\"" + motd + "\"},\"favicon\":\"data:image/png;base64,"
                + java.util.Base64.getEncoder().encodeToString(png.toByteArray()) + "\"}";
        java.net.ServerSocket server = new java.net.ServerSocket(port, 8, java.net.InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(() -> {
            while (true) {
                try (java.net.Socket socket = server.accept()) {
                    java.io.DataInputStream in = new java.io.DataInputStream(socket.getInputStream());
                    java.io.DataOutputStream out = new java.io.DataOutputStream(socket.getOutputStream());
                    in.readFully(new byte[readVarInt(in)]);
                    in.readFully(new byte[readVarInt(in)]);
                    byte[] text = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
                    body.write(0);
                    writeVarInt(body, text.length);
                    body.write(text);
                    writeVarInt(out, body.size());
                    out.write(body.toByteArray());
                    out.flush();
                    byte[] ping = new byte[readVarInt(in)];
                    in.readFully(ping);
                    Thread.sleep(port % 7 * 6);
                    writeVarInt(out, ping.length);
                    out.write(ping);
                    out.flush();
                } catch (Exception ignored) {
                }
            }
        }, "fake server " + port);
        thread.setDaemon(true);
        thread.start();
    }

    static int readVarInt(java.io.DataInputStream in) throws java.io.IOException {
        int value = 0, shift = 0, b;
        do {
            b = in.readByte();
            value |= (b & 127) << shift;
            shift += 7;
        } while ((b & 128) != 0);
        return value;
    }

    static void writeVarInt(java.io.OutputStream out, int value) throws java.io.IOException {
        while ((value & -128) != 0) {
            out.write(value & 127 | 128);
            value >>>= 7;
        }
        out.write(value);
    }

    static void menus() throws Exception {
        if (!new java.io.File(mc.mcDataDir, "saves/glass/hanabi-preview.png").isFile()) throw new AssertionError("a picture of the world is saved while playing");
        fakeServer(25599, "1.8.9", 47, 128, "§bHanabi Test §7· §fBed Wars, Duels, Practice\n§eDouble coins this weekend",
                new String[]{"Notch", "jeb_", "Dinnerbone", "Grumm", "Searge", "ProfMobius", "TheMogMiner", "EvilSeph", "Marc_IRL", "kingbdogz"}, 205);
        fakeServer(25598, "Paper 1.20.4", 765, 31, "Practice server", new String[]{"Steve", "Alex"}, 20);
        run(() -> {
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            net.minecraft.client.multiplayer.ServerList list = new net.minecraft.client.multiplayer.ServerList(mc);
            String[][] servers = {{"Hanabi Test", "127.0.0.1:25599"}, {"Practice", "127.0.0.1:25598"}, {"Survival", "localhost:25597"},
                    {"Minigames", "glass-smoke.invalid"}, {"Friends", "127.0.0.1:25596"}};
            for (String[] s : servers) list.addServerData(new net.minecraft.client.multiplayer.ServerData(s[0], s[1], false));
            list.saveServerList();
            return null;
        });
        until(() -> mc.currentScreen instanceof GuiMainMenu && mc.theWorld == null, "back at the menu");
        Thread.sleep(700);
        fireworks(new float[][]{{.62f, .2f}, {.82f, .12f}, {.2f, .16f}});
        Thread.sleep(1300);
        shot("11-menu");
        fireworks(new float[][]{{.5f, .8f}, {.7f, .7f}, {.72f, .25f}});
        run(() -> { mc.displayGuiScreen(new net.minecraft.client.gui.GuiSelectWorld(mc.currentScreen)); return null; });
        until(() -> mc.currentScreen.getClass().getSimpleName().equals("GlassScreen"), "world list");
        shot("12-worlds");
        Object worlds = run(() -> get(mc.currentScreen, "page"));
        run(() -> { set(worlds, "asking", 0); return null; });
        shot("13-worlds-delete");
        run(() -> {
            java.lang.reflect.Method edit = worlds.getClass().getSuperclass().getDeclaredMethod("edit", int.class);
            edit.setAccessible(true);
            edit.invoke(worlds, 0);
            return null;
        });
        shot("14-worlds-rename");
        run(() -> { mc.displayGuiScreen(new net.minecraft.client.gui.GuiMultiplayer(new GuiMainMenu())); return null; });
        Thread.sleep(2500);
        shot("15-servers");
        Object servers = run(() -> get(mc.currentScreen, "page"));
        run(() -> { set(servers, "selected", 1); return null; });
        shot("15-servers-old");
        run(() -> { set(servers, "selected", 3); return null; });
        shot("15-servers-down");
        float listY = listTop() + 66;
        click(72 + 200, listY + 9 + 2 * 64 + 31);
        until(() -> (Integer) get(servers, "selected") == 2, "clicking a server row selects it");
        run(() -> {
            java.lang.reflect.Method edit = servers.getClass().getSuperclass().getDeclaredMethod("edit", int.class);
            edit.setAccessible(true);
            edit.invoke(servers, 1);
            return null;
        });
        shot("16-servers-edit");
        run(() -> {
            mc.currentScreen.onGuiClosed();
            mc.currentScreen.initGui();
            java.lang.reflect.Method type = servers.getClass().getDeclaredMethod("type", int.class);
            type.setAccessible(true);
            type.invoke(servers, 2);
            return null;
        });
        shot("17-servers-add");
    }

    /** A real left click at a point given in the game's own GUI units. */
    static void clickGui(float x, float y) throws Exception {
        float scale = new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
        click(x * scale / unit(), y * scale / unit());
    }

    /** A real left click on one of the current screen's buttons. */
    static void clickButton(int id) throws Exception {
        net.minecraft.client.gui.GuiButton button = run(() -> {
            for (Object o : (java.util.List<?>) get(mc.currentScreen, "buttonList"))
                if (((net.minecraft.client.gui.GuiButton) o).id == id) return (net.minecraft.client.gui.GuiButton) o;
            throw new AssertionError("no button " + id);
        });
        clickGui(button.xPosition + button.getButtonWidth() / 2f, button.yPosition + 10);
    }

    static void open(Callable<GuiScreen> make, String name) throws Exception {
        run(() -> { mc.displayGuiScreen(make.call()); return null; });
        shot(name);
    }

    /** The game's own screens in the liquid glass look. */
    static void screens() throws Exception {
        run(() -> { mc.displayGuiScreen(new GuiMainMenu()); return null; });
        open(() -> new net.minecraft.client.gui.GuiOptions(new GuiMainMenu(), mc.gameSettings), "20-options");
        clickButton(200);
        until(() -> mc.currentScreen instanceof GuiMainMenu, "clicking Done in the options returns to the menu");
        open(() -> new net.minecraft.client.gui.GuiVideoSettings(new GuiMainMenu(), mc.gameSettings), "21-video");
        open(() -> new net.minecraft.client.gui.GuiControls(new GuiMainMenu(), mc.gameSettings), "22-controls");
        open(() -> new net.minecraft.client.gui.GuiLanguage(new GuiMainMenu(), mc.gameSettings, mc.getLanguageManager()), "23-language");
        open(() -> new net.minecraft.client.gui.GuiScreenResourcePacks(new GuiMainMenu()), "24-packs");
        open(() -> new net.minecraft.client.gui.GuiScreenOptionsSounds(new GuiMainMenu(), mc.gameSettings), "25-sounds");
        open(() -> new net.minecraft.client.gui.GuiCreateWorld(new GuiMainMenu()), "26-create-world");
        open(() -> new net.minecraft.client.gui.GuiDisconnected(new GuiMainMenu(), "connect.failed",
                new net.minecraft.util.ChatComponentText("Connection refused: no further information")), "27-disconnected");
        open(() -> new net.minecraft.client.gui.GuiYesNo((result, id) -> {}, "Are you sure you want to delete this world?",
                "'New World' will be lost forever! (A long time!)", 0), "28-confirm");
        open(() -> new cn.hanabi.account.GuiAltManager(new GuiMainMenu()), "29-accounts");
        run(() -> {
            // The loading screen draws into its own target between frames, so save that target.
            mc.loadingScreen.resetProgressAndMessage("Loading world");
            mc.loadingScreen.displayLoadingString("Building terrain");
            Thread.sleep(150);
            mc.loadingScreen.setLoadingProgress(40);
            net.minecraft.client.shader.Framebuffer target = (net.minecraft.client.shader.Framebuffer) get(mc.loadingScreen, "framebuffer");
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, "30-loading.png", mc.displayWidth, mc.displayHeight, target);
            return null;
        });
        run(() -> {
            mc.launchIntegratedServer("glass", "glass",
                new WorldSettings(4096L, WorldSettings.GameType.CREATIVE, false, false, WorldType.DEFAULT));
            return null;
        });
        until(() -> mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted > 40, "world");
        run(() -> { mc.thePlayer.rotationPitch = 8; return null; });
        Thread.sleep(1500);
        open(() -> new net.minecraft.client.gui.GuiIngameMenu(), "31-pause");
        float top = unitsHigh() * .5f - .48f * (66.8f + 6 * 66 - 10);
        click(72 + 135, top + 66.8f + 66 + 28);
        until(() -> mc.currentScreen instanceof net.minecraft.client.gui.GuiOptions, "clicking Options in the pause menu opens the options");
        shot("32-pause-options");
        open(() -> new net.minecraft.client.gui.GuiShareToLan(new net.minecraft.client.gui.GuiIngameMenu()), "33-lan");
        open(() -> new net.minecraft.client.gui.achievement.GuiStats(new net.minecraft.client.gui.GuiIngameMenu(), mc.thePlayer.getStatFileWriter()), "34-stats");
        open(() -> new net.minecraft.client.gui.GuiGameOver(), "35-death");
        open(() -> new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer), "36-inventory");
        open(() -> new net.minecraft.client.gui.GuiIngameMenu(), "37-pause-again");
        click(72 + 135, top + 66.8f + 28);
        until(() -> mc.currentScreen == null, "clicking Back to Game closes the pause menu");
    }

    /** The item and module choosers that open from list settings. */
    static void pickers(GuiScreen gui) throws Exception {
        java.lang.reflect.Method open = null;
        for (java.lang.reflect.Method m : gui.getClass().getDeclaredMethods()) if (m.getName().equals("openPicker")) open = m;
        open.setAccessible(true);
        java.lang.reflect.Method opener = open;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ClientModule module : run(() -> new java.util.ArrayList<>(mc.getHanabi().modules().all()))) {
            for (cn.hanabi.module.Setting<?> setting : module.settings()) {
                if (!(setting.get() instanceof java.util.Collection) || !seen.add(setting.getClass().getSimpleName())) continue;
                run(() -> { set(gui, "picked", module); opener.invoke(gui, module, setting); return null; });
                shot("10-picker-" + seen.size());
                run(() -> {
                    java.lang.reflect.Method close = gui.getClass().getDeclaredMethod("closePicker");
                    close.setAccessible(true);
                    close.invoke(gui);
                    return null;
                });
            }
        }
        if (seen.isEmpty()) throw new AssertionError("no list setting to open a chooser for");
    }

    static void toggle(String id, boolean on) { mc.getHanabi().modules().setEnabled(id, on); }
    static ClientModule module(String id) { return mc.getHanabi().modules().get(id); }

    static void probe() throws Exception {
        while ((mc = Minecraft.getMinecraft()) == null) Thread.sleep(50);
        until(() -> mc.currentScreen instanceof GuiMainMenu, "menu");
        run(() -> { glfwHideWindow(glfwGetCurrentContext()); return null; });
        // the opening, held at three moments and drawn over a cleared frame
        Class<?> menu = Class.forName("cn.hanabi.ui.GlassMainMenu");
        Field intro = menu.getDeclaredField("intro"), clock = menu.getDeclaredField("introClock");
        intro.setAccessible(true);
        clock.setAccessible(true);
        for (float at : new float[]{.2f, .75f, 1.1f}) {
            run(() -> {
                intro.setFloat(null, at);
                clock.setLong(null, 0);
                mc.getFramebuffer().bindFramebuffer(true);
                mc.entityRenderer.setupOverlayRendering();
                mc.currentScreen.drawScreen(0, 0, 0);
                ScreenShotHelper.saveScreenshot(mc.mcDataDir, "0-intro-" + Math.round(at * 100) + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                return null;
            });
            Thread.sleep(300);
        }
        Thread.sleep(1500);
        if (run(() -> intro.getFloat(null)) >= 0) throw new AssertionError("the opening does not end");
        shot("1-menu");
        run(() -> {
            mc.getFramebuffer().bindFramebuffer(true);
            new cn.hanabi.ui.StartupScreen(mc).paint(62);
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, "0-startup.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            return null;
        });
        if ("screens".equals(System.getProperty("glass.part"))) {
            screens();
            Files.write(Paths.get("verified"), Arrays.asList("PASS"));
            System.out.println("HANABI_GLASS_SMOKE_PASS");
            return;
        }
        menuClicks();
        run(() -> { mc.getHanabi().clickGui().open(mc, mc.currentScreen); return null; });
        shot("2-menu-clickgui");
        run(() -> { mc.displayGuiScreen(new GuiMainMenu()); return null; });
        run(() -> {
            mc.launchIntegratedServer("glass", "glass",
                new WorldSettings(4096L, WorldSettings.GameType.CREATIVE, false, false, WorldType.DEFAULT));
            return null;
        });
        until(() -> mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted > 40, "world");
        run(() -> {
            for (String id : new String[]{"sprint", "fullbright", "autoarmor", "nofall", "killaura", "velocity", "esp", "nametags", "targethud", "scoreboard"})
                if (module(id) != null) toggle(id, true);
            mc.thePlayer.rotationPitch = 12;
            mc.getIntegratedServer().addScheduledTask(() -> {
                EntityPlayerMP p = mc.getIntegratedServer().getConfigurationManager().getPlayerByUsername("Hanabi");
                p.worldObj.setWorldTime(6000);
                Scoreboard board = p.worldObj.getScoreboard();
                ScoreObjective o = board.addScoreObjective("bw", IScoreObjectiveCriteria.DUMMY);
                o.setDisplayName("Bed Wars");
                board.setObjectiveInDisplaySlot(1, o);
                String[] names = {"\u00a7cRed", "\u00a79Blue", "\u00a7aGreen", "\u00a7eYellow", "Kills", "Final Kills", "Beds Broken"};
                int[] values = {7, 6, 5, 4, 3, 2, 1};
                for (int i = 0; i < names.length; i++) board.getValueFromObjective(names[i], o).setScorePoints(values[i]);
            });
            return null;
        });
        Thread.sleep(2500);
        shot("3-hud");
        run(() -> {
            mc.getIntegratedServer().addScheduledTask(() -> {
                EntityPlayerMP p = mc.getIntegratedServer().getConfigurationManager().getPlayerByUsername("Hanabi");
                EntityVillager v = new EntityVillager(p.worldObj);
                net.minecraft.util.Vec3 look = p.getLookVec();
                v.setPosition(p.posX + look.xCoord * 2.2, p.posY, p.posZ + look.zCoord * 2.2);
                v.setCustomNameTag("BedDefender");
                v.setHealth(13);
                p.worldObj.spawnEntityInWorld(v);
            });
            toggle("killaura", false);
            return null;
        });
        Thread.sleep(1500);
        shot("4-target-toast");
        // every name tag style and target style, with the smaller HUD pieces on
        run(() -> {
            for (String id : new String[]{"radar", "waypoints", "item_counter"}) if (module(id) != null) toggle(id, true);
            mc.getHanabi().features().overlays.waypoint.text.set("120 64 -340");
            return null;
        });
        String[][] looks = {{"dual_gauge", "text_only"}, {"health_glass", "prism_hud"}, {"team_badge", "dial_hud"}, {"classic_tag", "armory_hud"}};
        for (int i = 0; i < looks.length; i++) {
            String[] look = looks[i];
            run(() -> {
                mc.getHanabi().features().overlays.nameStyle.set(look[0]);
                mc.getHanabi().features().display.targetHud.mode.set(look[1]);
                return null;
            });
            shot("4-names-" + (i + 1) + "-" + look[0]);
        }
        // match notices arrive through chat; the banner, the warning and a hit number are drawn straight over the last frame
        run(() -> {
            mc.getHanabi().notifications.matchMessage(mc, new net.minecraft.util.ChatComponentText("BED DESTRUCTION > Red Bed was destroyed by Steve!"), (byte) 0);
            mc.getHanabi().notifications.matchMessage(mc, new net.minecraft.util.ChatComponentText("You will respawn in 5 seconds!"), (byte) 0);
            return null;
        });
        Thread.sleep(600);
        run(() -> {
            net.minecraft.client.gui.ScaledResolution res = new net.minecraft.client.gui.ScaledResolution(mc);
            mc.getFramebuffer().bindFramebuffer(true);
            mc.entityRenderer.setupOverlayRendering();
            cn.hanabi.ui.GlassHud.warning(mc, "Low health", 7, 1);
            cn.hanabi.ui.GlassHud.banner(mc, "The Nether", "Entered", res.getScaledHeight() * .62f, res.getScaledHeight(), 1);
            cn.hanabi.ui.GlassHud.label(mc, "-4.5", res.getScaledWidth() / 2f, res.getScaledHeight() / 2f - 14, 13, 0xffffdcac);
            ScreenShotHelper.saveScreenshot(mc.mcDataDir, "4-hud-notices.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            return null;
        });
        run(() -> { mc.getHanabi().clickGui().open(mc, null); return null; });
        until(() -> mc.currentScreen != null && mc.currentScreen.getClass().getSimpleName().equals("GlassClickGui"), "ClickGUI entry");
        GuiScreen gui = run(() -> mc.currentScreen);
        clickGuiClicks(gui);
        shot("5-clickgui");
        run(() -> { set(gui, "picked", module("killaura")); return null; });
        shot("6-settings");
        run(() -> { set(gui, "picked", module("hud")); return null; });
        shot("7-settings-hud");
        // the colour editor: unfold it, then pick black and a full colour with real clicks
        cn.hanabi.module.ColorSetting ink = (cn.hanabi.module.ColorSetting) get(module("text_shadows"), "ink");
        run(() -> { set(gui, "picked", module("text_shadows")); set(gui, "openColor", ink); return null; });
        shot("7-color");
        float[] field = run(() -> {
            for (Object zone : (java.util.List<?>) get(gui, "zones")) {
                float[] z = (float[]) zone;
                if (Math.abs(z[3] - z[1] - 120) < .01f) return z;
            }
            return null;
        });
        if (field == null) throw new AssertionError("the colour editor has no saturation and brightness field");
        click(field[2] - 1, field[1] + 1);
        int bright = ink.get().first;
        if (Math.max(bright >> 16 & 255, Math.max(bright >> 8 & 255, bright & 255)) < 250)
            throw new AssertionError("the top right of the colour field is not a full colour: " + Integer.toHexString(bright));
        shot("7-color-full");
        click(field[0] + 1, field[3] - 1);
        if ((ink.get().first & 0xffffff) > 0x060606)
            throw new AssertionError("the bottom left of the colour field is not black: " + Integer.toHexString(ink.get().first));
        run(() -> { set(gui, "picked", module("scaffold")); toggle("fly", true); return null; });
        shot("8-settings-left");
        run(() -> { set(gui, "picked", null); set(gui, "home", true); return null; });
        shot("9-interface");
        run(() -> { set(gui, "home", false); set(gui, "arranging", true); return null; });
        shot("10-arrange");
        for (String style : new String[]{"text_only", "prism_hud", "dial_hud", "armory_hud"}) {
            run(() -> { mc.getHanabi().features().display.targetHud.mode.set(style); return null; });
            shot("10-target-" + style);
        }
        run(() -> { mc.getHanabi().features().display.targetHud.mode.set("panel"); return null; });
        run(() -> { set(gui, "arranging", false); return null; });
        pickers(gui);
        run(() -> { mc.displayGuiScreen(null); return null; });
        menus();
        Files.write(Paths.get("verified"), Arrays.asList("PASS"));
        System.out.println("HANABI_GLASS_SMOKE_PASS");
    }

    public static void main(String[] args) {
        Thread t = new Thread(() -> {
            try {
                probe();
            } catch (Throwable failure) {
                failure.printStackTrace();
            } finally {
                if (mc != null) mc.shutdown();
            }
        });
        t.setDaemon(true);
        t.start();
        Main.main(args);
    }
}
