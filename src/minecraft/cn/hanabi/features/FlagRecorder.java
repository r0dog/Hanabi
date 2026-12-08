package cn.hanabi.features;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.block.properties.IProperty;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C00PacketKeepAlive;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.network.play.client.C0CPacketInput;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.client.C0FPacketConfirmTransaction;
import net.minecraft.network.play.client.C10PacketCreativeInventoryAction;
import net.minecraft.network.play.client.C13PacketPlayerAbilities;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S00PacketKeepAlive;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S22PacketMultiBlockChange;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.network.play.server.S2DPacketOpenWindow;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.network.play.server.S2FPacketSetSlot;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.network.play.server.S03PacketTimeUpdate;
import net.minecraft.network.play.server.S32PacketConfirmTransaction;
import net.minecraft.potion.PotionEffect;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovementInput;
import net.minecraft.world.EnumDifficulty;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A rolling five-second packet/state buffer. Nothing is written while the buffer is healthy; a flag or a rejected
 * scaffold placement freezes the buffer and writes one self-contained JSON snapshot.
 */
final class FlagRecorder {
    private static final Logger LOG = LogManager.getLogger("Hanabi");
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter FILE_TIME =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);
    private static final long WINDOW_MS = 5_000L;
    private static final int MAX_TICKS = 100;
    private static final int MAX_PACKETS = 2_000;
    private static final int MAX_PLACEMENTS = 64;
    private static final int PACKET_TAIL_BEFORE_MS = 750;
    private static final long PLACEMENT_TIMEOUT_MS = 20_000L;
    private static final long LOCAL_BREAK_WINDOW_MS = 1_500L;
    private static final long LAGBACK_DEDUPE_MS = 1_000L;
    private static final double LAGBACK_DEDUPE_DISTANCE_SQ = 4.0;
    private static final int BLOCK_RADIUS = 2;
    private static final double NEARBY_ENTITY_RADIUS = 6.0;
    private static final int KEEP_RECORDS = 20;

    private final Path folder;
    private final ExecutorService writer;
    private final Deque<Tick> ticks = new ArrayDeque<>();
    private final Deque<PacketEntry> packets = new ArrayDeque<>();
    private final Deque<Placement> placements = new ArrayDeque<>();
    private final Deque<BlockPosition> localBreaks = new ArrayDeque<>();
    private int sequence;
    private int recordSequence;
    private long lastLagbackAt;
    private double lastLagbackX, lastLagbackY, lastLagbackZ;
    private long lastKeepAliveOut, lastKeepAliveIn;
    FlagRecorder(Path gameDir) {
        folder = gameDir.resolve("Hanabi").resolve("flag-records").toAbsolutePath().normalize();
        ThreadFactory daemon = runnable -> {
            Thread thread = new Thread(runnable, "Hanabi Flag Records");
            thread.setDaemon(true);
            return thread;
        };
        writer = Executors.newSingleThreadExecutor(daemon);
    }

    /** Called once per client tick; keeps a bounded timeline and expires the rolling packet window. */
    void tick(Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        if (player == null || mc.theWorld == null)
            return;
        long now = System.currentTimeMillis();
        synchronized (this) {
            prune(now);
            ticks.addLast(new Tick(now, player, ++sequence));
            while (ticks.size() > MAX_TICKS)
                ticks.removeFirst();
        }
    }

    void beginSession() {
        synchronized (this) {
            ticks.clear();
            packets.clear();
            placements.clear();
            localBreaks.clear();
            sequence = 0;
            recordSequence = 0;
            lastLagbackAt = 0L;
            lastKeepAliveOut = lastKeepAliveIn = 0L;
        }
    }

    void shutdown() {
        writer.shutdown();
    }

    void packetOut(Packet<?> packet) {
        if (packet == null)
            return;
        synchronized (this) {
            if (packet instanceof C07PacketPlayerDigging)
                playerDigging((C07PacketPlayerDigging) packet);
            if (packet instanceof C00PacketKeepAlive)
                lastKeepAliveOut = System.currentTimeMillis();
            packets.addLast(PacketEntry.out(packet, sequence));
            trimPackets();
        }
    }

    void packetIn(Packet<?> packet) {
        if (packet == null)
            return;
        synchronized (this) {
            if (packet instanceof S00PacketKeepAlive)
                lastKeepAliveIn = System.currentTimeMillis();
            packets.addLast(PacketEntry.in(packet, sequence));
            trimPackets();
        }
    }

    /** Registers a block that the scaffold believes it successfully placed. */
    void placement(Minecraft mc, BlockPos placed, BlockPos support, EnumFacing face,
                   ItemStack material) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || placed == null)
            return;
        IBlockState placedState = mc.theWorld == null ? null : mc.theWorld.getBlockState(placed);
        synchronized (this) {
            Iterator<Placement> existing = placements.iterator();
            while (existing.hasNext())
                if (existing.next().pos.equals(placed))
                    existing.remove();
            Placement entry = new Placement(placed, support, face, placedState, material,
                p.ticksExisted, worldTime(), p.posX, p.posY, p.posZ, p.rotationYaw, p.rotationPitch);
            placements.addLast(entry);
            while (placements.size() > MAX_PLACEMENTS)
                placements.removeFirst();
        }
    }

    /**
     * Called when the server sends the block state for a scaffold position. A block is considered rejected or
     * withdrawn when the new state is no longer the expected block (air, liquid, or another block). The first
     * non-matching update for an unconfirmed attempt means the server rejected it, so no record is written. A
     * same-block update confirms the placement and deliberately keeps it alive for a later withdrawal.
     */
    void blockChange(Minecraft mc, boolean fromServer, BlockPos pos, IBlockState state) {
        if (mc == null || mc.theWorld == null || pos == null || state == null)
            return;
        PlacementEvent event = placementChange(pos, state, fromServer, System.currentTimeMillis());
        if (event != null)
            capture(mc, "scaffold_revert", "scaffold", event.placement, null, state, null);
    }

    private boolean locallyBroken(BlockPos pos, long now) {
        while (!localBreaks.isEmpty() && localBreaks.peekFirst().at < now - LOCAL_BREAK_WINDOW_MS)
            localBreaks.removeFirst();
        Iterator<BlockPosition> it = localBreaks.iterator();
        while (it.hasNext()) {
            BlockPosition entry = it.next();
            if (entry.pos.equals(pos)) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    /**
     * Pure confirmation/rejection state update shared by the live recorder and its regression test.
     *
     * @return the rejected placement when a confirmed one was withdrawn, otherwise {@code null}
     */
    PlacementEvent placementChange(BlockPos pos, IBlockState state, boolean fromServer, long now) {
        if (pos == null || state == null)
            return null;
        Placement found;
        synchronized (this) {
            pruneSlowState(now);
            Placement candidate = null;
            Iterator<Placement> it = placements.descendingIterator();
            while (it.hasNext()) {
                Placement item = it.next();
                if (!item.pos.equals(pos))
                    continue;
                if (item.matches(state)) {
                    if (fromServer)
                        item.confirmed = true;
                    return null;
                }
                candidate = item;
                break;
            }
            if (candidate == null)
                return null;
            placements.remove(candidate);
            if (!candidate.confirmed || !fromServer) {
                return null;
            }
            if (locallyBroken(pos, now)) {
                return null;
            }
            found = candidate;
        }
        return new PlacementEvent(found, state, now);
    }

    static final class PlacementEvent {
        final Placement placement;
        final IBlockState actual;
        final long at;

        PlacementEvent(Placement placement, IBlockState actual, long at) {
            this.placement = placement;
            this.actual = actual;
            this.at = at;
        }
    }

    void lagback(Minecraft mc, S08PacketPlayerPosLook packet) {
        if (mc == null || packet == null)
            return;
        double x = packet.getX(), y = packet.getY(), z = packet.getZ();
        EntityPlayerSP p = mc.thePlayer;
        if (p != null) {
            if (packet.func_179834_f().contains(S08PacketPlayerPosLook.EnumFlags.X))
                x += p.posX;
            if (packet.func_179834_f().contains(S08PacketPlayerPosLook.EnumFlags.Y))
                y += p.posY;
            if (packet.func_179834_f().contains(S08PacketPlayerPosLook.EnumFlags.Z))
                z += p.posZ;
        }
        synchronized (this) {
            long now = System.currentTimeMillis();
            double dx = x - lastLagbackX, dy = y - lastLagbackY, dz = z - lastLagbackZ;
            if (lastLagbackAt != 0L && now - lastLagbackAt <= LAGBACK_DEDUPE_MS
                && dx * dx + dy * dy + dz * dz <= LAGBACK_DEDUPE_DISTANCE_SQ) {
                LOG.debug("Skipping duplicate S08 flag record");
                return;
            }
            lastLagbackAt = now;
            lastLagbackX = x;
            lastLagbackY = y;
            lastLagbackZ = z;
        }
        capture(mc, "speed_flag", "speed", null, packet, null,
            new net.minecraft.util.Vec3(x, y, z));
    }

    private void capture(Minecraft mc, String reason, String module, Placement placement,
                         S08PacketPlayerPosLook correction, IBlockState rejectedState,
                         net.minecraft.util.Vec3 absoluteCorrection) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null)
            return;
        long now = System.currentTimeMillis();
        Deque<Tick> tickSnapshot;
        Deque<PacketEntry> packetSnapshot;
        Deque<Placement> placementSnapshot;
        int recordId;
        synchronized (this) {
            prune(now);
            tickSnapshot = new ArrayDeque<>(ticks);
            packetSnapshot = new ArrayDeque<>(packets);
            placementSnapshot = new ArrayDeque<>(placements);
            recordId = ++recordSequence;
        }
        JsonObject root = new JsonObject();
        root.addProperty("format", 3);
        root.addProperty("reason", reason);
        root.addProperty("module", module);
        root.addProperty("recordedAt", Instant.ofEpochMilli(now).toString());
        root.addProperty("windowMs", WINDOW_MS);
        root.add("activeModules", activeModules(mc));
        root.add("client", client(mc));
        root.add("moduleSettings", moduleSettings(mc));
        root.add("player", player(mc, p));
        root.add("sidebar", sidebar(mc));
        if (correction != null)
            root.add("correction", correction(correction, absoluteCorrection, p));
        if (placement != null) {
            JsonObject target = placement(placement);
            if (rejectedState != null)
                target.add("actual", state(rejectedState));
            root.add("target", target);
        }
        if (placement != null && placement.confirmed)
            root.addProperty("serverConfirmedPlacement", true);
        root.add("blockScan", blockScan(mc, placement != null ? placement.pos : playerSupport(p),
            placement == null ? null : placement.support));
        BlockPos support = playerSupport(p);
        root.add("entities", nearbyEntities(mc, p, absoluteCorrection != null ? absoluteCorrection
            : new net.minecraft.util.Vec3(support.getX() + .5, support.getY() + .5, support.getZ() + .5)));
        root.add("speed", speed(p));

        JsonArray timeline = new JsonArray();
        for (Tick tick : tickSnapshot)
            timeline.add(tick(tick));
        root.add("timeline", timeline);

        JsonArray packetList = new JsonArray();
        for (PacketEntry entry : packetSnapshot)
            packetList.add(packet(entry));
        root.add("packets", packetList);

        JsonArray placementList = new JsonArray();
        for (Placement item : placementSnapshot)
            placementList.add(placement(item));
        root.add("placements", placementList);

        String filename = reason + "-" + FILE_TIME.format(Instant.ofEpochMilli(now)) + "-" + recordId + ".json";
        writer.execute(() -> write(filename, root));
        LOG.info("Flag record: " + filename);
    }

    private JsonArray activeModules(Minecraft mc) {
        JsonArray out = new JsonArray();
        if (mc.getHanabi() != null)
            for (cn.hanabi.module.ClientModule module : mc.getHanabi().modules().all())
                if (module.isEnabled()) out.add(new JsonPrimitive(module.id));
        return out;
    }

    private JsonObject client(Minecraft mc) {
        JsonObject out = new JsonObject();
        out.addProperty("username", mc.getSession() == null ? "" : mc.getSession().getUsername());
        ServerData server = mc.getCurrentServerData();
        out.addProperty("server", server == null ? "local" : server.serverIP);
        out.addProperty("serverName", server == null ? "" : server.serverName);
        out.addProperty("mcVersion", "1.8.9");
        out.addProperty("timerSpeed", mc.getTimer() == null ? 1.0f : mc.getTimer().timerSpeed);
        out.addProperty("integratedServer", mc.isIntegratedServerRunning());
        out.addProperty("queryPing", server == null ? 0L : server.pingToServer);
        long keepAliveRoundTrip;
        synchronized (this) {
            keepAliveRoundTrip = lastKeepAliveIn < lastKeepAliveOut ? -1L : lastKeepAliveIn - lastKeepAliveOut;
        }
        out.addProperty("keepAliveRoundTripMs", keepAliveRoundTrip);
        out.addProperty("totalWorldTime", mc.theWorld == null ? 0L : mc.theWorld.getTotalWorldTime());
        out.addProperty("worldTime", mc.theWorld == null ? 0L : mc.theWorld.getWorldTime());
        out.addProperty("nearWorldSpawn", mc.theWorld != null && mc.thePlayer != null
            && mc.theWorld.getSpawnPoint().distanceSq(
                new BlockPos(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ)) <= 256);
        out.addProperty("worldBorder", mc.theWorld == null ? 0d : round(mc.theWorld.getWorldBorder().getTargetSize()));
        out.addProperty("hardcore", mc.theWorld != null && mc.theWorld.getWorldInfo().isHardcoreModeEnabled());
        out.addProperty("dimension", mc.thePlayer == null ? 0 : mc.thePlayer.dimension);
        out.addProperty("dimensionName", mc.theWorld == null ? "" : mc.theWorld.provider.getDimensionName());
        out.addProperty("worldName", mc.theWorld == null ? "" : mc.theWorld.getWorldInfo().getWorldName());
        out.addProperty("raining", mc.theWorld != null && mc.theWorld.isRaining());
        out.addProperty("rainStrength", mc.theWorld == null ? 0f : round(mc.theWorld.getRainStrength(1f)));
        out.addProperty("thundering", mc.theWorld != null && mc.theWorld.isThundering());
        out.addProperty("thunderStrength", mc.theWorld == null ? 0f : round(mc.theWorld.getThunderStrength(1f)));
        EnumDifficulty difficulty = mc.theWorld == null ? null : mc.theWorld.getDifficulty();
        out.addProperty("difficulty", difficulty == null ? "" : difficulty.name());
        out.addProperty("difficultyId", difficulty == null ? 0 : difficulty.getDifficultyId());
        out.addProperty("renderDistanceChunks", mc.gameSettings.renderDistanceChunks);
        out.addProperty("fov", mc.gameSettings.fovSetting);
        out.addProperty("fps", Minecraft.getDebugFPS());
        out.addProperty("latency", ping(mc, mc.thePlayer));
        out.addProperty("displayWidth", mc.displayWidth);
        out.addProperty("displayHeight", mc.displayHeight);
        out.addProperty("currentScreen", mc.currentScreen == null ? "" : mc.currentScreen.getClass().getSimpleName());
        out.addProperty("gameType", mc.playerController == null ? ""
            : mc.playerController.getCurrentGameType().name());
        return out;
    }

    private JsonObject player(Minecraft mc, EntityPlayerSP p) {
        JsonObject out = new JsonObject();
        out.addProperty("tick", p.ticksExisted);
        out.addProperty("worldTime", mc.theWorld.getTotalWorldTime());
        out.addProperty("entityId", p.getEntityId());
        out.addProperty("uuid", p.getUniqueID().toString());
        out.addProperty("name", p.getName());
        out.addProperty("latency", ping(mc, p));
        out.addProperty("team", p.getTeam() == null ? "" : p.getTeam().getRegisteredName());
        out.add("position", vector(p.posX, p.posY, p.posZ));
        out.add("lastTick", vector(p.lastTickPosX, p.lastTickPosY, p.lastTickPosZ));
        out.add("motion", vector(p.motionX, p.motionY, p.motionZ));
        out.add("bounds", bounds(p.getEntityBoundingBox()));
        out.addProperty("yaw", p.rotationYaw);
        out.addProperty("pitch", p.rotationPitch);
        out.addProperty("onGround", p.onGround);
        out.addProperty("sprinting", p.isSprinting());
        out.addProperty("sneaking", p.isSneaking());
        out.addProperty("usingItem", p.isUsingItem());
        out.addProperty("inWater", p.isInWater());
        out.addProperty("inLava", p.isInLava());
        out.addProperty("onLadder", p.isOnLadder());
        out.addProperty("fallDistance", p.fallDistance);
        out.addProperty("hurtTime", p.hurtTime);
        out.addProperty("deathTime", p.deathTime);
        out.addProperty("maxHurtTime", p.maxHurtTime);
        out.addProperty("health", p.getHealth());
        out.addProperty("maxHealth", p.getMaxHealth());
        out.addProperty("armor", p.getTotalArmorValue());
        out.addProperty("absorption", p.getAbsorptionAmount());
        out.addProperty("food", p.getFoodStats().getFoodLevel());
        out.addProperty("saturation", p.getFoodStats().getSaturationLevel());
        out.addProperty("heldSlot", p.inventory.currentItem);
        out.addProperty("moveSpeed", p.getAIMoveSpeed());
        out.addProperty("experience", p.experienceTotal);
        out.addProperty("experienceLevel", p.experienceLevel);
        out.addProperty("distanceWalked", round(p.distanceWalkedModified));
        out.addProperty("collidedHorizontally", p.isCollidedHorizontally);
        out.addProperty("collidedVertically", p.isCollidedVertically);
        out.addProperty("flying", p.capabilities.isFlying);
        out.addProperty("allowFlying", p.capabilities.allowFlying);
        out.addProperty("creative", p.capabilities.isCreativeMode);
        out.addProperty("invulnerable", p.capabilities.disableDamage);
        out.addProperty("walkSpeed", p.capabilities.getWalkSpeed());
        out.addProperty("flySpeed", p.capabilities.getFlySpeed());
        out.add("hotbar", inventory(p.inventory, 0, 9));
        out.add("armorInventory", inventory(p.inventory, 100, 104));
        ItemStack held = p.getHeldItem();
        if (held != null)
            out.add("held", item(held));
        if (p.movementInput != null) {
            MovementInput input = p.movementInput;
            JsonObject motion = new JsonObject();
            motion.addProperty("forward", input.moveForward);
            motion.addProperty("strafe", input.moveStrafe);
            motion.addProperty("jump", input.jump);
            motion.addProperty("sneak", input.sneak);
            out.add("input", motion);
        }
        JsonArray effects = new JsonArray();
        Collection<PotionEffect> active = p.getActivePotionEffects();
        if (active != null) {
            for (PotionEffect effect : active) {
                JsonObject entry = new JsonObject();
                entry.addProperty("id", effect.getPotionID());
                entry.addProperty("name", effect.getEffectName());
                entry.addProperty("amplifier", effect.getAmplifier());
                entry.addProperty("duration", effect.getDuration());
                effects.add(entry);
            }
        }
        out.add("effects", effects);
        return out;
    }

    private static JsonObject sidebar(Minecraft mc) {
        JsonObject out = new JsonObject();
        if (mc == null || mc.theWorld == null)
            return out;
        Scoreboard scoreboard = mc.theWorld.getScoreboard();
        ScoreObjective objective = scoreboard == null ? null : scoreboard.getObjectiveInDisplaySlot(1);
        if (objective == null)
            return out;
        out.addProperty("name", objective.getName());
        out.addProperty("displayName", objective.getDisplayName());
        JsonArray lines = new JsonArray();
        for (Score score : scoreboard.getSortedScores(objective)) {
            if (lines.size() >= 32)
                break;
            JsonObject entry = new JsonObject();
            entry.addProperty("text", ScorePlayerTeam.formatPlayerName(
                scoreboard.getPlayersTeam(score.getPlayerName()), score.getPlayerName()));
            entry.addProperty("score", score.getScorePoints());
            lines.add(entry);
        }
        out.add("lines", lines);
        return out;
    }

    private JsonObject tick(Tick t) {
        JsonObject out = new JsonObject();
        out.addProperty("at", t.at);
        out.addProperty("sequence", t.sequence);
        out.addProperty("worldTime", t.worldTime);
        out.add("position", vector(t.x, t.y, t.z));
        out.add("motion", vector(t.mx, t.my, t.mz));
        out.addProperty("yaw", t.yaw);
        out.addProperty("pitch", t.pitch);
        out.addProperty("onGround", t.onGround);
        out.addProperty("sprinting", t.sprinting);
        out.addProperty("sneaking", t.sneaking);
        out.addProperty("fallDistance", t.fallDistance);
        out.add("input", vector(t.forward, t.strafe, t.jump ? 1 : 0));
        out.addProperty("heldSlot", t.slot);
        out.addProperty("horizontalSpeed", round(Math.hypot(t.mx, t.mz)));
        out.addProperty("yawDelta", round(yawDelta(t.yaw, t.lastYaw)));
        return out;
    }

    private JsonObject correction(S08PacketPlayerPosLook p, net.minecraft.util.Vec3 absolute, EntityPlayerSP player) {
        JsonObject out = new JsonObject();
        out.add("rawPosition", vector(p.getX(), p.getY(), p.getZ()));
        out.add("position", absolute == null ? vector(p.getX(), p.getY(), p.getZ())
            : vector(absolute.xCoord, absolute.yCoord, absolute.zCoord));
        if (absolute != null) {
            out.add("delta", vector(absolute.xCoord - player.posX, absolute.yCoord - player.posY,
                absolute.zCoord - player.posZ));
            out.addProperty("distance", round(Math.sqrt(player.getDistanceSq(absolute.xCoord, absolute.yCoord,
                absolute.zCoord))));
        }
        out.addProperty("yaw", p.getYaw());
        out.addProperty("pitch", p.getPitch());
        JsonArray flags = new JsonArray();
        for (S08PacketPlayerPosLook.EnumFlags flag : p.func_179834_f())
            flags.add(new JsonPrimitive(flag.name()));
        out.add("flags", flags);
        return out;
    }

    private JsonObject placement(Placement p) {
        JsonObject out = new JsonObject();
        out.add("position", block(p.pos));
        out.add("support", block(p.support));
        out.add("placedState", p.placedState == null ? new JsonObject() : state(p.placedState));
        out.add("expectedBlock", p.expectedBlock == null ? new JsonObject() : state(p.expectedBlock));
        out.add("face", p.face == null ? new JsonObject() : face(p.face));
        out.addProperty("tick", p.tick);
        out.addProperty("worldTime", p.worldTime);
        out.addProperty("ageMs", System.currentTimeMillis() - p.at);
        out.add("from", vector(p.x, p.y, p.z));
        out.addProperty("yaw", p.yaw);
        out.addProperty("pitch", p.pitch);
        out.addProperty("material", p.material);
        out.addProperty("itemId", p.itemId);
        out.addProperty("itemMeta", p.itemMeta);
        out.addProperty("confirmedByServer", p.confirmed);
        out.addProperty("distanceFromPlayer", round(Math.sqrt(p.pos.distanceSqToCenter(p.x, p.y, p.z))));
        return out;
    }

    private JsonObject packet(PacketEntry entry) {
        JsonObject out = new JsonObject();
        out.addProperty("at", entry.at);
        out.addProperty("tick", entry.tick);
        out.addProperty("direction", entry.incoming ? "in" : "out");
        out.addProperty("name", entry.name);
        out.add("data", entry.data);
        return out;
    }

    private JsonArray blockScan(Minecraft mc, BlockPos center, BlockPos support) {
        JsonArray out = new JsonArray();
        if (center == null)
            return out;
        int minX = center.getX() - BLOCK_RADIUS, maxX = center.getX() + BLOCK_RADIUS;
        int minY = center.getY() - BLOCK_RADIUS, maxY = center.getY() + BLOCK_RADIUS;
        int minZ = center.getZ() - BLOCK_RADIUS, maxZ = center.getZ() + BLOCK_RADIUS;
        if (support != null) {
            minX = Math.min(minX, support.getX());
            minY = Math.min(minY, support.getY());
            minZ = Math.min(minZ, support.getZ());
            maxX = Math.max(maxX, support.getX());
            maxY = Math.max(maxY, support.getY());
            maxZ = Math.max(maxZ, support.getZ());
        }
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!mc.theWorld.isBlockLoaded(pos))
                        continue;
                    JsonObject entry = new JsonObject();
                    entry.add("position", block(pos));
                    entry.add("state", state(mc.theWorld.getBlockState(pos)));
                    entry.addProperty("target", pos.equals(center));
                    entry.addProperty("support", pos.equals(support));
                    entry.addProperty("distanceToTarget", round(Math.sqrt(center.distanceSq(pos))));
                    out.add(entry);
                }
            }
        }
        return out;
    }

    private JsonArray nearbyEntities(Minecraft mc, EntityPlayerSP player, net.minecraft.util.Vec3 center) {
        JsonArray out = new JsonArray();
        double radiusSq = NEARBY_ENTITY_RADIUS * NEARBY_ENTITY_RADIUS;
        int count = 0;
        for (Entity entity : mc.theWorld.getLoadedEntityList()) {
            if (entity == null || entity == player || entity.isDead)
                continue;
            double distanceSq = entity.getDistanceSq(center.xCoord, center.yCoord, center.zCoord);
            if (distanceSq > radiusSq)
                continue;
            if (count++ >= 32)
                break;
            JsonObject entry = new JsonObject();
            entry.addProperty("entityId", entity.getEntityId());
            entry.addProperty("type", entity.getClass().getSimpleName());
            entry.addProperty("name", entity.getName());
            if (entity.getDisplayName() != null)
                entry.addProperty("displayName", entity.getDisplayName().getUnformattedText());
            entry.add("position", vector(entity.posX, entity.posY, entity.posZ));
            entry.add("motion", vector(entity.motionX, entity.motionY, entity.motionZ));
            entry.addProperty("distance", round(Math.sqrt(distanceSq)));
            entry.addProperty("onGround", entity.onGround);
            if (entity instanceof EntityLivingBase) {
                EntityLivingBase living = (EntityLivingBase) entity;
                entry.addProperty("health", living.getHealth());
                entry.addProperty("maxHealth", living.getMaxHealth());
                entry.addProperty("armor", living.getTotalArmorValue());
                entry.addProperty("hurtTime", living.hurtTime);
                entry.addProperty("deathTime", living.deathTime);
                entry.addProperty("onLadder", living.isOnLadder());
                entry.addProperty("inWater", living.isInWater());
                entry.addProperty("invisible", living.isInvisible());
            }
            if (entity instanceof EntityPlayer) {
                EntityPlayer other = (EntityPlayer) entity;
                entry.addProperty("team", other.getTeam() == null ? "" : other.getTeam().getRegisteredName());
                entry.addProperty("heldSlot", other.inventory.currentItem);
                ItemStack held = other.getHeldItem();
                if (held != null)
                    entry.add("held", item(held));
            }
            if (entity instanceof EntityItem) {
                ItemStack stack = ((EntityItem) entity).getEntityItem();
                if (stack != null)
                    entry.add("stack", item(stack));
            }
            out.add(entry);
        }
        return out;
    }

    private JsonObject speed(EntityPlayerSP p) {
        JsonObject out = new JsonObject();
        out.addProperty("horizontal", round(Math.hypot(p.motionX, p.motionZ)));
        out.addProperty("vertical", round(p.motionY));
        out.addProperty("yaw", p.rotationYaw);
        out.addProperty("pitch", p.rotationPitch);
        out.addProperty("onGround", p.onGround);
        out.addProperty("sprinting", p.isSprinting());
        out.addProperty("inWater", p.isInWater());
        out.addProperty("inLava", p.isInLava());
        out.addProperty("onLadder", p.isOnLadder());
        out.addProperty("flying", p.capabilities.isFlying);
        out.addProperty("usingItem", p.isUsingItem());
        out.addProperty("hurtTime", p.hurtTime);
        out.addProperty("fallDistance", p.fallDistance);
        return out;
    }

    private static BlockPos playerSupport(EntityPlayerSP p) {
        return new BlockPos(p.posX, p.getEntityBoundingBox().minY - .05, p.posZ);
    }

    private static int ping(Minecraft mc, EntityPlayerSP player) {
        if (mc == null || player == null || mc.getNetHandler() == null)
            return 0;
        NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
        return info == null ? 0 : info.getResponseTime();
    }

    private static JsonObject item(ItemStack stack) {
        JsonObject out = new JsonObject();
        out.addProperty("name", stack.getDisplayName());
        out.addProperty("id", stackId(stack));
        out.addProperty("count", stack.stackSize);
        out.addProperty("meta", stack.getMetadata());
        out.addProperty("customName", stack.hasDisplayName());
        out.addProperty("enchanted", stack.isItemEnchanted());
        out.addProperty("damage", stack.getItemDamage());
        out.addProperty("maxDamage", stack.getMaxDamage());
        if (stack.getItem() instanceof ItemPotion) {
            JsonArray effects = new JsonArray();
            List<PotionEffect> potionEffects = ((ItemPotion) stack.getItem()).getEffects(stack);
            if (potionEffects != null) for (PotionEffect effect : potionEffects) {
                JsonObject entry = new JsonObject();
                entry.addProperty("id", effect.getPotionID());
                entry.addProperty("name", effect.getEffectName());
                entry.addProperty("amplifier", effect.getAmplifier());
                entry.addProperty("duration", effect.getDuration());
                effects.add(entry);
            }
            out.add("effects", effects);
        }
        return out;
    }

    private static String stackId(ItemStack stack) {
        return stack == null || stack.getItem() == null ? ""
            : net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()).toString();
    }

    private static JsonObject state(IBlockState state) {
        JsonObject out = new JsonObject();
        Block block = state.getBlock();
        out.addProperty("block", Block.blockRegistry.getNameForObject(block).toString());
        out.addProperty("blockName", block.getLocalizedName());
        out.addProperty("meta", block.getMetaFromState(state));
        out.addProperty("solid", block.getMaterial().isSolid());
        out.addProperty("liquid", block.getMaterial().isLiquid());
        out.addProperty("replaceable", block.getMaterial().isReplaceable());
        out.addProperty("fullCube", block.isFullCube());
        out.addProperty("opaque", block.isOpaqueCube());
        out.addProperty("translucent", block.isTranslucent());
        out.addProperty("material", block.getMaterial().toString());
        JsonObject properties = new JsonObject();
        for (Map.Entry<IProperty, Comparable> entry : state.getProperties().entrySet())
            properties.addProperty(entry.getKey().getName(), entry.getKey().getName(entry.getValue()));
        out.add("properties", properties);
        return out;
    }

    private static JsonObject face(EnumFacing face) {
        JsonObject out = new JsonObject();
        out.addProperty("name", face.getName());
        out.addProperty("index", face.getIndex());
        out.addProperty("x", face.getFrontOffsetX());
        out.addProperty("y", face.getFrontOffsetY());
        out.addProperty("z", face.getFrontOffsetZ());
        return out;
    }

    private static JsonObject bounds(AxisAlignedBB box) {
        JsonObject out = new JsonObject();
        out.addProperty("minX", round(box.minX));
        out.addProperty("minY", round(box.minY));
        out.addProperty("minZ", round(box.minZ));
        out.addProperty("maxX", round(box.maxX));
        out.addProperty("maxY", round(box.maxY));
        out.addProperty("maxZ", round(box.maxZ));
        return out;
    }

    private static JsonArray inventory(InventoryPlayer inventory, int start, int end) {
        JsonArray out = new JsonArray();
        for (int slot = start; slot < end; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack == null)
                continue;
            JsonObject entry = item(stack);
            entry.addProperty("slot", slot);
            out.add(entry);
        }
        return out;
    }

    private JsonObject moduleSettings(Minecraft mc) {
        JsonObject out = new JsonObject();
        cn.hanabi.features.Features features = mc.getHanabi() == null ? null : mc.getHanabi().features();
        if (features != null) {
            out.add("speed", moduleSetting(features.rules.speed));
            out.add("scaffold", moduleSetting(features.building.scaffold));
            out.add("rotation", moduleSetting(features.actions.rotation));
        }
        return out;
    }

    private static JsonObject moduleSetting(cn.hanabi.module.ClientModule module) {
        JsonObject out = new JsonObject();
        if (module == null)
            return out;
        out.addProperty("id", module.id);
        out.addProperty("enabled", module.isEnabled());
        out.addProperty("category", module.category.name());
        JsonObject values = new JsonObject();
        for (cn.hanabi.module.Setting<?> setting : module.settings()) {
            if (!setting.visible())
                continue;
            JsonObject entry = new JsonObject();
            entry.addProperty("group", setting.group());
            entry.add("value", settingJson(setting));
            values.add(setting.id, entry);
        }
        out.add("settings", values);
        return out;
    }

    private static com.google.gson.JsonElement settingJson(cn.hanabi.module.Setting<?> setting) {
        if (setting instanceof cn.hanabi.module.Setting.Option)
            return new JsonPrimitive(((cn.hanabi.module.Setting.Option) setting).get());
        if (setting instanceof cn.hanabi.module.Setting.Slider) {
            cn.hanabi.module.Setting.Slider slider = (cn.hanabi.module.Setting.Slider) setting;
            JsonObject out = new JsonObject();
            out.addProperty("value", slider.get());
            out.addProperty("min", slider.min);
            out.addProperty("max", slider.max);
            out.addProperty("step", slider.step);
            return out;
        }
        if (setting instanceof cn.hanabi.module.Setting.Text)
            return new JsonPrimitive(((cn.hanabi.module.Setting.Text) setting).get());
        if (setting instanceof cn.hanabi.module.Setting.Mode) {
            cn.hanabi.module.Setting.Mode mode = (cn.hanabi.module.Setting.Mode) setting;
            JsonObject out = new JsonObject();
            out.addProperty("value", mode.get());
            JsonArray choices = new JsonArray();
            for (String choice : mode.choices) choices.add(new JsonPrimitive(choice));
            out.add("choices", choices);
            return out;
        }
        if (setting instanceof cn.hanabi.module.KeybindSetting) {
            cn.hanabi.module.KeybindSetting keybind = (cn.hanabi.module.KeybindSetting) setting;
            JsonObject out = new JsonObject();
            out.addProperty("key", keybind.keyName());
            return out;
        }
        if (setting instanceof cn.hanabi.module.ItemSetting) {
            JsonArray out = new JsonArray();
            for (String item : ((cn.hanabi.module.ItemSetting) setting).get()) out.add(new JsonPrimitive(item));
            return out;
        }
        if (setting instanceof cn.hanabi.module.ModuleSelection) {
            JsonArray out = new JsonArray();
            for (String id : ((cn.hanabi.module.ModuleSelection) setting).get()) out.add(new JsonPrimitive(id));
            return out;
        }
        if (setting instanceof cn.hanabi.module.ColorSetting) {
            cn.hanabi.module.ColorSetting.Paint paint = ((cn.hanabi.module.ColorSetting) setting).get();
            JsonObject out = new JsonObject();
            out.addProperty("mode", paint.mode.name());
            out.addProperty("first", cn.hanabi.module.ColorSetting.hex(paint.first));
            out.addProperty("second", cn.hanabi.module.ColorSetting.hex(paint.second));
            out.addProperty("glow", paint.glow);
            out.addProperty("periodMs", paint.periodMs);
            return out;
        }
        return new JsonPrimitive(String.valueOf(setting.get()));
    }

    private static JsonObject block(BlockPos pos) {
        if (pos == null)
            return new JsonObject();
        JsonObject out = new JsonObject();
        out.addProperty("x", pos.getX());
        out.addProperty("y", pos.getY());
        out.addProperty("z", pos.getZ());
        return out;
    }

    private static JsonObject vector(double x, double y, double z) {
        JsonObject out = new JsonObject();
        out.addProperty("x", round(x));
        out.addProperty("y", round(y));
        out.addProperty("z", round(z));
        return out;
    }

    private static double round(double value) {
        return Math.round(value * 10_000d) / 10_000d;
    }

    private static float yawDelta(float current, float previous) {
        float delta = (current - previous) % 360f;
        if (delta >= 180f)
            delta -= 360f;
        if (delta < -180f)
            delta += 360f;
        return delta;
    }

    private void prune(long now) {
        pruneSlowState(now);
        while (!ticks.isEmpty() && ticks.peekFirst().at < now - WINDOW_MS)
            ticks.removeFirst();
        while (!packets.isEmpty() && packets.peekFirst().at < now - WINDOW_MS - PACKET_TAIL_BEFORE_MS)
            packets.removeFirst();
    }

    private void pruneSlowState(long now) {
        Iterator<Placement> it = placements.iterator();
        while (it.hasNext()) {
            Placement placement = it.next();
            if (!placement.confirmed && now - placement.at >= PLACEMENT_TIMEOUT_MS)
                it.remove();
        }
        while (!localBreaks.isEmpty() && localBreaks.peekFirst().at < now - LOCAL_BREAK_WINDOW_MS)
            localBreaks.removeFirst();
    }

    private void trimPackets() {
        while (packets.size() > MAX_PACKETS)
            packets.removeFirst();
        prune(System.currentTimeMillis());
    }

    private void write(String filename, JsonObject root) {
        try {
            Files.createDirectories(folder);
            Path target = folder.resolve(filename);
            Path temp = Files.createTempFile(folder, "record-", ".tmp");
            Files.write(temp, JSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            pruneFiles();
        } catch (IOException failure) {
            LOG.warn("Could not write Hanabi flag record " + filename, failure);
        }
    }

    private void pruneFiles() throws IOException {
        java.util.List<Path> records = new java.util.ArrayList<>();
        java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*.json");
        try {
            for (Path path : stream) records.add(path);
        } finally {
            stream.close();
        }
        records.sort((a, b) -> {
            try {
                return Files.getLastModifiedTime(b).compareTo(Files.getLastModifiedTime(a));
            } catch (IOException ignored) {
                return b.getFileName().toString().compareTo(a.getFileName().toString());
            }
        });
        for (int i = KEEP_RECORDS; i < records.size(); i++) {
            try {
                Files.deleteIfExists(records.get(i));
            } catch (IOException ignored) {
            }
        }
    }

    private void playerDigging(C07PacketPlayerDigging digging) {
        if (digging.getPosition() == null)
            return;
        boolean stop = digging.getStatus() == C07PacketPlayerDigging.Action.STOP_DESTROY_BLOCK;
        boolean creativeStart = digging.getStatus() == C07PacketPlayerDigging.Action.START_DESTROY_BLOCK
            && isCreative();
        if (!stop && !creativeStart)
            return;
        localBreaks.addLast(new BlockPosition(digging.getPosition(), System.currentTimeMillis()));
        while (localBreaks.size() > MAX_PLACEMENTS)
            localBreaks.removeFirst();
    }

    private static boolean isCreative() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.playerController != null
            && mc.playerController.getCurrentGameType().isCreative();
    }

    private static String packetName(Packet<?> packet) {
        return packet == null ? "null" : packet.getClass().getSimpleName();
    }

    private static boolean isLocalPlayer(int entityId) {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.thePlayer != null && mc.thePlayer.getEntityId() == entityId;
    }

    private static final class BlockPosition {
        final BlockPos pos;
        final long at;

        BlockPosition(BlockPos pos, long at) {
            this.pos = pos;
            this.at = at;
        }
    }

    private static final class Tick {
        final long at;
        final int sequence;
        final long worldTime;
        final double x, y, z, mx, my, mz;
        final float yaw, pitch, lastYaw;
        final boolean onGround, sprinting, sneaking, jump;
        final float forward, strafe, fallDistance;
        final int slot;

        Tick(long at, EntityPlayerSP p, int sequence) {
            this.at = at;
            this.sequence = sequence;
            this.worldTime = p.worldObj.getTotalWorldTime();
            this.x = p.posX;
            this.y = p.posY;
            this.z = p.posZ;
            this.mx = p.motionX;
            this.my = p.motionY;
            this.mz = p.motionZ;
            this.yaw = p.rotationYaw;
            this.lastYaw = p.prevRotationYaw;
            this.pitch = p.rotationPitch;
            this.onGround = p.onGround;
            this.sprinting = p.isSprinting();
            this.sneaking = p.isSneaking();
            this.fallDistance = p.fallDistance;
            this.forward = p.movementInput == null ? 0 : p.movementInput.moveForward;
            this.strafe = p.movementInput == null ? 0 : p.movementInput.moveStrafe;
            this.jump = p.movementInput != null && p.movementInput.jump;
            this.slot = p.inventory.currentItem;
        }
    }

    private static final class PacketEntry {
        final long at;
        final int tick;
        final boolean incoming;
        final String name;
        final JsonObject data;

        PacketEntry(long at, int tick, boolean incoming, Packet<?> packet) {
            this.at = at;
            this.tick = tick;
            this.incoming = incoming;
            this.name = packetName(packet);
            this.data = summary(packet);
        }

        static PacketEntry out(Packet<?> packet, int tick) {
            return new PacketEntry(System.currentTimeMillis(), tick, false, packet);
        }

        static PacketEntry in(Packet<?> packet, int tick) {
            return new PacketEntry(System.currentTimeMillis(), tick, true, packet);
        }

        private static JsonObject summary(Packet<?> packet) {
            JsonObject data = new JsonObject();
            if (packet instanceof C03PacketPlayer) {
                C03PacketPlayer c03 = (C03PacketPlayer) packet;
                data.addProperty("onGround", c03.isOnGround());
                data.addProperty("moving", c03.isMoving());
                data.addProperty("rotating", c03.getRotating());
                if (c03.isMoving())
                    data.add("position", vector(c03.getPositionX(), c03.getPositionY(), c03.getPositionZ()));
                if (c03.getRotating()) {
                    data.addProperty("yaw", c03.getYaw());
                    data.addProperty("pitch", c03.getPitch());
                }
            } else if (packet instanceof S08PacketPlayerPosLook) {
                S08PacketPlayerPosLook s08 = (S08PacketPlayerPosLook) packet;
                data.add("position", vector(s08.getX(), s08.getY(), s08.getZ()));
                data.addProperty("yaw", s08.getYaw());
                data.addProperty("pitch", s08.getPitch());
                JsonArray flags = new JsonArray();
                for (S08PacketPlayerPosLook.EnumFlags flag : s08.func_179834_f())
                    flags.add(new JsonPrimitive(flag.name()));
                data.add("flags", flags);
            } else if (packet instanceof C08PacketPlayerBlockPlacement) {
                C08PacketPlayerBlockPlacement c08 = (C08PacketPlayerBlockPlacement) packet;
                data.add("position", block(c08.getPosition()));
                data.addProperty("direction", c08.getPlacedBlockDirection());
                if (c08.getStack() != null)
                    data.add("stack", item(c08.getStack()));
            } else if (packet instanceof C09PacketHeldItemChange) {
                data.addProperty("slot", ((C09PacketHeldItemChange) packet).getSlotId());
            } else if (packet instanceof C0BPacketEntityAction) {
                C0BPacketEntityAction action = (C0BPacketEntityAction) packet;
                data.addProperty("action", action.getAction().name());
                data.addProperty("aux", action.getAuxData());
            } else if (packet instanceof S12PacketEntityVelocity) {
                S12PacketEntityVelocity velocity = (S12PacketEntityVelocity) packet;
                data.addProperty("entityId", velocity.getEntityID());
                data.addProperty("localPlayer", isLocalPlayer(velocity.getEntityID()));
                data.add("motion", vector(velocity.getMotionX() / 8000d, velocity.getMotionY() / 8000d,
                    velocity.getMotionZ() / 8000d));
            } else if (packet instanceof S18PacketEntityTeleport) {
                S18PacketEntityTeleport teleport = (S18PacketEntityTeleport) packet;
                data.addProperty("entityId", teleport.getEntityId());
                data.addProperty("localPlayer", isLocalPlayer(teleport.getEntityId()));
                data.add("position", vector(teleport.getX() / 32d, teleport.getY() / 32d, teleport.getZ() / 32d));
                data.addProperty("yaw", teleport.getYaw() * 360d / 256d);
                data.addProperty("pitch", teleport.getPitch() * 360d / 256d);
                data.addProperty("onGround", teleport.getOnGround());
            } else if (packet instanceof S06PacketUpdateHealth) {
                S06PacketUpdateHealth health = (S06PacketUpdateHealth) packet;
                data.addProperty("health", health.getHealth());
                data.addProperty("food", health.getFoodLevel());
                data.addProperty("saturation", health.getSaturationLevel());
            } else if (packet instanceof S27PacketExplosion) {
                S27PacketExplosion explosion = (S27PacketExplosion) packet;
                data.add("position", vector(explosion.getX(), explosion.getY(), explosion.getZ()));
                data.addProperty("strength", explosion.getStrength());
                data.add("motion", vector(explosion.func_149149_c(), explosion.func_149144_d(), explosion.func_149147_e()));
            } else if (packet instanceof S03PacketTimeUpdate) {
                S03PacketTimeUpdate time = (S03PacketTimeUpdate) packet;
                data.addProperty("totalWorldTime", time.getTotalWorldTime());
                data.addProperty("worldTime", time.getWorldTime());
            } else if (packet instanceof S23PacketBlockChange) {
                S23PacketBlockChange change = (S23PacketBlockChange) packet;
                data.add("position", block(change.getBlockPosition()));
                data.add("state", state(change.getBlockState()));
            } else if (packet instanceof S22PacketMultiBlockChange) {
                S22PacketMultiBlockChange multi = (S22PacketMultiBlockChange) packet;
                data.addProperty("count", multi.getChangedBlocks().length);
                JsonArray changes = new JsonArray();
                for (S22PacketMultiBlockChange.BlockUpdateData change : multi.getChangedBlocks()) {
                    if (changes.size() >= 64)
                        break;
                    JsonObject entry = new JsonObject();
                    entry.add("position", block(change.getPos()));
                    entry.add("state", state(change.getBlockState()));
                    changes.add(entry);
                }
                data.add("changes", changes);
                data.addProperty("truncated", multi.getChangedBlocks().length > 64);
            } else if (packet instanceof C07PacketPlayerDigging) {
                C07PacketPlayerDigging digging = (C07PacketPlayerDigging) packet;
                data.addProperty("action", digging.getStatus().name());
                data.add("position", block(digging.getPosition()));
                data.addProperty("facing", digging.getFacing().name());
            } else if (packet instanceof C02PacketUseEntity) {
                C02PacketUseEntity use = (C02PacketUseEntity) packet;
                data.addProperty("action", use.getAction().name());
                data.addProperty("entityId", use.getEntityId());
                data.addProperty("localPlayer", isLocalPlayer(use.getEntityId()));
                if (use.getHitVec() != null)
                    data.add("hit", vector(use.getHitVec().xCoord, use.getHitVec().yCoord, use.getHitVec().zCoord));
            } else if (packet instanceof C0CPacketInput) {
                C0CPacketInput input = (C0CPacketInput) packet;
                data.addProperty("forward", input.getForwardSpeed());
                data.addProperty("strafe", input.getStrafeSpeed());
                data.addProperty("jumping", input.isJumping());
                data.addProperty("sneaking", input.isSneaking());
            } else if (packet instanceof C0EPacketClickWindow) {
                C0EPacketClickWindow click = (C0EPacketClickWindow) packet;
                data.addProperty("windowId", click.getWindowId());
                data.addProperty("slot", click.getSlotId());
                data.addProperty("button", click.getUsedButton());
                data.addProperty("mode", click.getMode());
                data.addProperty("actionNumber", click.getActionNumber());
                if (click.getClickedItem() != null)
                    data.add("stack", item(click.getClickedItem()));
            } else if (packet instanceof C0FPacketConfirmTransaction) {
                C0FPacketConfirmTransaction confirm = (C0FPacketConfirmTransaction) packet;
                data.addProperty("windowId", confirm.getWindowId());
                data.addProperty("actionNumber", confirm.getUid());
            } else if (packet instanceof C10PacketCreativeInventoryAction) {
                C10PacketCreativeInventoryAction creative = (C10PacketCreativeInventoryAction) packet;
                data.addProperty("slot", creative.getSlotId());
                if (creative.getStack() != null)
                    data.add("stack", item(creative.getStack()));
            } else if (packet instanceof C13PacketPlayerAbilities) {
                C13PacketPlayerAbilities abilities = (C13PacketPlayerAbilities) packet;
                data.addProperty("flying", abilities.isFlying());
                data.addProperty("allowFlying", abilities.isAllowFlying());
                data.addProperty("creative", abilities.isCreativeMode());
                data.addProperty("invulnerable", abilities.isInvulnerable());
            } else if (packet instanceof C0APacketAnimation) {
                data.addProperty("action", "swing");
            } else if (packet instanceof S0BPacketAnimation) {
                S0BPacketAnimation animation = (S0BPacketAnimation) packet;
                data.addProperty("entityId", animation.getEntityID());
                data.addProperty("localPlayer", isLocalPlayer(animation.getEntityID()));
                data.addProperty("animation", animation.getAnimationType());
            } else if (packet instanceof S2DPacketOpenWindow) {
                S2DPacketOpenWindow open = (S2DPacketOpenWindow) packet;
                data.addProperty("windowId", open.getWindowId());
                data.addProperty("guiId", open.getGuiId());
                data.addProperty("slots", open.getSlotCount());
                if (open.getWindowTitle() != null)
                    data.addProperty("title", open.getWindowTitle().getUnformattedText());
            } else if (packet instanceof S2EPacketCloseWindow) {
                data.addProperty("action", "closeWindow");
            } else if (packet instanceof S2FPacketSetSlot) {
                S2FPacketSetSlot slot = (S2FPacketSetSlot) packet;
                data.addProperty("windowId", slot.func_149175_c());
                data.addProperty("slot", slot.func_149173_d());
                if (slot.func_149174_e() != null)
                    data.add("stack", item(slot.func_149174_e()));
            } else if (packet instanceof S32PacketConfirmTransaction) {
                S32PacketConfirmTransaction confirm = (S32PacketConfirmTransaction) packet;
                data.addProperty("windowId", confirm.getWindowId());
                data.addProperty("actionNumber", confirm.getActionNumber());
                data.addProperty("accepted", confirm.func_148888_e());
            }
            return data;
        }
    }

    static final class Placement {
        final long at;
        final BlockPos pos;
        final BlockPos support;
        final EnumFacing face;
        final IBlockState expectedBlock;
        final IBlockState placedState;
        final String material;
        final String itemId;
        final int itemMeta;
        final int tick;
        final long worldTime;
        final double x, y, z;
        final float yaw, pitch;
        boolean confirmed;

        Placement(BlockPos pos, BlockPos support, EnumFacing face, IBlockState placedState,
                  ItemStack material,
                  int tick, long worldTime, double x, double y, double z, float yaw, float pitch) {
            this.at = System.currentTimeMillis();
            this.pos = pos;
            this.support = support;
            this.face = face;
            this.placedState = placedState;
            this.expectedBlock = material != null && material.getItem() instanceof ItemBlock
                ? ((ItemBlock) material.getItem()).getBlock().getDefaultState() : null;
            this.material = material == null ? "" : material.getDisplayName();
            this.itemId = stackId(material);
            this.itemMeta = material == null ? 0 : material.getMetadata();
            this.tick = tick;
            this.worldTime = worldTime;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        boolean matches(IBlockState actual) {
            if (actual == null)
                return false;
            if (expectedBlock != null)
                return actual.getBlock() == expectedBlock.getBlock();
            if (placedState == null)
                return !actual.getBlock().getMaterial().isReplaceable();
            return actual.getBlock() == placedState.getBlock();
        }
    }

    private static long worldTime() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null || mc.theWorld == null ? 0L : mc.theWorld.getTotalWorldTime();
    }
}
