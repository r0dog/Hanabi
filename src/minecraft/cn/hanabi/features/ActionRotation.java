package cn.hanabi.features;

import cn.hanabi.module.Setting;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

/** Keeps the mouse-controlled view independent of the local character's action direction. */
public final class ActionRotation {
    /** Rotation requests ordered by precedence; the highest task submitted each tick steers the body. */
    public enum Task { SPEED, AIM, CHEST, SUPPLY, KILLAURA, SCAFFOLD, MOVE_TOWER, NOFALL }

    private EntityPlayerSP owner;
    private float yaw, pitch;
    private boolean claimed, aiming, facingPlacement, keepFacing;
    private boolean requestedClaim, requestedAim, requestedFacing;
    private Task currentTask;
    private final Map<Task, Runnable> pending = new LinkedHashMap<>();
    private boolean pendingDeferred;
    private Setting.Option syncBeforeAction;
    private final PacketState packets = new PacketState();
    private Supplier<Vec3> placementAim;
    private float placementTurn;
    private final java.util.EnumMap<Task, cn.hanabi.module.Setting.Mode> curves = new java.util.EnumMap<>(Task.class);

    void configure(Feature feature, Task... tasks) {
        boolean wasInstant = tasks[0] == Task.SPEED || tasks[0] == Task.NOFALL || tasks[0] == Task.SUPPLY;
        cn.hanabi.module.Setting.Mode mode = feature.choice("turn_curve", wasInstant ? "instant_turn" : "linear_turn", "linear_turn", "instant_turn", "bezier_turn", "random_turn");
        if (tasks[0] == Task.SCAFFOLD) feature.groupSettings("placement", mode);
        for (Task task : tasks) curves.put(task, mode);
    }

    void syncWith(Setting.Option option) {
        syncBeforeAction = option;
    }

    void beginPlan() {
        claimed = aiming = keepFacing = false;
        currentTask = null;
        requestedClaim = requestedAim = requestedFacing = false;
    }

    void beginTick() {
        if (!syncActions())
            pending.clear();
        placementAim = null;
    }
    void endTick() {
        if (!claimed && !aiming && !keepFacing)
            release();
    }

    /** The pending interaction was not executed; keep its rotation claim alive while the angle catches up. */
    void retainPendingClaim() {
        if (pending.isEmpty())
            return;
        claimed |= requestedClaim;
        aiming |= requestedAim;
        if (requestedFacing) {
            facingPlacement = true;
            keepFacing = true;
        }
    }
    /** A task did not submit work this tick; drop a stale callback left by an earlier synchronization wait. */
    void discardPending(Task task) {
        pending.remove(task);
        if (pending.isEmpty())
            clearPending();
    }
    boolean handlingAction() {
        return claimed;
    }

    public boolean active() {
        return owner != null;
    }
    public float yaw(float fallback) {
        return active() ? yaw : fallback;
    }
    public float pitch(float fallback) {
        return active() ? pitch : fallback;
    }

    boolean mouse(float dx, float dy) {
        if (!active())
            return false;
        yaw += dx * .15f;
        pitch = MathHelper.clamp_float(pitch - dy * .15f, -90f, 90f);
        return true;
    }

    void faceMovement(EntityPlayerSP player, float viewYaw, float viewPitch) {
        if (!accepts(Task.SPEED))
            return;
        attach(player);
        adopt(Task.SPEED);
        aiming = true;
        facingPlacement = false;
        turnAngles(player, viewYaw + 45, viewPitch, 18);
    }

    private boolean accepts(Task task) {
        return currentTask == null || task.ordinal() >= currentTask.ordinal();
    }

    private void adopt(Task task) {
        if (currentTask == null || task.ordinal() > currentTask.ordinal())
            currentTask = task;
    }

