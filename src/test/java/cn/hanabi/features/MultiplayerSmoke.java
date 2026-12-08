package cn.hanabi.features;

import static org.lwjgl.glfw.GLFW.*;

import cn.hanabi.module.Setting;
import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.main.Main;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.*;

/** Two game processes, an isolated save and a TCP endpoint bound exclusively to loopback. */
public final class MultiplayerSmoke {
    private static final String GUEST = "HanabiGuest";
    private static final BlockPos PLATFORM = new BlockPos(8, 20, 8);
    private static final Path SYNC = Paths.get(System.getProperty("hanabi.probe.sync", ".")).toAbsolutePath();
    private static Minecraft mc;

    private static <T> T client(Callable<T> action) throws Exception {
        return mc.addScheduledTask(action).get(20, TimeUnit.SECONDS);
    }
    private static void await(String description, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(55);
        while (!condition.call()) {
            if (System.nanoTime() > deadline)
                throw new AssertionError(description);
            Thread.sleep(50);
        }
    }
    private static void signal(String name) throws Exception {
        Files.createFile(SYNC.resolve(name));
    }
    private static void waitFor(String name, Process guest) throws Exception {
        await(name, () -> {
            if (!guest.isAlive() && !Files.exists(SYNC.resolve(name)))
                throw new AssertionError("Guest exited before " + name);
            return Files.exists(SYNC.resolve(name));
        });
    }

