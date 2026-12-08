package cn.hanabi.features;

import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.function.Predicate;
import net.minecraft.block.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.*;
import net.minecraft.util.*;

final class Scaffold {
    private final Feature module;
    private final Setting.Mode selection, takeoff, towerMode;
    private final Setting.Slider towerMotion, towerStrafe, towerAirSteering;
    private final Setting.Option flagRecord;
    private BlockPos launchSupport, towerBase;
    private float launchYaw;
    private boolean lowTowerStart;
    private int outboundSamples;
    private double peakHorizontalSpeed;
    private BlockPos queuedCell;
    private MovingObjectPosition queuedHit;
    private enum JumpPhase { IDLE, ALIGNING, READY, OUTBOUND, BUILDING }
    private JumpPhase jumpPhase = JumpPhase.IDLE;
    private int readySince = -1;
    private double launchX, launchZ;
    private final Setting.Slider lead, extend, halfWidth, delay, turn, depth;
    private final Setting.Option filter, edgeGuard, keepLevel, tower, moveTower, bridgeSprint;
    private boolean pathActionsSync;
    private boolean sprintReady;
    private int bridgeLevel = Integer.MIN_VALUE, lastGroundFloor = Integer.MIN_VALUE;
    private int nextPlace, lastPlacement = -100;
    private int restoreSlot = -1, materialSlot = -1;
    private int liftPhase = -1;

    Scaffold(Feature module) {
        this.module = module;
        lead = module.sliderWhen("lead_ticks", 1, 5, 2, () -> module.using("lead"));
        extend = module.sliderWhen("extend_blocks", 1, 6, 1, () -> module.using("extend"));
        halfWidth = module.sliderWhen("side_blocks", 1, 2, 1, () -> module.using("wide_bridge"));
        takeoff = module.choiceWhen(
            "telly_takeoff", "forward_jump", () -> module.using("telly"), "forward_jump", "side_jump");
        depth = module.slider("bridge_search_depth", 1, 6, 4);
        selection = module.choice("block_slot", "largest_stack", "held_slot", "first_slot", "largest_stack");
        filter = module.toggle("filter_blocks", false);
        module.itemsWhen("minecraft:stone", filter::get);
        edgeGuard = module.toggle("edge_guard", true);
        bridgeSprint = module.toggle("bridge_sprint", false);
        flagRecord = module.toggle("flag_record", false);
        keepLevel = module.optionWhen("keep_level", false, () -> !module.using("telly"));
        tower = module.toggle("tower", true);
        towerMode = module.choiceWhen("tower_mode", "jump_land", tower::get, "jump_land", "motion_lift");
        towerMotion = module.fineSliderWhen("tower_motion", .30, .40, .01, .33,
            () -> tower.get() && towerMode.get().equals("motion_lift"));
        moveTower = module.optionWhen("move_tower", false, tower::get);
        towerStrafe = module.sliderWhen("tower_strafe_speed", 0, 60, 0, () -> tower.get() && moveTower.get());
        towerAirSteering = module.sliderWhen("tower_air_steering", 0, 100, 100,
            () -> tower.get() && moveTower.get() && towerStrafe.get() > 0);
        delay = module.slider("interval_ticks", 1, 12, 2);
        turn = module.slider("turn_rate", 1, 180, 85);
        module.groupSettings("bridging", module.mode, lead, extend, halfWidth, takeoff, depth, keepLevel, edgeGuard, bridgeSprint);
        module.groupSettings("tower", tower, towerMode, towerMotion, moveTower, towerStrafe, towerAirSteering);
        module.groupSettings("materials", selection, filter, module.items);
        module.groupSettings("placement", delay, turn, flagRecord);
    }

    void syncPathActions(boolean enabled) {
        pathActionsSync = enabled;
    }

    void reset() {
        cancelJump();
        restoreSlot = materialSlot = -1;
        sprintReady = false;
        nextPlace = 0;
        lastPlacement = -100;
        bridgeLevel = lastGroundFloor = Integer.MIN_VALUE;
        Features features = Features.current();
        if (features != null)
            features.viewRotation.discardPending(
                ActionRotation.Task.SCAFFOLD, ActionRotation.Task.MOVE_TOWER);
    }