    /** Rewrites the stored view without claiming; used by free look to keep the camera and movement in sync. */
    void setView(float yaw, float pitch) {
        if (owner == null)
            return;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    private void attach(EntityPlayerSP player) {
        if (owner != player) {
            release();
            owner = player;
            yaw = player.rotationYaw;
            pitch = player.rotationPitch;
            packets.reset();
        }
    }

    private void claim(EntityPlayerSP player) {
        attach(player);
        claimed = true;
        requestedClaim = true;
    }

    void face(EntityPlayerSP player, Vec3 point, float step, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        claim(player);
        requestedFacing = true;
        facingPlacement = false;
        turnTowards(player, point, step);
    }

    /**
     * Keeps the body turned toward the target without claiming an interaction. Unlike {@link #face}, this does not
     * suppress building or inventory actions; it only keeps the view independent so movement follows the mouse.
     */
    void aimAt(EntityPlayerSP player, Vec3 point, float step, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        attach(player);
        aiming = true;
        requestedAim = true;
        facingPlacement = false;
        turnTowards(player, point, step);
    }

    /** Forces a pitch while a higher-priority action (water bucket) needs it; released with {@link #release()}. */
    void holdPitch(EntityPlayerSP player, float pitch, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        attach(player);
        claimed = true;
        requestedClaim = true;
        turnAngles(player, player.rotationYaw, pitch, 45);
    }

    private void turnTowards(EntityPlayerSP player, Vec3 point, float step) {
        Vec3 d = point.subtract(player.getPositionEyes(1));
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-d.xCoord, d.zCoord));
        float desiredPitch = (float) -Math.toDegrees(Math.atan2(d.yCoord, Math.hypot(d.xCoord, d.zCoord)));
        turnAngles(player, desiredYaw, desiredPitch, step);
    }

    private void turnAngles(EntityPlayerSP player, float desiredYaw, float desiredPitch, float step) {
        float dy = MathHelper.wrapAngleTo180_float(desiredYaw - player.rotationYaw);
        float dp = desiredPitch - player.rotationPitch;
        cn.hanabi.module.Setting.Mode curve = currentTask == null ? null : curves.get(currentTask);
        String mode = curve == null && (currentTask == Task.SPEED || currentTask == Task.NOFALL || currentTask == Task.SUPPLY)
            ? "instant_turn" : curve == null ? "linear_turn" : curve.get();
        if (mode.equals("instant_turn")) {
            player.rotationYaw += dy;
            player.rotationPitch = desiredPitch;
            return;
        }
        if (mode.equals("bezier_turn")) {
            // Cubic Bezier speed envelope: slow near the target and keep the configured ceiling.
            float distance = Math.max(Math.abs(dy), Math.abs(dp));
            if (distance == 0) return;
            float t = Math.min(1, distance / 90f);
            float budget = step * (.2f + .8f * t * (3 - 3*t + t*t));
            float fraction = Math.min(1, budget / distance);
            player.rotationYaw += dy * fraction;
            player.rotationPitch += dp * fraction;
            return;
        }
        if (mode.equals("random_turn")) step *= .65f + player.getRNG().nextFloat() * .35f;
        player.rotationYaw += MathHelper.clamp_float(dy, -step, step);
        player.rotationPitch += MathHelper.clamp_float(dp, -step, step);
    }

    void aimPlacement(EntityPlayerSP player, Supplier<Vec3> point, float step, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        claim(player);
        requestedFacing = true;
        facingPlacement = true;
        placementAim = point;
        placementTurn = step;
    }

    /**
     * Physics has resolved edge clipping and movement. Aim the placement and run the queued interaction here so the
     * interaction precedes the movement packet. With rotation synchronization enabled, an interaction waits until the
     * previous walking update has sent the current angle.
     */
    public void beforeWalkingUpdate(EntityPlayerSP player) {
        if (player != owner) {
            placementAim = null;
            pending.clear();
            clearPending();
            return;
        }
        Supplier<Vec3> aim = placementAim;
        placementAim = null;
        if (aim != null) {
            Vec3 point = aim.get();
            if (point != null)
                turnTowards(player, point, placementTurn);
        }
        if (!pending.isEmpty()) {
            boolean ready = !pendingDeferred || rotationReady(player);
            if (ready) {
                List<Runnable> actions = new ArrayList<>(pending.values());
                pending.clear();
                clearPending();
                if (player.isEntityAlive())
                    for (Runnable action : actions)
                        action.run();
            }
        }
        if (!pending.isEmpty() && syncActions() && packets.rotationBlocked())
            pending.clear();
    }

    /** Records a movement packet only after the outgoing-packet pipeline has accepted it. */
    public void onPacketSent(Packet<?> packet) {
        if (owner != null && packet instanceof C03PacketPlayer)
            packets.observe((C03PacketPlayer) packet, owner.ticksExisted);
    }

    void keepPlacementFacing() {
        keepFacing = facingPlacement && owner != null;
    }

    /**
     * Queues the interaction; it runs from {@link #beforeWalkingUpdate} before the current movement packet.
     * Each producer owns one slot, so a callback that is still waiting for rotation synchronization is replaced by
     * the producer's latest attempt instead of accumulating one runnable per tick.
     */
    void afterMovement(Task task, Runnable interaction) {
        pending.put(task, interaction);
        pendingDeferred = syncActions();
    }

    private boolean syncActions() {
        return syncBeforeAction != null && syncBeforeAction.get();
    }

    boolean syncEnabled() {
        return syncActions();
    }

    private boolean rotationReady(EntityPlayerSP player) {
        return !syncActions() || readyForAction(player);
    }

    /** True when a sent movement packet carried the angle currently used by the local player. */
    boolean readyForAction(EntityPlayerSP player) {
        return !syncActions() || player == owner
            && packets.rotationReady(player.ticksExisted, player.rotationYaw, player.rotationPitch);
    }

    /** A jump additionally needs the previous movement packet to report the current ground state. */
    boolean readyForJump(EntityPlayerSP player) {
        return !syncActions() || readyForAction(player)
            && packets.jumpReady(player.ticksExisted, player.rotationYaw, player.rotationPitch, player.onGround);
    }

    static boolean sameRotation(float sentYaw, float sentPitch, float currentYaw, float currentPitch) {
        return Math.abs(MathHelper.wrapAngleTo180_float(sentYaw - currentYaw)) <= 1f
            && Math.abs(sentPitch - currentPitch) <= 1f;
    }

    public void release() {
        placementAim = null;
        pending.clear();
        clearPending();
        packets.reset();
        if (owner == null)
            return;
        owner.rotationYaw = owner.prevRotationYaw = yaw;
        owner.rotationPitch = owner.prevRotationPitch = pitch;
        owner = null;
        claimed = aiming = facingPlacement = keepFacing = false;
    }

    private void clearPending() {
        pendingDeferred = false;
    }

    /**
     * Server-visible movement-packet state. A cancelled packet never reaches this object, and a rotation is usable
     * only from the tick after the packet carrying it was actually sent.
     */
    static final class PacketState {
        private boolean hasRotation;
        private boolean rotationBlocked;
        private float yaw, pitch;
        private int rotationTick = -1;
        private int movementTick = -1;
        private boolean movementOnGround;

        void observe(C03PacketPlayer packet, int tick) {
            movementTick = tick;
            movementOnGround = packet.isOnGround();
            if (!packet.getRotating())
                return;
            yaw = packet.getYaw();
            pitch = packet.getPitch();
            rotationTick = tick;
            hasRotation = true;
        }

        boolean rotationReady(int tick, float currentYaw, float currentPitch) {
            return hasRotation && rotationTick < tick && sameRotation(yaw, pitch, currentYaw, currentPitch);
        }

        /** The angle changed locally but no rotation-bearing movement packet could leave this tick. */
        void block() {
            rotationBlocked = true;
        }

        boolean rotationBlocked() {
            return rotationBlocked;
        }

        int rotationTick() {
            return rotationTick;
        }

        boolean jumpReady(int tick, float currentYaw, float currentPitch, boolean onGround) {
            return rotationReady(tick, currentYaw, currentPitch)
                && movementTick == tick - 1 && movementOnGround == onGround;
        }

        void reset() {
            hasRotation = false;
            rotationBlocked = false;
            yaw = pitch = 0;
            rotationTick = movementTick = -1;
            movementOnGround = false;
        }
    }

    public static Vec3 direction(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }
}
