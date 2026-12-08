package cn.hanabi.features;

import cn.hanabi.module.ModuleManager;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;

public final class Features {
    public final ActionRotation viewRotation = new ActionRotation();
    public final DisplayFeatures display = new DisplayFeatures(viewRotation);
    public final WorldOverlays overlays = new WorldOverlays();
    public final WorldEffects effects = new WorldEffects();
    public final PlayerActions actions = new PlayerActions();
    public final BuildingActions building = new BuildingActions();
    public final InventoryActions inventory = new InventoryActions();
    public final LocalRules rules = new LocalRules();
    public final Disabler disabler = new Disabler();
    public final ClientDisablers clientDisablers = new ClientDisablers();
    private final FlagRecorder flagRecords;
    private volatile boolean recording;
    private final FlyController fly = new FlyController(rules.flight, rules.zoomSpeed);
    private final SpeedController speedCtrl =
        new SpeedController(rules);
    public final MultiplayerAbilities multiplayer = new MultiplayerAbilities(rules);
    private WorldClient world;
    private final net.minecraft.util.Vec3[] recentPositions = new net.minecraft.util.Vec3[8];
    private int sampleIndex, lastMotionTick, lastSpeedMotionTick = -100;
    private Feature motionOwner;
    private net.minecraft.client.entity.EntityPlayerSP player;

    public Features(ModuleManager manager, Path gameDir) {
        flagRecords = new FlagRecorder(gameDir);
        viewRotation.configure(actions.aura, ActionRotation.Task.KILLAURA);
        viewRotation.configure(building.scaffold, ActionRotation.Task.SCAFFOLD, ActionRotation.Task.MOVE_TOWER);
        viewRotation.configure(inventory.aura, ActionRotation.Task.CHEST);
        viewRotation.configure(actions.aim, ActionRotation.Task.AIM);
        viewRotation.configure(rules.speed, ActionRotation.Task.SPEED);
        viewRotation.configure(rules.noFall, ActionRotation.Task.NOFALL);
        viewRotation.configure(inventory.autoUse, ActionRotation.Task.SUPPLY);
        actions.configureRotationSync(viewRotation);
        display.register(manager);
        overlays.register(manager);
        effects.register(manager);
        actions.register(manager);
        rules.register(manager);
        inventory.register(manager);
        building.register(manager);
        multiplayer.register(manager);
        disabler.register(manager);
        clientDisablers.register(manager);
    }

    void configurePathActions() {
        building.syncPathActions(actions.pathActionsSynchronized());
    }

    public void tick(Minecraft mc) {
        if (world != mc.theWorld || player != mc.thePlayer) {
            motionOwner=null;
            lastSpeedMotionTick=-100;
            viewRotation.release();
            actions.reset(mc);
            overlays.reset();
            effects.reset();
            inventory.reset();
            building.reset();
            display.reset(mc);
            multiplayer.reset();
            flagRecords.beginSession();
            world = mc.theWorld;
            player = mc.thePlayer;
        }
        boolean recordNow = rules.speed.isEnabled() && rules.flagRecord.get() || building.recordsPlacements();
        if (recordNow != recording) {
            recording = recordNow;
            flagRecords.beginSession();
        }
        if (recording)
            flagRecords.tick(mc);
        viewRotation.beginPlan();
        configurePathActions();
        actions.clearCombatTarget();
        actions.checkBlock(mc);
        if (mc.thePlayer == null || world == null || mc.isGamePaused()) {
            viewRotation.release();
            return;
        }
        disabler.tick(mc);
        clientDisablers.tick(mc);
        fly.tick(mc);
        display.tick(mc);
        overlays.tick(mc);
        effects.tick(mc);
        viewRotation.beginTick();
        try {
            inventory.beginTick(mc);
            if (multiplayer.tick(mc)) {
                building.interruptBridge(mc);
                return;
            }
            if (!inventory.pauseInCombat.get() && !display.freecam.isEnabled() && inventory.startGoldenApple(mc, actions)) {
                building.stopMining(mc);
                building.interruptBridge(mc);
                return;
            }
            boolean canAct = player.isEntityAlive() && !player.isPlayerSleeping()
                && !player.isSpectator() && !player.isRiding() && mc.getRenderViewEntity() == player
                && !display.freecam.isEnabled() && (!player.isUsingItem() || actions.holdingBlock(mc))
                && !mc.gameSettings.keyBindAttack.isKeyDown() && !mc.gameSettings.keyBindUseItem.isKeyDown();
            boolean available = mc.currentScreen == null && canAct;
            if (!available)
                building.interruptBridge(mc);
            boolean bridging = available && building.bridge(mc, viewRotation);
            actions.tick(mc, canAct, bridging, viewRotation);
            speedCtrl.tick(mc, viewRotation);
            if (viewRotation.handlingAction()) {
                building.stopMining(mc);
            } else {
                if (!display.freecam.isEnabled())
                    inventory.tick(mc, available);
                if (!viewRotation.handlingAction()) building.tick(mc);
            }
        } finally {
            viewRotation.retainPendingClaim();
            viewRotation.endTick();
        }
    }