    private void restoreSlot(Minecraft mc) {
        if (restoreSlot < 0)
            return;
        int slot = restoreSlot;
        int selected = materialSlot;
        restoreSlot = materialSlot = -1;
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || p.inventory.currentItem != selected || p.inventory.currentItem == slot)
            return;
        p.inventory.currentItem = slot;
        mc.playerController.syncCurrentPlayItem();
    }

    boolean guardEdge() {
        return module.isEnabled() && edgeGuard.get();
    }

    boolean wantsSprint() {
        return module.isEnabled() && bridgeSprint.get() && sprintReady;
    }

    boolean launchingTelly() {
        return jumpPhase == JumpPhase.OUTBOUND && outboundSamples == 0;
    }

    boolean recordsPlacements() {
        return module.isEnabled() && flagRecord.get();
    }

    void interrupt(Minecraft mc) {
        cancelJump();
        sprintReady = false;
        restoreSlot(mc);
    }

    boolean tick(Minecraft mc, ActionRotation rotation) {
        if (!module.isEnabled()) {
            rotation.discardPending(ActionRotation.Task.SCAFFOLD, ActionRotation.Task.MOVE_TOWER);
            restoreSlot(mc);
            reset();
            return false;
        }
        if (restoreSlot >= 0 && mc.thePlayer.inventory.currentItem != materialSlot)
            restoreSlot = materialSlot = -1;
        boolean bridging = bridgeTick(mc, rotation);
        // Keep the material slot across active placements and only restore once bridging stops, so the held-item
        // packet never shares a window with a placement.
        if (!bridging)
            restoreSlot(mc);
        return bridging;
    }

    private boolean bridgeTick(Minecraft mc, ActionRotation rotation) {
        EntityPlayerSP p = mc.thePlayer;
        if (p.onGround)
            lastGroundFloor = MathHelper.floor_double(p.getEntityBoundingBox().minY + .001) - 1;
        int slot = selectSlot(p);
        sprintReady = slot >= 0 && !p.isUsingItem() && !p.capabilities.isFlying && !p.isOnLadder()
            && !p.isInWater() && !p.isInLava();
        if (slot < 0) {
            rotation.discardPending(ActionRotation.Task.SCAFFOLD, ActionRotation.Task.MOVE_TOWER);
            cancelJump();
            return false;
        }
        if (towerTick(mc, rotation, slot))
            return true;
        if (module.using("telly"))
            return tellyTick(mc, rotation, slot);
        cancelJump();
        MovingObjectPosition preview = nextStep(mc, slot, true);
        if (preview == null) {
            rotation.discardPending(ActionRotation.Task.SCAFFOLD);
            if (p.ticksExisted - lastPlacement <= 12
                && Math.hypot(p.posX - p.lastTickPosX, p.posZ - p.lastTickPosZ) > .01)
                rotation.keepPlacementFacing();
            return false;
        }
        rotation.aimPlacement(p, () -> {
            if (!module.isEnabled() || p.isUsingItem() || !usable(p.inventory.getStackInSlot(slot)))
                return null;
            // The movement just resolved may have exposed a one-click face or removed the gap entirely.
            MovingObjectPosition hit = nextStep(mc, slot, false);
            if (hit == null) {
                rotation.discardPending(ActionRotation.Task.SCAFFOLD);
                return preview.hitVec;
            }
            if (p.ticksExisted >= nextPlace)
                rotation.afterMovement(ActionRotation.Task.SCAFFOLD, hit.hitVec, turn.get().floatValue(),
                    () -> place(mc, slot, hit));
            else
                rotation.discardPending(ActionRotation.Task.SCAFFOLD);
            return hit.hitVec;
        }, turn.get().floatValue(), ActionRotation.Task.SCAFFOLD);
        return true;
    }

    private void cancelJump() {
        towerBase = launchSupport = null;
        readySince = -1;
        jumpPhase = JumpPhase.IDLE;
        queuedCell = null;
        queuedHit = null;
    }

    float input(Minecraft mc, MovementInput input, float sprintIntent) {
        EntityPlayerSP p = mc.thePlayer;
        if (!module.isEnabled())
            return sprintIntent;
        if (towerBase != null && module.isEnabled() && !moveTower.get() && mc.gameSettings.keyBindJump.isKeyDown()) {
            input.moveForward = input.moveStrafe = 0;
            p.motionX = p.motionZ = 0;
            return 0;
        }
        if (towerBase != null && module.isEnabled() && moveTower.get() && (input.moveForward != 0 || input.moveStrafe != 0)) {
            // At a diagonal corner two support faces may be needed. Wait over the last tread while placing them.
            // Predict with the velocity this movement will actually use; a strafe drive can turn at once.
            double[] drive = towerDrive(p, input.moveForward, input.moveStrafe);
            AxisAlignedBB feet = drive == null ? p.getEntityBoundingBox().offset(p.motionX, 0, p.motionZ)
                : p.getEntityBoundingBox().offset(drive[0], 0, drive[1]);
            int y = towerBase.getY();
            AxisAlignedBB support = new AxisAlignedBB(feet.minX + .04, y + .99, feet.minZ + .04,
                feet.maxX - .04, y + 1.99, feet.maxZ - .04);
            if (mc.theWorld.getCollidingBoundingBoxes(p, support).isEmpty()) {
                input.moveForward = input.moveStrafe = 0;
                p.motionX = p.motionZ = 0;
                return 0;
            }
        }
        if ((jumpPhase != JumpPhase.ALIGNING && jumpPhase != JumpPhase.READY) || !module.isEnabled()
            || !module.using("telly") || !p.onGround || input.sneak)
            return sprintIntent;
        if (jumpPhase == JumpPhase.ALIGNING) {
            input.moveForward = input.moveStrafe = 0;
            return 0;
        }
        if (readySince == p.ticksExisted)
            return 0;
        input.jump = true;
        jumpPhase = JumpPhase.OUTBOUND;
        readySince = -1;
        outboundSamples = 0;
        peakHorizontalSpeed = 0;
        // A sprint jump adds an impulse along the character's facing. A sideways takeoff uses a strafe jump.
        return takeoff.get().equals("side_jump") ? 0 : sprintIntent;
    }

    private boolean towerTick(Minecraft mc, ActionRotation rotation, int slot) {
        EntityPlayerSP p = mc.thePlayer;
        boolean steering = mc.gameSettings.keyBindForward.isKeyDown() || mc.gameSettings.keyBindBack.isKeyDown()
            || mc.gameSettings.keyBindLeft.isKeyDown() || mc.gameSettings.keyBindRight.isKeyDown();
        boolean movingTower = steering && moveTower.get();
        if (!tower.get() || p.capabilities.isFlying || p.isInWater()
            || p.isInLava() || p.isOnLadder() || p.isUsingItem() || mc.gameSettings.keyBindSneak.isKeyDown()) {
            towerBase = null;
            return false;
        }
        if (p.onGround) {
            towerBase = null;
            if (!mc.gameSettings.keyBindJump.isKeyDown())
                return false;
            int y = MathHelper.floor_double(p.getEntityBoundingBox().minY - .001);
            towerBase = takeoffSupport(mc, y);
            lowTowerStart = p.getEntityBoundingBox().minY < y + .999;
            // With move tower off, ordinary forward jumps on solid ground still belong to bridging.
            if (steering && !movingTower && towerBase != null && towerBase.equals(new BlockPos(p.posX,y,p.posZ))) {
                towerBase = null;
                return false;
            }
        }
        if (towerBase == null || p.getEntityBoundingBox().minY < towerBase.getY() - .001) {
            towerBase = null;
            return false;
        }
        jumpPhase = JumpPhase.IDLE;
        launchSupport = null;
        // Motion lift keeps rising instead of landing on each tread. A moving tower places its treads beside the
        // column, so it keeps the landing cycle.
        boolean lift = towerMode.get().equals("motion_lift") && !movingTower
            && mc.gameSettings.keyBindJump.isKeyDown();
        double feetY = p.getEntityBoundingBox().minY;
        if (lift && !p.onGround) {
            // The player never lands here, so a finished tread becomes the base while still in the air.
            while (!replaceable(mc, towerBase.up()) && feetY >= towerBase.getY() + 2 - .001)
                towerBase = towerBase.up();
        }
        BlockPos base = towerBase;
        int level = base.getY() + 1;
        if (p.onGround)
            p.resetJumpCooldown();
        if (lift) {
            // One block per three ticks: the first two ticks of a vanilla jump (0.42, then about 0.33), then a third
            // step cut to land exactly on the next whole block, where the tread is placed and the next jump starts.
            if (p.onGround) {
                liftPhase = 0; // The held jump key supplies the 0.42 takeoff.
            } else if (liftPhase >= 0) {
                liftPhase = (liftPhase + 1) % 3;
                double floor = Math.floor(feetY + 1e-6);
                if (liftPhase == 1) {
                    p.motionY = towerMotion.get();
                } else if (liftPhase == 2 && feetY - floor > .5) {
                    p.motionY = floor + 1 - feetY;
                } else if (liftPhase == 0 && feetY - floor < 1e-3
                    && !replaceable(mc, new BlockPos(p.posX, floor - 2, p.posZ))) {
                    // Start the next step only while the tread below the one being placed exists, so a stalled
                    // placement ends the climb instead of lifting the player away from the column.
                    p.motionY = .42;
                } else {
                    liftPhase = -1;
                }
            }
        } else {
            liftPhase = -1;
            AxisAlignedBB feet = p.getEntityBoundingBox().offset(p.motionX, 0, p.motionZ);
            AxisAlignedBB landingSurface = new AxisAlignedBB(feet.minX, level + .99, feet.minZ,
                feet.maxX, level + 1, feet.maxZ);
            if (!p.onGround && feetY >= level + 1 && p.motionY > -.25
                && mc.gameSettings.keyBindJump.isKeyDown()
                && !mc.theWorld.getCollidingBoundingBoxes(p, landingSurface).isEmpty()) {
                p.motionY = -.25;
            }
        }
        // Queue the click under the same task that aims it. A higher-priority aim discards lower-priority queued
        // clicks, so a MOVE_TOWER aim would otherwise drop its own SCAFFOLD click before the synchronized tick.
        ActionRotation.Task task = movingTower ? ActionRotation.Task.MOVE_TOWER : ActionRotation.Task.SCAFFOLD;
        rotation.aimPlacement(p, () -> {
            if (!module.isEnabled() || !tower.get() || !base.equals(towerBase))
                return null;
            MovingObjectPosition hit = towerStep(mc, base, slot, movingTower);
            if (hit == null) {
                rotation.discardPending(ActionRotation.Task.SCAFFOLD, ActionRotation.Task.MOVE_TOWER);
                Vec3 eyes=p.getPositionEyes(1);
                return new Vec3(MathHelper.clamp_double(eyes.xCoord,base.getX()+.06,base.getX()+.94),
                    base.getY()+1,MathHelper.clamp_double(eyes.zCoord,base.getZ()+.06,base.getZ()+.94));
            }
            if (p.ticksExisted >= nextPlace)
                rotation.afterMovement(task, hit.hitVec, turn.get().floatValue(), () -> place(mc, slot, hit));
            else
                rotation.discardPending(task);
            return hit.hitVec;
        }, turn.get().floatValue(), task);
        return true;
    }

    /**
     * Horizontal drive for a moving tower, run in place of vanilla heading physics. The input has already been turned
     * into the body frame by the movement fix. In the air, steering sets how much of the gap to the wanted velocity
     * closes each tick: 100 changes direction at once, 0 keeps the momentum it took off with.
     */
    boolean towerMove(EntityPlayerSP p) {
        double[] drive = towerDrive(p, p.movementInput.moveForward, p.movementInput.moveStrafe);
        if (drive == null)
            return false;
        p.motionX = drive[0];
        p.motionZ = drive[1];
        p.moveEntity(p.motionX, p.motionY, p.motionZ);
        p.motionY = (p.motionY - .08) * .98;
        return true;
    }

    /** The horizontal velocity {@link #towerMove} will apply for this input, or null when vanilla physics moves. */
    private double[] towerDrive(EntityPlayerSP p, float forward, float strafe) {
        if (!module.isEnabled() || !tower.get() || !moveTower.get() || towerBase == null || towerStrafe.get() <= 0)
            return null;
        if ((forward == 0 && strafe == 0) || p.capabilities.isFlying || p.isInWater() || p.isInLava()
            || p.isOnLadder() || p.isRiding())
            return null;
        double length = Math.max(1, Math.hypot(forward, strafe));
        double speed = towerStrafe.get() / 100d;
        double f = forward * speed / length, s = strafe * speed / length;
        double yaw = Math.toRadians(p.rotationYaw), cos = Math.cos(yaw), sin = Math.sin(yaw);
        double targetX = s * cos - f * sin, targetZ = f * cos + s * sin;
        double blend = p.onGround ? 1 : towerAirSteering.get() / 100d;
        return new double[] {p.motionX + (targetX - p.motionX) * blend, p.motionZ + (targetZ - p.motionZ) * blend};
    }

    private MovingObjectPosition towerStep(Minecraft mc, BlockPos base, int slot, boolean steering) {
        EntityPlayerSP p = mc.thePlayer;
        Vec3 eyes = p.getPositionEyes(1);
        int level = base.getY() + 1;
        Vec3 heading = steering ? movementIntent(mc) : new Vec3(0, 0, 0);
        BlockPos landing = new BlockPos(p.posX + p.motionX + heading.xCoord * .2, level, p.posZ + p.motionZ + heading.zCoord * .2);
        if (lowTowerStart && p.getEntityBoundingBox().minY >= level && p.getEntityBoundingBox().minY < level+1) {
            // A full block above a bottom slab is taller than one jump. Build an adjacent step when overhanging it.
            BlockPos step = landing.down();
            if (!step.equals(base) && replaceable(mc,step)) return face(mc,step,slot,eyes);
        }
        if (p.getEntityBoundingBox().minY < level + 1) {
            // Prepare a support beside the takeoff block while the next tread is still occupied by the player.
            return steering && replaceable(mc, landing.down())
                ? search(mc, landing.down(), slot, eyes, eyes, depth.get().intValue()) : null;
        }
        return steering ? search(mc, landing, slot, eyes, eyes, depth.get().intValue())
                        : supportFace(mc, base, EnumFacing.UP, slot, eyes);
    }

    private boolean tellyTick(Minecraft mc, ActionRotation rotation, int slot) {
        EntityPlayerSP p = mc.thePlayer;
        if (p.capabilities.isFlying || p.isInWater() || p.isInLava() || p.isOnLadder() || p.isUsingItem()
            || mc.gameSettings.keyBindSneak.isKeyDown()) {
            rotation.discardPending(ActionRotation.Task.SCAFFOLD);
            cancelJump();
            return false;
        }
        if (!p.onGround) {
            if (launchSupport == null || (jumpPhase != JumpPhase.OUTBOUND && jumpPhase != JumpPhase.BUILDING)
                || p.getEntityBoundingBox().minY < launchSupport.getY() + .999) {
                rotation.discardPending(ActionRotation.Task.SCAFFOLD);
                cancelJump();
                return false;
            }
            if (jumpPhase == JumpPhase.OUTBOUND) {
                if (!readyToTurn(mc)) {
                    rotation.face(p, p.getPositionEyes(1).add(ActionRotation.direction(launchYaw, 0)),
                        turn.get().floatValue(), ActionRotation.Task.SCAFFOLD);
                    return true;
                }
                jumpPhase = JumpPhase.BUILDING;
            }
            rotation.aimPlacement(p, () -> {
                if (!module.isEnabled() || !module.using("telly") || launchSupport == null)
                    return null;
                MovingObjectPosition hit = queuedHit != null && currentBridgeTarget(mc, queuedHit)
                    ? queuedHit : tellyStep(mc, slot);
                if (hit == null) {
                    queuedHit = null;
                    queuedCell = null;
                    rotation.discardPending(ActionRotation.Task.SCAFFOLD);
                    return new Vec3(launchSupport).addVector(.5, 1, .5);
                }
                queuedHit = hit;
                queuedCell = hit.getBlockPos().offset(hit.sideHit);
                // Submit one tick early so the angle is already in the outgoing rotation packet when the
                // placement interval expires. Waiting until nextPlace re-aims every tick, which turns the
                // configured two-tick cadence into three ticks and lets a sprinting player outrun the deck.
                if (p.ticksExisted >= nextPlace - 1)
                    rotation.afterMovement(ActionRotation.Task.SCAFFOLD, hit.hitVec, turn.get().floatValue(),
                        () -> placeSynced(mc, slot, hit));
                else
                    rotation.discardPending(ActionRotation.Task.SCAFFOLD);
                return hit.hitVec;
            }, turn.get().floatValue(), ActionRotation.Task.SCAFFOLD);
            return true;
        }
        if (jumpPhase != JumpPhase.READY)
            cancelJump();
        Vec3 heading = movementIntent(mc);
        if (heading.lengthVector() < .01)
            return false;
        int y = MathHelper.floor_double(p.getEntityBoundingBox().minY + .001) - 1;
        if (Math.abs(p.getEntityBoundingBox().minY - y - 1) > .001)
            return false;
        BlockPos support = takeoffSupport(mc, y);
        if (support == null)
            return false;
        double startX = MathHelper.clamp_double(p.posX, support.getX() + .001, support.getX() + .999);
        double startZ = MathHelper.clamp_double(p.posZ, support.getZ() + .001, support.getZ() + .999);
        Vec3 lookAhead =
            new Vec3(p.posX - startX + heading.xCoord * 1.5, 0, p.posZ - startZ + heading.zCoord * 1.5);
        if (firstGap(startX, startZ, y, lookAhead, pos -> replaceable(mc, pos)) == null)
            return false;
        launchSupport = support;
        launchX = startX;
        launchZ = startZ;
        boolean side = takeoff.get().equals("side_jump");
        double x = side ? -heading.zCoord : heading.xCoord;
        double z = side ? heading.xCoord : heading.zCoord;
        float desired = (float) Math.toDegrees(Math.atan2(-x, z));
        rotation.face(p, p.getPositionEyes(1).addVector(x, 0, z), turn.get().floatValue(), ActionRotation.Task.SCAFFOLD);
        launchYaw = desired;
        boolean aligned = Math.abs(MathHelper.wrapAngleTo180_float(desired - p.rotationYaw)) < 1;
        boolean synchronizedJump = !rotation.syncEnabled() || rotation.readyForJump(p)
            || !pathActionsSync && rotation.readyForAction(p);
        boolean ready = aligned && synchronizedJump && p.ticksExisted >= nextPlace - 1;
        if (!ready) {
            readySince = -1;
            jumpPhase = JumpPhase.ALIGNING;
        } else if (jumpPhase == JumpPhase.READY) {
            readySince = Math.min(readySince, p.ticksExisted);
        } else {
            readySince = p.ticksExisted;
            jumpPhase = JumpPhase.READY;
        }
        return true;
    }

    private boolean readyToTurn(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        // These are completed physics steps. The sprint impulse can make the very first step the fastest.
        double dx = p.posX - p.lastTickPosX, dz = p.posZ - p.lastTickPosZ;
        double speed = Math.hypot(dx, dz);
        boolean peaked = outboundSamples > 0 && speed <= peakHorizontalSpeed + .0001;
        peakHorizontalSpeed = Math.max(speed, peakHorizontalSpeed);
        if (++outboundSamples < 3)
            return false;
        if (peaked && p.motionY <= 0)
            return true;

        // Under sustained air acceleration there may be no finite speed plateau. Reserve the ticks
        // needed to turn, fill the runway and land before the feet enter the deck.
        int y = launchSupport.getY();
        int remaining = ticksToDeck(p.getEntityBoundingBox().minY - y - 1, p.motionY);
        Vec3 travel = new Vec3(p.posX - launchX + dx * remaining, 0, p.posZ - launchZ + dz * remaining);
        int[] gaps = {0};
        firstGap(launchX, launchZ, y, travel, pos -> {
            if (replaceable(mc, pos))
                gaps[0]++;
            return false;
        });
        if (gaps[0] == 0)
            return false;
        float backward = (float) Math.toDegrees(Math.atan2(dx, -dz));
        float yawChange = Math.abs(MathHelper.wrapAngleTo180_float(backward - launchYaw));
        int turnTicks = (int) Math.ceil(Math.max(yawChange, 90) / turn.get());
        int actionDelay = rotationSyncTicks();
        int firstClick = Math.max(turnTicks, nextPlace - p.ticksExisted) + actionDelay;
        int buildTicks = firstClick + (gaps[0] - 1) * (delay.get().intValue() + actionDelay);
        return remaining <= buildTicks + 2;
    }

    private int rotationSyncTicks() {
        Features features = Features.current();
        return features != null && features.viewRotation.syncEnabled() ? 1 : 0;
    }

    static int ticksToDeck(double height, double motionY) {
        int ticks = 0;
        while (height > 0 && ticks < 64) {
            height += motionY;
            motionY = (motionY - .08) * .98;
            ticks++;
        }
        return ticks;
    }

    private static BlockPos takeoffSupport(Minecraft mc, int y) {
        EntityPlayerSP p = mc.thePlayer;
        AxisAlignedBB feet = p.getEntityBoundingBox();
        BlockPos best = null;
        double bestArea = 0;
        AxisAlignedBB sole = new AxisAlignedBB(feet.minX,feet.minY-.002,feet.minZ,feet.maxX,feet.minY+.002,feet.maxZ);
        for (int x = MathHelper.floor_double(feet.minX); x <= MathHelper.floor_double(feet.maxX);
            x++) {
            for (int z = MathHelper.floor_double(feet.minZ);
                z <= MathHelper.floor_double(feet.maxZ); z++) {
                BlockPos pos = new BlockPos(x, y, z);
                net.minecraft.block.state.IBlockState state = mc.theWorld.getBlockState(pos);
                java.util.List<AxisAlignedBB> shapes = new java.util.ArrayList<>();
                state.getBlock().addCollisionBoxesToList(mc.theWorld,pos,state,sole,shapes,p);
                for (AxisAlignedBB shape : shapes) {
                    if (Math.abs(feet.minY-shape.maxY)>.002) continue;
                    double overlapX = Math.min(feet.maxX,shape.maxX)-Math.max(feet.minX,shape.minX);
                    double overlapZ = Math.min(feet.maxZ,shape.maxZ)-Math.max(feet.minZ,shape.minZ);
                    double area = Math.max(0,overlapX)*Math.max(0,overlapZ);
                    if (area>bestArea) {bestArea=area; best=pos;}
                }
            }
        }
        return best;
    }

    private MovingObjectPosition tellyStep(Minecraft mc, int slot) {
        EntityPlayerSP p = mc.thePlayer;
        int y = launchSupport.getY();
        if (p.getEntityBoundingBox().minY < y + .999)
            return null;
        // While descending, the next two cells along the actual travel vector must both be solid. Tracing only from
        // the launch point can return a historical gap after the player has already moved past it.
        double dirX = p.motionX, dirZ = p.motionZ;
        double length = Math.hypot(dirX, dirZ);
        if (length > .001) {
            dirX /= length;
            dirZ /= length;
        } else {
            Vec3 intent = movementIntent(mc);
            dirX = intent.xCoord;
            dirZ = intent.zCoord;
        }
        // Fill the cell under the player before looking one cell ahead. Once the player has crossed an
        // edge, the current cell is already empty even though the next cell may also be a valid target.
        // Skipping the current cell makes the bridge lose its connection to the player's feet.
        BlockPos under = new BlockPos(MathHelper.floor_double(p.posX), y, MathHelper.floor_double(p.posZ));
        BlockPos near = new BlockPos(p.posX + dirX, y, p.posZ + dirZ);
        BlockPos far = new BlockPos(p.posX + dirX * 2, y, p.posZ + dirZ * 2);
        BlockPos missing = replaceable(mc, under) ? under : null;
        if (missing == null) {
            missing = replaceable(mc, near) ? near : null;
            if (missing == null && replaceable(mc, far))
                missing = far;
        }
        if (missing == null) {
            // Trace the runway in travel order. Banked turns use the actual displacement from the launch surface.
            Vec3 travel = new Vec3(p.posX - launchX, 0, p.posZ - launchZ);
            missing = firstGap(launchX, launchZ, y, travel, pos -> replaceable(mc, pos));
        }
        if (missing == null || !usable(p.inventory.getStackInSlot(slot)))
            return null;
        Vec3 eyes = p.getPositionEyes(1);
        return search(mc, missing, slot, eyes, eyes, depth.get().intValue());
    }

    private static boolean currentBridgeTarget(Minecraft mc, MovingObjectPosition hit) {
        return replaceable(mc, hit.getBlockPos().offset(hit.sideHit));
    }

    private static Vec3 movementIntent(Minecraft mc) {
        int forward = (mc.gameSettings.keyBindForward.isKeyDown() ? 1 : 0)
            - (mc.gameSettings.keyBindBack.isKeyDown() ? 1 : 0);
        int left =
            (mc.gameSettings.keyBindLeft.isKeyDown() ? 1 : 0) - (mc.gameSettings.keyBindRight.isKeyDown() ? 1 : 0);
        double yaw = Math.toRadians(mc.getHanabi().features().actions.movementYaw(mc, mc.thePlayer));
        return new Vec3(
            left * Math.cos(yaw) - forward * Math.sin(yaw), 0, left * Math.sin(yaw) + forward * Math.cos(yaw))
            .normalize();
    }

    private void place(Minecraft mc, int slot, MovingObjectPosition expected) {
        EntityPlayerSP p = mc.thePlayer;
        if (!module.isEnabled() || p.isUsingItem() || !usable(p.inventory.getStackInSlot(slot)))
            return;
        double reach = mc.playerController.getBlockReachDistance();
        Vec3 eyes = p.getPositionEyes(1);
        MovingObjectPosition actual = p.rayTrace(reach, 1);
        if (!sameFace(actual, expected)) {
            // With rotation sync the click runs one movement after the angle was sent. A walking player has moved
            // on since then, so the local ray misses a face the server still sees from the sent position.
            Vec3 sent = mc.getHanabi().features().viewRotation.sentEyes(p);
            if (sent == null)
                return;
            Vec3 look = p.getLook(1);
            eyes = sent;
            actual = mc.theWorld.rayTraceBlocks(
                eyes, eyes.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach), false, false, true);
            if (!sameFace(actual, expected))
                return;
        }
        if (!canPlace(mc, actual.getBlockPos(), actual.sideHit, slot)
            || ActionRaycast.firstEntity(p, eyes, actual.hitVec) != null)
            return;
        performPlace(mc, slot, actual);
    }

    private static boolean sameFace(MovingObjectPosition actual, MovingObjectPosition expected) {
        return actual != null && actual.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
            && expected.getBlockPos().equals(actual.getBlockPos()) && actual.sideHit == expected.sideHit;
    }

    /**
     * The synchronized action runs one tick after the angle was sent. The player may have fallen far enough that
     * the local camera no longer intersects the face used to build the angle; the server still has the angle and
     * block position that were sent a tick earlier, so execute that face after validating that it is still legal.
     */
    private void placeSynced(Minecraft mc, int slot, MovingObjectPosition target) {
        EntityPlayerSP p = mc.thePlayer;
        if (!module.isEnabled() || p.isUsingItem() || !usable(p.inventory.getStackInSlot(slot)) || target == null
            || !canPlace(mc, target.getBlockPos(), target.sideHit, slot))
            return;
        performPlace(mc, slot, target);
    }

    private void performPlace(Minecraft mc, int slot, MovingObjectPosition actual) {
        EntityPlayerSP p = mc.thePlayer;
        // The server refuses a block that would overlap the player at the position it last received. A rising
        // tower clears the tread locally one movement before the server sees it, so wait instead of leaving a ghost.
        Vec3 sent = mc.getHanabi().features().viewRotation.sentPosition(p);
        if (sent != null) {
            BlockPos placed = actual.getBlockPos().offset(actual.sideHit);
            AxisAlignedBB body = p.getEntityBoundingBox().offset(
                sent.xCoord - p.posX, sent.yCoord - p.getEntityBoundingBox().minY, sent.zCoord - p.posZ);
            if (body.intersectsWith(new AxisAlignedBB(placed, placed.add(1, 1, 1))))
                return;
        }
        int original = p.inventory.currentItem;
        if (slot != original && restoreSlot < 0)
            restoreSlot = original;
        materialSlot = slot;
        ItemStack material = p.inventory.getStackInSlot(slot);
        if (material != null)
            material = material.copy();
        if (BuildingActions.useFace(mc, slot, actual, true)) {
            lastPlacement = p.ticksExisted;
            nextPlace = lastPlacement + delay.get().intValue();
            if (flagRecord.get()) {
                mc.getHanabi().features().recordPlacement(mc, actual.getBlockPos().offset(actual.sideHit),
                    actual.getBlockPos(), actual.sideHit, material);
            }
        }
    }

    private BlockPos bridgeFeet(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        int floor = MathHelper.floor_double(p.getEntityBoundingBox().minY + .001) - 1;
        if (!p.onGround && lastGroundFloor != Integer.MIN_VALUE && !p.capabilities.isFlying
            && (floor == lastGroundFloor + 1
                || (floor == lastGroundFloor - 1 && p.getEntityBoundingBox().minY > lastGroundFloor)))
            floor = lastGroundFloor;
        if (!keepLevel.get() || bridgeLevel == Integer.MIN_VALUE || floor < bridgeLevel
            || (p.onGround && !mc.theWorld.isAirBlock(new BlockPos(p.posX, floor, p.posZ))))
            bridgeLevel = floor;
        return new BlockPos(p.posX, bridgeLevel, p.posZ);
    }

    private MovingObjectPosition nextStep(Minecraft mc, int slot, boolean preview) {
        EntityPlayerSP p = mc.thePlayer;
        Vec3 eyes = p.getPositionEyes(1);
        double dx = p.posX - p.lastTickPosX, dz = p.posZ - p.lastTickPosZ;
        Vec3 heading = movementIntent(mc);
        double intentX = heading.xCoord, intentZ = heading.zCoord;
        double input = heading.lengthVector();
        // Actual travel includes ground friction and edge clipping. At a standstill the keys still give a
        // direction.
        double speed = Math.hypot(dx, dz);
        if (speed < .01 || speed > mc.playerController.getBlockReachDistance()) {
            dx = intentX * p.getAIMoveSpeed();
            dz = intentZ * p.getAIMoveSpeed();
        }
        BlockPos feet = bridgeFeet(mc);
        if (p.getEntityBoundingBox().minY < feet.getY() + 1 - .001)
            return null;
        Vec3 nextEyes = preview ? eyes.addVector(dx, 0, dz) : eyes;
        if (needsFloor(mc, feet, p.posX, p.posZ))
            return search(mc, feet, slot, eyes, nextEyes, depth.get().intValue());
        if (module.using("underfoot")) {
            // Start turning before crossing the edge. The post-move pass still requires a gap underfoot.
            BlockPos landing = new BlockPos(p.posX + dx, feet.getY(), p.posZ + dz);
            return preview && !landing.equals(feet) && needsFloor(mc, landing, p.posX + dx, p.posZ + dz)
                ? search(mc, landing, slot, eyes, nextEyes, depth.get().intValue()) : null;
        }
        if (module.using("wide_bridge"))
            return wideStep(mc, feet, slot, eyes, lookAhead(true, dx, dz, intentX, intentZ, 1));
        boolean fixedDistance = module.using("extend");
        if (!fixedDistance && input > 0 && speed >= .01 && dx * intentX + dz * intentZ <= 0)
            return null;
        Vec3 ahead = lookAhead(fixedDistance, dx, dz, intentX, intentZ, fixedDistance ? extend.get() : lead.get());
        BlockPos gap = firstGap(
            p.posX, p.posZ, feet.getY(), ahead, pos -> needsFloor(mc, pos, pos.getX() + .5, pos.getZ() + .5));
        if (gap == null)
            return null;
        // Allow helper blocks for the imminent step. Distant gaps can wait for a direct face.
        boolean approaching = gap.equals(new BlockPos(p.posX + dx, feet.getY(), p.posZ + dz));
        return search(mc, gap, slot, eyes, nextEyes, approaching ? depth.get().intValue() : 1);
    }

    private MovingObjectPosition wideStep(Minecraft mc, BlockPos feet, int slot, Vec3 eyes, Vec3 ahead) {
        EntityPlayerSP player = mc.thePlayer;
        BlockPos gap = firstGap(player.posX, player.posZ, feet.getY(), ahead, pos -> replaceable(mc, pos));
        if (gap != null) {
            MovingObjectPosition center = search(mc, gap, slot, eyes, eyes, depth.get().intValue());
            if (center != null) return center;
        }
        EnumFacing forward = ahead.lengthVector() < .001
            ? EnumFacing.fromAngle(mc.getHanabi().features().display.yaw(player.rotationYaw))
            : EnumFacing.getFacingFromVector((float)ahead.xCoord, 0, (float)ahead.zCoord);
        EnumFacing side = forward.rotateY();
        // A shoulder face often becomes visible only after passing it. Finish the previous row as well.
        for (int row = 0; row <= 1; row++) {
            BlockPos center = feet.offset(forward, -row);
            for (int distance = 1; distance <= halfWidth.get().intValue(); distance++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    BlockPos shoulder = center.offset(side, sign * distance);
                    MovingObjectPosition placement = face(mc, shoulder, slot, eyes);
                    if (placement != null) return placement;
                }
            }
        }
        return null;
    }

    private static boolean needsFloor(Minecraft mc, BlockPos pos, double x, double z) {
        if (!replaceable(mc, pos))
            return false;
        double feet = mc.thePlayer.getEntityBoundingBox().minY;
        if (!mc.thePlayer.onGround || feet <= pos.getY() + 1.001 || feet >= pos.getY() + 2)
            return true;
        // A slab, stair or other partial collision shape may already carry the player above this empty cell.
        AxisAlignedBB probe = new AxisAlignedBB(x - .001, feet - .002, z - .001, x + .001, feet + .002, z + .001);
        for (AxisAlignedBB box : mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, probe))
            if (Math.abs(box.maxY - feet) < .002)
                return false;
        return true;
    }

    static Vec3 lookAhead(
        boolean fixedDistance, double dx, double dz, double intentX, double intentZ, double amount) {
        if (!fixedDistance)
            return new Vec3(dx * amount, 0, dz * amount);
        if (intentX != 0 || intentZ != 0) {
            dx = intentX;
            dz = intentZ;
        }
        double length = Math.hypot(dx, dz);
        if (length < .001)
            return new Vec3(0, 0, 0);
        return new Vec3(dx * amount / length, 0, dz * amount / length);
    }

    static BlockPos firstGap(double startX, double startZ, int y, Vec3 ahead, Predicate<BlockPos> open) {
        double dx = ahead.xCoord, dz = ahead.zCoord;
        // Visit every grid cell crossed by the segment, including narrow diagonal crossings.
        int x = MathHelper.floor_double(startX), z = MathHelper.floor_double(startZ);
        int stepX = Double.compare(dx, 0), stepZ = Double.compare(dz, 0);
        double crossX = dx == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? x + 1 : x) - startX) / dx;
        double crossZ = dz == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? z + 1 : z) - startZ) / dz;
        while (Math.min(crossX, crossZ) <= 1) {
            double cross = Math.min(crossX, crossZ);
            if (crossX == cross) {
                x += stepX;
                crossX += Math.abs(1 / dx);
            }
            if (crossZ == cross) {
                z += stepZ;
                crossZ += Math.abs(1 / dz);
            }
            BlockPos goal = new BlockPos(x, y, z);
            if (open.test(goal))
                return goal;
        }
        return null;
    }

    /**
     * Reverse breadth-first search. Each frontier contains cells that can lead back to the goal in the same
     * number of clicks.
     */
    private MovingObjectPosition search(
        Minecraft mc, BlockPos goal, int slot, Vec3 eyes, Vec3 nextEyes, int limit) {
        if (!openCell(mc, goal, eyes))
            return null;
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        HashSet<BlockPos> seen = new HashSet<>();
        queue.add(goal);
        seen.add(goal);
        for (int clicks = 1; clicks <= limit && !queue.isEmpty(); clicks++) {
            MovingObjectPosition nearest = null;
            double nearestDistance = Double.POSITIVE_INFINITY;
            for (BlockPos cell : queue) {
                MovingObjectPosition hit = face(mc, cell, slot, eyes);
                if (hit == null && eyes.squareDistanceTo(nextEyes) > .0001)
                    hit = face(mc, cell, slot, nextEyes);
                if (hit == null)
                    continue;
                double distance = eyes.squareDistanceTo(hit.hitVec);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = hit;
                }
            }
            if (nearest != null || clicks == limit)
                return nearest;
            int layer = queue.size();
            for (int i = 0; i < layer; i++) {
                BlockPos cell = queue.remove();
                for (EnumFacing face : ROUTE_FACES) {
                    BlockPos from = cell.offset(face.getOpposite());
                    if (seen.contains(from) || !openCell(mc, from, eyes))
                        continue;
                    if (!futureFaceVisible(mc, from, face, eyes))
                        continue;
                    seen.add(from);
                    queue.add(from);
                }
            }
        }
        return null;
    }

    private static boolean futureFaceVisible(Minecraft mc, BlockPos from, EnumFacing face, Vec3 eyes) {
        AxisAlignedBB bounds = new AxisAlignedBB(from, from.add(1, 1, 1));
        return visibleFace(mc, from, face, bounds, eyes, false) != null;
    }

    private static final EnumFacing[] ROUTE_FACES = {
        EnumFacing.WEST, EnumFacing.EAST, EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.UP};

    private static boolean replaceable(Minecraft mc, BlockPos pos) {
        return pos.getY() >= 0 && pos.getY() < mc.theWorld.getHeight() && mc.theWorld.isBlockLoaded(pos)
            && mc.theWorld.getWorldBorder().contains(pos)
            && mc.theWorld.getBlockState(pos).getBlock().isReplaceable(mc.theWorld, pos);
    }

    private static boolean openCell(Minecraft mc, BlockPos pos, Vec3 eyes) {
        if (!replaceable(mc, pos))
            return false;
        AxisAlignedBB cell = new AxisAlignedBB(pos, pos.add(1, 1, 1));
        double x = MathHelper.clamp_double(eyes.xCoord, cell.minX, cell.maxX);
        double y = MathHelper.clamp_double(eyes.yCoord, cell.minY, cell.maxY);
        double z = MathHelper.clamp_double(eyes.zCoord, cell.minZ, cell.maxZ);
        double reach = mc.playerController.getBlockReachDistance();
        return eyes.squareDistanceTo(new Vec3(x, y, z)) <= reach * reach
            && mc.theWorld.checkNoEntityCollision(cell);
    }

    private int selectSlot(EntityPlayerSP p) {
        int current = p.inventory.currentItem;
        if (selection.get().equals("held_slot"))
            return usable(p.getHeldItem()) ? current : -1;
        int best = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (!usable(stack))
                continue;
            if (selection.get().equals("first_slot"))
                return i;
            if (best < 0 || stack.stackSize > p.inventory.getStackInSlot(best).stackSize
                || (i == current && stack.stackSize == p.inventory.getStackInSlot(best).stackSize))
                best = i;
        }
        return best;
    }

    private boolean usable(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0 || !(stack.getItem() instanceof ItemBlock))
            return false;
        Block block = ((ItemBlock) stack.getItem()).getBlock();
        return block.isFullCube() && !(block instanceof BlockFalling) && !(block instanceof BlockContainer)
            && (!filter.get() || module.items.get().contains(ItemSetting.key(stack)));
    }

    private static boolean canPlace(Minecraft mc, BlockPos support, EnumFacing side, int slot) {
        BlockPos pos = support.offset(side);
        if (pos.getY() < 0 || pos.getY() >= mc.theWorld.getHeight() || !mc.theWorld.getWorldBorder().contains(pos)
            || !mc.theWorld.getBlockState(pos).getBlock().isReplaceable(mc.theWorld, pos))
            return false;
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        return stack != null && stack.getItem() instanceof ItemBlock
            && mc.thePlayer.canPlayerEdit(pos, side, stack)
            && ((ItemBlock) stack.getItem()).canPlaceBlockOnSide(mc.theWorld, support, side, mc.thePlayer, stack);
    }

    private static MovingObjectPosition face(Minecraft mc, BlockPos pos, int slot, Vec3 eyes) {
        if (!mc.theWorld.getBlockState(pos).getBlock().isReplaceable(mc.theWorld, pos))
            return null;
        MovingObjectPosition best = null;
        for (EnumFacing side : EnumFacing.values()) {
            BlockPos support = pos.offset(side.getOpposite());
            MovingObjectPosition hit = supportFace(mc, support, side, slot, eyes);
            if (hit != null
                && (best == null || eyes.squareDistanceTo(hit.hitVec) < eyes.squareDistanceTo(best.hitVec)))
                best = hit;
        }
        return best;
    }

    private static MovingObjectPosition supportFace(
        Minecraft mc, BlockPos support, EnumFacing side, int slot, Vec3 eyes) {
        Block block = mc.theWorld.getBlockState(support).getBlock();
        if (!block.getMaterial().isSolid() || block.isReplaceable(mc.theWorld, support)
            || block instanceof BlockContainer || block instanceof BlockWorkbench || block instanceof BlockDoor
            || block instanceof BlockTrapDoor || block instanceof BlockFenceGate || block instanceof BlockBed
            || !canPlace(mc, support, side, slot))
            return null;
        block.setBlockBoundsBasedOnState(mc.theWorld, support);
        AxisAlignedBB b = block.getSelectedBoundingBox(mc.theWorld, support);
        if (b == null) return null;
        MovingObjectPosition outer = visibleFace(mc, support, side, b, eyes, true);
        if (outer != null || block.isFullCube()) return outer;
        // A stair tread or the inner side of a fence can be visible inside the selection box.
        java.util.List<AxisAlignedBB> parts = new java.util.ArrayList<>();
        block.addCollisionBoxesToList(mc.theWorld, support, mc.theWorld.getBlockState(support),
            new AxisAlignedBB(support, support.add(1, 2, 1)), parts, mc.thePlayer);
        for (AxisAlignedBB part : parts) {
            MovingObjectPosition hit = visibleFace(mc, support, side, part, eyes, true);
            if (hit != null) return hit;
        }
        return null;
    }

    private static final double[] FACE_SAMPLES = {.5, .06, .94};

    static MovingObjectPosition visibleFace(
        Minecraft mc, BlockPos support, EnumFacing face, AxisAlignedBB b, Vec3 eyes, boolean existing) {
        int nx = face.getFrontOffsetX(), ny = face.getFrontOffsetY(), nz = face.getFrontOffsetZ();
        if ((nx != 0 && nx * (eyes.xCoord - (nx > 0 ? b.maxX : b.minX)) <= 0)
            || (ny != 0 && ny * (eyes.yCoord - (ny > 0 ? b.maxY : b.minY)) <= 0)
            || (nz != 0 && nz * (eyes.zCoord - (nz > 0 ? b.maxZ : b.minZ)) <= 0))
            return null;
        // Try the nearest interior point first. If it is obstructed, also test the face's center, edges and
        // corners.
        double reach = mc.playerController.getBlockReachDistance();
        MovingObjectPosition best = null;
        double closest = reach * reach;
        for (int i = -1; i < FACE_SAMPLES.length * FACE_SAMPLES.length; i++) {
            double u = i < 0 ? -1 : FACE_SAMPLES[i / FACE_SAMPLES.length];
            double v = i < 0 ? -1 : FACE_SAMPLES[i % FACE_SAMPLES.length];
            Vec3 point = new Vec3(axis(nx, eyes.xCoord, b.minX, b.maxX, u),
                axis(ny, eyes.yCoord, b.minY, b.maxY, nx != 0 ? u : v), axis(nz, eyes.zCoord, b.minZ, b.maxZ, v));
            // Vanilla intersects each block after advancing the ray to the cell boundary. Cast through
            // the face, so its intersection remains numerically stable even at grazing angles.
            Vec3 segment = point.subtract(eyes);
            double length = segment.lengthVector();
            if (length <= 0 || length > reach)
                continue;
            Vec3 end = existing ? eyes.addVector(segment.xCoord * reach / length, segment.yCoord * reach / length,
                                      segment.zCoord * reach / length)
                                : point;
            MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(eyes, end, false, true, false);
            if (existing) {
                if (hit == null || hit.sideHit != face || !support.equals(hit.getBlockPos()))
                    continue;
            } else {
                if (hit != null)
                    continue;
                hit = new MovingObjectPosition(point, face, support);
            }
            double d = eyes.squareDistanceTo(hit.hitVec);
            if (d <= closest && ActionRaycast.firstEntity(mc.thePlayer, eyes, hit.hitVec) == null) {
                if (i < 0 || !existing)
                    return hit;
                closest = d;
                best = hit;
            }
        }
        return best;
    }

    private static double axis(int normal, double eye, double min, double max, double fraction) {
        double size = max - min;
        if (normal != 0)
            return normal > 0 ? max : min;
        if (fraction < 0)
            return MathHelper.clamp_double(eye, min + size * .06, max - size * .06);
        return min + size * fraction;
    }
}