    private static void host(String[] args) throws Exception {
        client(() -> {
            mc.launchIntegratedServer("tcp", "tcp",
                new WorldSettings(17, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT));
            return null;
        });
        await("host world",
            () -> client(() -> mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted > 8));
        IntegratedServer server = mc.getIntegratedServer();
        InetAddress loop = InetAddress.getByName("127.0.0.1");
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, loop)) {
            port = socket.getLocalPort();
        }
        server
            .callFromMainThread(() -> {
                server.setOnlineMode(false);
                server.getNetworkSystem().addLanEndpoint(loop, port);
                return null;
            })
            .get();
        Path guestDir = Files.createDirectory(SYNC.resolve("guest"));
        Files.copy(SYNC.resolve("options.txt"), guestDir.resolve("options.txt"));
        List<String> command = new ArrayList<>();
        command.add(new File(System.getProperty("java.home"), "bin/java").getPath());
        if (System.getProperty("os.name").startsWith("Mac"))
            command.add("-XstartOnFirstThread");
        Collections.addAll(command, "-Xmx900m", "-Djava.library.path=" + System.getProperty("java.library.path"),
            "-Dhanabi.probe.sync=" + SYNC, "-Dhanabi.probe.guest=true", "-cp",
            System.getProperty("java.class.path"), MultiplayerSmoke.class.getName());
        List<String> guestArgs = new ArrayList<>(Arrays.asList(args));
        guestArgs.set(guestArgs.indexOf("--username") + 1, GUEST);
        command.addAll(guestArgs);
        Collections.addAll(command, "--server", "127.0.0.1", "--port", Integer.toString(port));
        Process guest = new ProcessBuilder(command)
                            .directory(guestDir.toFile())
                            .redirectErrorStream(true)
                            .redirectOutput(SYNC.resolve("guest.log").toFile())
                            .start();
        try {
            waitFor("survival", guest);
            server.addScheduledTask(() -> player(server).setGameType(WorldSettings.GameType.CREATIVE)).get();
            await("server observed permitted flight",
                () -> server.callFromMainThread(() -> player(server).capabilities.isFlying).get());
            server
                .addScheduledTask(() -> {
                    EntityPlayerMP p = player(server);
                    p.setGameType(WorldSettings.GameType.SURVIVAL);
                    for (int x = -1; x <= 1; x++)
                        for (int z = -1; z <= 1; z++)
                            p.worldObj.setBlockState(PLATFORM.add(x, 0, z), Blocks.stone.getDefaultState());
                    p.inventory.setInventorySlotContents(2, new ItemStack(Items.water_bucket));
                    p.inventory.setInventorySlotContents(3, new ItemStack(Items.ender_pearl, 3));
                    p.inventoryContainer.detectAndSendChanges();
                    p.setPositionAndUpdate(8.5, 21, 8.5);
                })
                .get();
            bridgeCourseHost(server, guest);
            for (int i = 0; i < 2; i++)
                tellyHost(server, guest, i);
            towerHost(server, guest);
            verifyActionsOnHost(server, guest);
            waitFor("bucket-ready", guest);
            server.addScheduledTask(() -> player(server).setPositionAndUpdate(8.5, 32.5, 8.5)).get();
            await("server received water placement",
                ()
                    -> server
                        .callFromMainThread(
                            ()
                                -> player(server).worldObj.getBlockState(PLATFORM.up()).getBlock().getMaterial()
                                == net.minecraft.block.material.Material.water)
                        .get());
            waitFor("pearl-used", guest);
            await("server consumed one ender pearl",
                ()
                    -> server
                        .callFromMainThread(() -> {
                            ItemStack stack = player(server).inventory.getStackInSlot(3);
                            return stack != null && stack.stackSize == 2;
                        })
                        .get());
            signal("verified");
        } finally {
            Files.write(SYNC.resolve("stop"), new byte[0]);
            if (!guest.waitFor(12, TimeUnit.SECONDS))
                guest.destroyForcibly();
        }
    }
    private static final BlockPos GAP = new BlockPos(24, 20, 24);

    private static void bridgeCourseHost(IntegratedServer server, Process guest) throws Exception {
        waitFor("course-ready", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                p.worldObj.setBlockState(GAP.west().north(), Blocks.stone.getDefaultState());
                p.inventory.setInventorySlotContents(5, new ItemStack(Blocks.cobblestone, 32));
                p.inventoryContainer.detectAndSendChanges();
                p.setPositionAndUpdate(24.22, 21, 24.05);
            })
            .get();
        waitFor("diagonal-bridge", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                int helpers = 0;
                for (BlockPos pos : Arrays.asList(GAP.west(), GAP.north())) {
                    if (p.worldObj.getBlockState(pos).getBlock() == Blocks.cobblestone)
                        helpers++;
                }
                if (helpers != 1 || p.worldObj.getBlockState(GAP).getBlock() != Blocks.cobblestone
                    || p.inventory.getStackInSlot(5).stackSize != 30)
                    throw new AssertionError("two-step bridge from diagonal anchor");
                if (p.worldObj.getBlockState(GAP.north()).getBlock() != Blocks.cobblestone)
                    throw new AssertionError("equal-cost paths should start at the nearer east face");
                // These piers offer tempting two-click detours. The bridge deck itself takes just one click.
                for (int i = 1; i <= 6; i++)
                    p.worldObj.setBlockState(GAP.east(i).north().down(), Blocks.stone.getDefaultState());
            })
            .get();
        signal("walk-course");
        waitFor("walk-complete", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                for (int i = 1; i <= 5; i++)
                    if (p.worldObj.getBlockState(GAP.east(i)).getBlock() != Blocks.cobblestone)
                        throw new AssertionError("missing bridge block at " + i);
                int deckBlocks = 0;
                for (int i = 1; i <= 12; i++)
                    if (p.worldObj.getBlockState(GAP.east(i)).getBlock() == Blocks.cobblestone)
                        deckBlocks++;
                if (p.inventory.getStackInSlot(5).stackSize != 30 - deckBlocks)
                    throw new AssertionError("materials spent outside the straight bridge deck");
                if (p.posY < 20.99 || p.inventory.currentItem != 0)
                    throw new AssertionError("walk or slot restoration");
            })
            .get();
    }

    private static void bridgeCourseGuest() throws Exception {
        signal("course-ready");
        await("diagonal platform",
            ()
                -> client(()
                              -> mc.thePlayer.getDistanceSq(24.22, 21, 24.05) < .002
                        && mc.thePlayer.inventory.getStackInSlot(5) != null && mc.theWorld.isAirBlock(GAP)));
        client(() -> {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = -90;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 0;
            Feature scaffold = mc.getHanabi().features().building.scaffold;
            scaffold.mode.set("underfoot");
            for (Setting<?> setting : scaffold.settings()) {
                if (setting.id.equals("bridge_search_depth"))
                    ((Setting.Slider) setting).set(1);
            }
            mc.getHanabi().modules().setEnabled("scaffold", true);
            return null;
        });
        int startTick = client(() -> mc.thePlayer.ticksExisted);
        await("one-click limit excludes diagonal", () -> client(() -> mc.thePlayer.ticksExisted > startTick + 8));
        client(() -> {
            if (!mc.theWorld.isAirBlock(GAP) || mc.thePlayer.inventory.getStackInSlot(5).stackSize != 32)
                throw new AssertionError("extra placement outside search budget");
            for (Setting<?> setting : mc.getHanabi().features().building.scaffold.settings()) {
                if (setting.id.equals("bridge_search_depth"))
                    ((Setting.Slider) setting).set(4);
            }
            return null;
        });
        await("route connected to feet",
            () -> client(() -> mc.theWorld.getBlockState(GAP).getBlock() == Blocks.cobblestone));
        signal("diagonal-bridge");
        await("start walk", () -> Files.exists(SYNC.resolve("walk-course")));
        client(() -> {
            Feature scaffold = mc.getHanabi().features().building.scaffold;
            scaffold.mode.set("extend");
            for (Setting<?> setting : scaffold.settings()) {
                if (setting.id.equals("extend_blocks"))
                    ((Setting.Slider) setting).set(3);
            }
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), true);
            return null;
        });
        try {
            int[] slowTicks = {0};
            double[] slowStart = {0};
            await("continuous sprint across gap", () -> client(() -> {
                assertView(-90, 0);
                double x = mc.thePlayer.posX, delta = x - mc.thePlayer.lastTickPosX;
                if (x >= 27)
                    mc.getHanabi().features().building.scaffold.mode.set("lead");
                if (x > 25.3 && x < 29 && delta < .10) {
                    if (slowTicks[0]++ == 0)
                        slowStart[0] = x;
                } else {
                    slowTicks[0] = 0;
                }
                if (mc.thePlayer.posY < 20.99
                    || (x > 25.3 && x < 29 && (slowTicks[0] >= 12 || !mc.thePlayer.isSprinting())))
                    throw new AssertionError(
                        "bridge stalled at " + x + " speed=" + delta + " slow=" + slowTicks[0]
                            + " from=" + slowStart[0] + " yaw=" + mc.thePlayer.rotationYaw
                            + " pitch=" + mc.thePlayer.rotationPitch + " sprint=" + mc.thePlayer.isSprinting()
                            + " blocks=" + nearbyBridgeBlocks());
                return x >= 29.4 && mc.theWorld.getBlockState(GAP.east(5)).getBlock() == Blocks.cobblestone;
            }));
        } finally {
            client(() -> {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
                mc.getHanabi().modules().setEnabled("scaffold", false);
                return null;
            });
        }
        signal("walk-complete");
    }

    private static String nearbyBridgeBlocks() {
        EntityPlayerSP player = mc.thePlayer;
        BlockPos feet = new BlockPos(player.posX, player.getEntityBoundingBox().minY + .01, player.posZ);
        StringBuilder blocks = new StringBuilder("rotation=")
                                   .append(mc.getHanabi().features().viewRotation.active())
                                   .append("/")
                                   .append(mc.getHanabi().features().viewRotation.handlingAction());
        for (int x = feet.getX() - 1; x <= feet.getX() + 2; x++)
            for (int y = feet.getY() - 1; y <= feet.getY() + 2; y++)
                for (int z = feet.getZ() - 1; z <= feet.getZ() + 1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    net.minecraft.block.Block block = mc.theWorld.getBlockState(pos).getBlock();
                    if (block.getMaterial() != net.minecraft.block.material.Material.air)
                        blocks.append(" ").append(pos).append("=")
                            .append(net.minecraft.block.Block.blockRegistry.getNameForObject(block));
                }
        return blocks.toString();
    }

    private static BlockPos tellyStart(int course) {
        return new BlockPos(38, 20, 24 + 8 * course);
    }

    private static void tellyHost(IntegratedServer server, Process guest, int course) throws Exception {
        waitFor("telly-ready-" + course, guest);
        BlockPos origin = tellyStart(course);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                for (int i = -3; i <= 0; i++)
                    p.worldObj.setBlockState(origin.east(i), Blocks.stone.getDefaultState());
                p.inventory.setInventorySlotContents(5, new ItemStack(Blocks.cobblestone, 48));
                p.inventoryContainer.detectAndSendChanges();
                p.setPositionAndUpdate(origin.getX() - 2.5, origin.getY() + 1, origin.getZ() + .5);
            })
            .get();
        waitFor("telly-done-" + course, guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                int deck = 0;
                while (p.worldObj.getBlockState(origin.east(deck + 1)).getBlock() == Blocks.cobblestone)
                    deck++;
                if (deck < 4 || p.inventory.getStackInSlot(5).stackSize != 48 - deck
                    || p.inventory.currentItem != 0)
                    throw new AssertionError("Telly course " + course + " deck=" + deck
                        + " inventory=" + p.inventory.getStackInSlot(5));
            })
            .get();
    }

    private static void tellyGuest(int course) throws Exception {
        String style = course == 0 ? "forward_jump" : "side_jump";
        BlockPos origin = tellyStart(course);
        signal("telly-ready-" + course);
        await("Telly starting platform",
            ()
                -> client(()
                              -> mc.thePlayer.onGround
                        && mc.thePlayer.getDistanceSq(origin.getX() - 2.5, 21, origin.getZ() + .5) < .01
                        && mc.thePlayer.inventory.getStackInSlot(5).stackSize == 48));
        client(() -> {
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = -90;
            mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 12;
            Feature scaffold = mc.getHanabi().features().building.scaffold;
            scaffold.mode.set("telly");
            for (Setting<?> setting : scaffold.settings())
                if (setting.id.equals("telly_takeoff"))
                    ((Setting.Mode) setting).set(style);
            mc.getHanabi().modules().setEnabled("scaffold", true);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), true);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), true);
            return null;
        });
        class Flight {
            int landings, lastStock = 48, launchTick, firstTurn, firstClick;
            double peakSpeed;
            boolean aloft, placedInAir, tookOffFacing, turnedBack;
            boolean sample() throws Exception {
                net.minecraft.client.entity.EntityPlayerSP p = mc.thePlayer;
                assertView(-90, 12);
                double height = p.posY - 21;
                float expected = course == 0 ? -90 : 0;
                double speed = Math.hypot(p.posX - p.lastTickPosX, p.posZ - p.lastTickPosZ);
                boolean outward =
                    Math.abs(net.minecraft.util.MathHelper.wrapAngleTo180_float(p.rotationYaw - expected)) < 2
                    && Math.abs(p.rotationPitch) < 1;
                int count = p.inventory.getStackInSlot(5).stackSize;
                if (!p.onGround && height > .1) {
                    if (launchTick == 0)
                        launchTick = p.ticksExisted;
                    if (outward)
                        peakSpeed = Math.max(peakSpeed, speed);
                    else if (firstTurn == 0)
                        firstTurn = p.ticksExisted;
                    if (count < lastStock && firstClick == 0)
                        firstClick = p.ticksExisted;
                    if (p.motionY > .15 && (!outward || count < lastStock))
                        throw new AssertionError(
                            style + " turned or built during the outbound steps, speed=" + speed);
                }
                if (height < -.03 || Math.abs(p.posZ - origin.getZ() - .5) > .45)
                    throw new AssertionError(style + " left the runway at " + p.posX + "," + p.posY + "," + p.posZ
                        + " landings=" + landings + " " + tellyState());
                if (height > .3 && p.motionY > .25
                    && Math.abs(net.minecraft.util.MathHelper.wrapAngleTo180_float(p.rotationYaw - expected)) < 2)
                    tookOffFacing = true;
                if (height > .1 && p.getLookVec().xCoord < -.04 && p.rotationPitch > 20)
                    turnedBack = true;
                if (height > .65)
                    aloft = true;
                int stock = p.inventory.getStackInSlot(5).stackSize;
                if (height > .1 && stock < lastStock)
                    placedInAir = true;
                lastStock = stock;
                if (aloft && p.onGround) {
                    if (firstTurn == 0 || firstClick < firstTurn || peakSpeed <= 0)
                        throw new AssertionError(
                            style + " incomplete bridge cycle: turn=" + firstTurn + " click=" + firstClick);
                    launchTick = firstTurn = firstClick = 0;
                    peakSpeed = 0;
                    landings++;
                    aloft = false;
                }
                if (landings < 2 || p.posX < origin.getX() + 4.3 || !p.onGround)
                    return false;
                if (!tookOffFacing || !turnedBack || !placedInAir)
                    throw new AssertionError(style + " observed takeoff=" + tookOffFacing + " turn=" + turnedBack
                        + " aerial placement=" + placedInAir);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
                mc.getHanabi().modules().setEnabled("scaffold", false);
                return true;
            }
        }
        Flight flight = new Flight();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
            while (!client(flight::sample)) {
                if (System.nanoTime() >= deadline)
                    throw new AssertionError(style + " stalled: landings=" + flight.landings + " " + tellyState());
                Thread.sleep(5);
            }
        } finally {
            client(() -> {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), false);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
                mc.getHanabi().modules().setEnabled("scaffold", false);
                return null;
            });
        }
        signal("telly-done-" + course);
    }

    private static final BlockPos TOWER = new BlockPos(45, 20, 42);

    private static void towerHost(IntegratedServer server, Process guest) throws Exception {
        waitFor("tower-ready", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                p.worldObj.setBlockState(TOWER, Blocks.stone.getDefaultState());
                p.inventory.setInventorySlotContents(5, new ItemStack(Blocks.cobblestone, 16));
                p.inventoryContainer.detectAndSendChanges();
                p.setPositionAndUpdate(TOWER.getX() + .5, TOWER.getY() + 1, TOWER.getZ() + .5);
            })
            .get();
        waitFor("tower-done", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                for (int i = 1; i <= 5; i++)
                    if (p.worldObj.getBlockState(TOWER.up(i)).getBlock() != Blocks.cobblestone)
                        throw new AssertionError("gap in tower at " + i);
                if (p.inventory.getStackInSlot(5).stackSize != 11 || p.inventory.currentItem != 0)
                    throw new AssertionError("tower used extra material or changed the selected slot");
            })
            .get();
    }

    private static void towerGuest() throws Exception {
        signal("tower-ready");
        await("tower platform",
            ()
                -> client(()
                              -> mc.thePlayer.onGround
                        && mc.thePlayer.getDistanceSq(TOWER.getX() + .5, 21, TOWER.getZ() + .5) < .01));
        String[] modes = {"telly", "lead", "extend", "underfoot"};
        int floor = TOWER.getY();
        try {
            for (String mode : modes) {
                final boolean hold = mode.equals("telly");
                final int base = floor;
                final int top = base + (hold ? 2 : 1);
                client(() -> {
                    mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 33;
                    mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = -8;
                    Feature scaffold = mc.getHanabi().features().building.scaffold;
                    scaffold.mode.set(mode);
                    for (Setting<?> setting : scaffold.settings())
                        if (setting.id.equals("keep_level"))
                            ((Setting.Option) setting).set(true);
                    mc.getHanabi().modules().setEnabled("scaffold", true);
                    KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), true);
                    return null;
                });
                await(mode + " vertical jump", () -> client(() -> {
                    assertView(33, -8);
                    if (mc.thePlayer.onGround || mc.thePlayer.posY < base + 1.1)
                        return false;
                    if (!hold)
                        KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
                    return true;
                }));
                await(mode + " vertical placement", () -> client(() -> {
                    assertView(33, -8);
                    if (mc.theWorld.getBlockState(new BlockPos(TOWER.getX(), top, TOWER.getZ())).getBlock()
                        != Blocks.cobblestone)
                        return false;
                    if (mc.thePlayer.posY < top + 1 - .001)
                        throw new AssertionError("tower overlaps the player");
                    KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
                    return true;
                }));
                await(mode + " landed on tower",
                    ()
                        -> client(()
                                      -> mc.thePlayer.onGround
                                && mc.thePlayer.getDistanceSq(TOWER.getX() + .5, top + 1, TOWER.getZ() + .5)
                                    < .01));
                floor = top;
                client(() -> {
                    mc.getHanabi().modules().setEnabled("scaffold", false);
                    return null;
                });
                int tick = client(() -> mc.thePlayer.ticksExisted);
                await("release tower controls", () -> client(() -> mc.thePlayer.ticksExisted > tick + 1));
            }
        } finally {
            client(() -> {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false);
                mc.getHanabi().modules().setEnabled("scaffold", false);
                return null;
            });
        }
        signal("tower-done");
    }

    private static void verifyActionsOnHost(IntegratedServer server, Process guest) throws Exception {
        waitFor("arena-ready", guest);
        BlockPos bridge = PLATFORM.east();
        BlockPos wall = bridge.south().up();
        List<EntityCow> cows =
            server
                .callFromMainThread(() -> {
                    EntityPlayerMP p = player(server);
                    p.worldObj.setBlockToAir(bridge);
                    p.worldObj.setBlockState(wall, Blocks.stone.getDefaultState());
                    p.worldObj.setBlockState(wall.up(), Blocks.stone.getDefaultState());
                    p.worldObj.setBlockState(bridge.south(2), Blocks.stone.getDefaultState());
                    p.worldObj.setBlockState(bridge.south(2).east(), Blocks.stone.getDefaultState());
                    List<EntityCow> targets = new ArrayList<>();
                    for (double x : new double[] {9.18, 10.5}) {
                        EntityCow mob = new EntityCow(p.worldObj);
                        mob.setNoAI(true);
                        mob.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.maxHealth)
                            .setBaseValue(200);
                        mob.getEntityAttribute(net.minecraft.entity.SharedMonsterAttributes.knockbackResistance)
                            .setBaseValue(1);
                        mob.setHealth(200);
                        mob.setPosition(x, 21, 10.55);
                        p.worldObj.spawnEntityInWorld(mob);
                        targets.add(mob);
                    }
                    p.inventory.setInventorySlotContents(0, new ItemStack(Items.wooden_sword));
                    p.inventory.setInventorySlotContents(4, new ItemStack(Blocks.dirt, 2));
                    p.inventory.setInventorySlotContents(5, new ItemStack(Blocks.cobblestone, 8));
                    p.inventoryContainer.detectAndSendChanges();
                    p.setPositionAndUpdate(9.18, 21, 8.5);
                    return targets;
                })
                .get();
        waitFor("bridge-placed", guest);
        server
            .addScheduledTask(() -> {
                EntityPlayerMP p = player(server);
                if (p.worldObj.getBlockState(bridge).getBlock() != Blocks.cobblestone
                    || p.inventory.getStackInSlot(5).stackSize != 7
                    || p.inventory.getStackInSlot(4).stackSize != 2)
                    throw new AssertionError("authoritative bridge and largest stack");
                if (cows.stream().anyMatch(c -> c.getHealth() != c.getMaxHealth()))
                    throw new AssertionError("target behind wall was hit");
            })
            .get();
        signal("wall-checked");
        await("attack through wall enabled", () -> server.callFromMainThread(
            () -> cows.stream().anyMatch(c -> c.getHealth() < c.getMaxHealth())).get());
        server.addScheduledTask(() -> {
            player(server).worldObj.setBlockToAir(wall);
            player(server).worldObj.setBlockToAir(wall.up());
        }).get();
        await("server received attacks against both targets",
            ()
                -> server.callFromMainThread(() -> cows.stream().allMatch(c -> c.getHealth() < c.getMaxHealth()))
                    .get());
        await("server observed sword blocking",
            () -> server.callFromMainThread(() -> player(server).isBlocking()).get());
        signal("attack-landed");
        waitFor("view-restored", guest);
        await("server released sword", () -> server.callFromMainThread(() -> !player(server).isBlocking()).get());
        server
            .addScheduledTask(() -> {
                cows.forEach(EntityCow::setDead);
                player(server).setPositionAndUpdate(8.5, 21, 8.5);
            })
            .get();
    }

    private static void verifyActionsOnGuest() throws Exception {
        BlockPos bridge = PLATFORM.east();
        signal("arena-ready");
        await("arena setup",
            ()
                -> client(()
                              -> mc.thePlayer.getDistanceSq(9.18, 21, 8.5) < .01
                        && mc.thePlayer.inventory.getStackInSlot(5) != null && mc.theWorld.isAirBlock(bridge)));
        client(() -> {
            mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw = 104;
            mc.thePlayer.prevRotationPitch = mc.thePlayer.rotationPitch = -16;
            Features f = mc.getHanabi().features();
            f.building.scaffold.mode.set("underfoot");
            mc.getHanabi().knives().assign(cn.hanabi.knife.WeaponTarget.SWORDS, "future_butterfly");
            for (Setting<?> setting : f.actions.aura.settings()) {
                if (setting.id.equals("through_walls"))
                    ((Setting.Option) setting).set(false);
                if (setting.id.equals("auto_block"))
                    ((Setting.Option) setting).set(true);
                if (setting.id.equals("target_policy"))
                    ((Setting.Mode) setting).set("cycle_targets");
                if (setting.id.equals("switch_ticks"))
                    ((Setting.Slider) setting).set(6);
                if (setting.id.equals("attack_timing"))
                    ((Setting.Mode) setting).set("per_second");
                if (setting.id.equals("attacks_per_second"))
                    ((Setting.Slider) setting).set(16);
            }
            mc.getHanabi().modules().setEnabled("scaffold", true);
            mc.getHanabi().modules().setEnabled("killaura", true);
            return null;
        });
        await("silent placement", () -> client(() -> {
            assertView(104, -16);
            return mc.theWorld.getBlockState(bridge).getBlock() == Blocks.cobblestone
                && mc.thePlayer.inventory.currentItem == 0;
        }));
        int before = client(() -> mc.thePlayer.ticksExisted);
        await("occluded target", () -> client(() -> mc.thePlayer.ticksExisted > before + 12));
        signal("bridge-placed");
        await("wall check finished", () -> Files.exists(SYNC.resolve("wall-checked")));
        client(() -> {
            for (Setting<?> setting : mc.getHanabi().features().actions.aura.settings())
                if (setting.id.equals("through_walls")) ((Setting.Option)setting).set(true);
            return null;
        });
        await("independent combat view", () -> client(() -> mc.getHanabi().features().viewRotation.active()));
        client(() -> {
            assertView(104, -16);
            mc.gameSettings.thirdPersonView = 1;
            mc.getHanabi().features().display.turn(mc.thePlayer, 40, -20);
            assertView(110, -13);
            net.minecraft.util.MovementInput input = new net.minecraft.util.MovementInput();
            input.moveForward = 1;
            mc.getHanabi().features().actions.move(mc, input);
            double body = Math.toRadians(mc.thePlayer.rotationYaw);
            double worldX = -Math.sin(body) * input.moveForward + Math.cos(body) * input.moveStrafe;
            double worldZ = Math.cos(body) * input.moveForward + Math.sin(body) * input.moveStrafe;
            if (Math.abs(worldX + Math.sin(Math.toRadians(110))) > 1e-4
                || Math.abs(worldZ - Math.cos(Math.toRadians(110))) > 1e-4)
                throw new AssertionError("camera-relative movement");
            mc.entityRenderer.getMouseOver(1);
            if (mc.objectMouseOver != null
                && mc.objectMouseOver.entityHit instanceof net.minecraft.entity.passive.EntityCow)
                throw new AssertionError("crosshair followed the combat target");
            return null;
        });
        await("attack acknowledgement", () -> Files.exists(SYNC.resolve("attack-landed")));
        verifyCombo();
        client(() -> {
            assertView(110, -13);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
            mc.getHanabi().modules().setEnabled("killaura", false);
            mc.getHanabi().modules().setEnabled("scaffold", false);
            return null;
        });
        int takeover = client(() -> mc.thePlayer.ticksExisted);
        await("manual takeover", () -> client(() -> mc.thePlayer.ticksExisted > takeover + 3));
        client(() -> {
            if (!mc.thePlayer.isBlocking() || mc.getHanabi().features().actions.holdingBlock(mc))
                throw new AssertionError("manual right click lost ownership");
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
            return null;
        });
        await("manual key released", () -> client(() -> !mc.thePlayer.isBlocking()));
        await("view returned to mouse direction", () -> client(() -> {
            assertView(110, -13);
            return !mc.getHanabi().features().viewRotation.active()
                && Math.abs(mc.thePlayer.rotationYaw - 110) < .01
                && Math.abs(mc.thePlayer.rotationPitch + 13) < .01;
        }));
        client(() -> {
            mc.gameSettings.thirdPersonView = 0;
            return null;
        });
        signal("view-restored");
    }

    private static void verifyCombo() throws Exception {
        cn.hanabi.knife.KnifeSkins skins = mc.getHanabi().knives();
        java.lang.reflect.Field started = skins.getClass().getDeclaredField("started");
        java.lang.reflect.Field automatic = skins.getClass().getDeclaredField("autoClip");
        started.setAccessible(true);
        automatic.setAccessible(true);
        await("animated sword guard restored",
            () -> client(() -> automatic.getBoolean(skins) && mc.thePlayer.isBlocking()));
        int first = client(() -> started.getInt(skins));
        await("continuous high CPS skin combo", () -> client(() -> {
            int now = started.getInt(skins);
            if (!automatic.getBoolean(skins))
                throw new AssertionError("auto block interrupted the clip");
            if (now == first)
                return false;
            if (now - first != 50)
                throw new AssertionError("2.5 second clip played for " + (now - first) + " ticks");
            return true;
        }));
    }

    private static void assertView(float yaw, float pitch) {
        if (Math.abs(DisplayFeatures.cameraYaw(mc.thePlayer, mc.thePlayer.rotationYaw) - yaw) > .01
            || Math.abs(DisplayFeatures.cameraPitch(mc.thePlayer, mc.thePlayer.rotationPitch) - pitch) > .01)
            throw new AssertionError("mouse view moved during action");
    }

    private static EntityPlayerMP player(IntegratedServer server) {
        return server.getConfigurationManager().getPlayerByUsername(GUEST);
    }

    private static void guest() throws Exception {
        await("guest connected",
            ()
                -> client(
                    () -> mc.thePlayer != null && mc.currentScreen == null && mc.thePlayer.ticksExisted > 12));
        client(() -> {
            if (mc.getIntegratedServer() != null || LocalRules.forPlayer(mc.thePlayer) != null
                || mc.thePlayer.capabilities.allowFlying)
                throw new AssertionError("expected ordinary remote survival");
            Features f = mc.getHanabi().features();
            f.rules.flight.mode.set("auto_takeoff");
            f.rules.noFall.mode.set("water_bucket");
            for (String id : Arrays.asList("fly", "nofall", "blink"))
                mc.getHanabi().modules().setEnabled(id, true);
            return null;
        });
        int start = client(() -> mc.thePlayer.ticksExisted);
        await("survival tick", () -> client(() -> mc.thePlayer.ticksExisted > start + 5));
        if (client(() -> mc.thePlayer.capabilities.isFlying || mc.thePlayer.capabilities.allowFlying))
            throw new AssertionError("survival granted flight");
        signal("survival");
        await("revoke and supplies",
            ()
                -> client(()
                              -> !mc.thePlayer.capabilities.allowFlying && !mc.thePlayer.capabilities.isFlying
                        && mc.thePlayer.inventory.getStackInSlot(2) != null
                        && mc.thePlayer.getDistanceSq(8.5, 21, 8.5) < 1 && mc.thePlayer.onGround));
        bridgeCourseGuest();
        for (int i = 0; i < 2; i++)
            tellyGuest(i);
        towerGuest();
        verifyActionsOnGuest();
        signal("bucket-ready");
        await("landed in water with original slot",
            ()
                -> client(()
                              -> mc.thePlayer.isInWater()
                        && mc.thePlayer.getHealth() == mc.thePlayer.getMaxHealth()
                        && mc.thePlayer.inventory.currentItem == 0
                        && mc.thePlayer.inventory.getStackInSlot(2) != null
                        && mc.thePlayer.inventory.getStackInSlot(2).getItem() == Items.bucket));
        client(() -> {
            mc.gameSettings.hanabiBlink.setKeyCode(48);
            KeyBinding.resetKeyBindingArrayAndHash();
            KeyBinding.onTick(48);
            return null;
        });
        await("pearl and restored hotbar",
            ()
                -> client(()
                              -> mc.thePlayer.inventory.currentItem == 0
                        && mc.thePlayer.inventory.getStackInSlot(3).stackSize == 2));
        signal("pearl-used");
        await("host verified", () -> Files.exists(SYNC.resolve("stop")));
    }

    public static void main(String[] args) {
        Thread probe = new Thread(() -> {
            try {
                await("client startup", () -> (mc = Minecraft.getMinecraft()) != null);
                boolean visiting = Boolean.getBoolean("hanabi.probe.guest");
                await("window",
                    ()
                        -> mc.getHanabi() != null
                            && (visiting || mc.currentScreen instanceof GuiMainMenu));
                client(() -> {
                    glfwHideWindow(glfwGetCurrentContext());
                    return null;
                });
                if (visiting)
                    guest();
                else
                    host(args);
            } catch (Throwable failure) {
                failure.printStackTrace();
            } finally {
                if (mc != null)
                    mc.shutdown();
            }
        }, "Hanabi multiplayer check");
        probe.setDaemon(true);
        probe.start();
        Main.main(args);
    }

    private static String tellyState() throws Exception {
        return client(() -> {
            EntityPlayerSP player = mc.thePlayer;
            java.lang.reflect.Field bridge = BuildingActions.class.getDeclaredField("bridge");
            bridge.setAccessible(true);
            Scaffold scaffold = (Scaffold) bridge.get(mc.getHanabi().features().building);
            java.lang.reflect.Field phase = Scaffold.class.getDeclaredField("jumpPhase");
            phase.setAccessible(true);
            ActionRotation rotation = mc.getHanabi().features().viewRotation;
            return "pos=" + player.posX + "," + player.posY + "," + player.posZ
                + " motion=" + player.motionX + "," + player.motionY + "," + player.motionZ
                + " yaw=" + player.rotationYaw + " pitch=" + player.rotationPitch
                + " ground=" + player.onGround + " sprint=" + player.isSprinting()
                + " phase=" + phase.get(scaffold) + " active=" + rotation.active()
                + " ready=" + rotation.readyForAction(player) + " jump=" + rotation.readyForJump(player)
                + " stock=" + player.inventory.getStackInSlot(5).stackSize;
        });
    }
}