    public static Features current() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null || mc.getHanabi() == null ? null : mc.getHanabi().features();
    }

    /** Hook for {@link net.minecraft.entity.player.EntityPlayer#moveEntityWithHeading} before vanilla physics. */
    public boolean applyFlyMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return moveTracked(player, rules.flight);
    }

    private boolean moveTracked(net.minecraft.client.entity.EntityPlayerSP p, Feature module) {
        double x=p.posX,y=p.posY,z=p.posZ;
        boolean moved=module==rules.flight ? fly.move(p) : speedCtrl.move(p);
        if (moved && module == rules.speed)
            lastSpeedMotionTick = p.ticksExisted;
        if (moved && rules.correctionGuard.isEnabled()) {
            if (motionOwner!=module || p.ticksExisted-lastMotionTick>1) {
                java.util.Arrays.fill(recentPositions,null);
                sampleIndex=0;
            }
            recentPositions[sampleIndex]=new net.minecraft.util.Vec3(x,y,z);
            sampleIndex=(sampleIndex+1)%recentPositions.length;
            lastMotionTick=p.ticksExisted;
            motionOwner=module;
        }
        return moved;
    }

    private void positionCorrected(Minecraft mc, double x,double y,double z,boolean terrainLoaded) {
        Feature module=motionOwner;
        motionOwner=null;
        if (module==null || !terrainLoaded || !rules.correctionGuard.isEnabled() || !module.isEnabled()
                || mc.thePlayer!=player || mc.theWorld!=world || player.isRiding() || !player.isEntityAlive()
                || player.ticksExisted-lastMotionTick>2 || player.getDistanceSq(x,y,z)<.25) return;
        net.minecraft.util.Vec3 destination=new net.minecraft.util.Vec3(x,y,z);
        for (net.minecraft.util.Vec3 pos : recentPositions) {
            if (pos!=null && pos.squareDistanceTo(destination)<.25) {
                mc.getHanabi().modules().setEnabled(module.id,false);
                mc.getHanabi().notifications.action("hanabi.notice.correction",net.minecraft.client.resources.I18n.format("hanabi.module."+module.id));
                break;
            }
        }
    }

    /** Called by the position-look handler while the packet is still available. */
    public void positionCorrected(Minecraft mc, S08PacketPlayerPosLook packet, double x, double y, double z,
                                  boolean terrainLoaded) {
        Feature module = motionOwner;
        boolean speedFlag = rules.speed.isEnabled() && rules.flagRecord.get() && terrainLoaded
            && (module == rules.speed || (module == null && player != null
                && player.ticksExisted - lastSpeedMotionTick <= 2));
        if (speedFlag) {
            if (!recording) {
                recording = true;
                flagRecords.beginSession();
            }
            flagRecords.lagback(mc, packet);
        }
        positionCorrected(mc, x, y, z, terrainLoaded);
    }

    public void recordPacketOut(net.minecraft.network.Packet<?> packet) {
        Minecraft mc = Minecraft.getMinecraft();
        if (recording && mc != null && mc.theWorld != null && mc.theWorld == world)
            flagRecords.packetOut(packet);
    }

    public void recordPacketIn(Minecraft mc, net.minecraft.network.Packet<?> packet) {
        if (recording && mc.theWorld != null && mc.thePlayer != null && mc.theWorld == world)
            flagRecords.packetIn(packet);
    }

    public void recordBlockChange(Minecraft mc, boolean fromServer, net.minecraft.util.BlockPos pos,
                                  net.minecraft.block.state.IBlockState state) {
        if (recording && mc.theWorld != null && mc.theWorld == world)
            flagRecords.blockChange(mc, fromServer, pos, state);
    }

    public void recordPlacement(Minecraft mc, net.minecraft.util.BlockPos placed, net.minecraft.util.BlockPos support,
                                net.minecraft.util.EnumFacing face,
                                net.minecraft.item.ItemStack material) {
        if (recording && mc.theWorld != null && mc.theWorld == world)
            flagRecords.placement(mc, placed, support, face, material);
    }

    boolean flatFlight() { return fly.flatFlight(); }

    public boolean flightOwnsMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return fly.ownsMotion(player);
    }

    public void flightDisabled() {
        fly.disabled(Minecraft.getMinecraft());
    }

    public void shutdown() {
        flagRecords.shutdown();
    }

    /** A moving tower owns horizontal motion while it climbs, ahead of Speed. */
    public boolean applyTowerMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return building.towerMove(player);
    }

    public boolean applySpeedMotion(net.minecraft.client.entity.EntityPlayerSP player) {
        return moveTracked(player, rules.speed);
    }
}
