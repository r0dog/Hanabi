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
    private final Map<Task, DeferredAction> pending = new LinkedHashMap<>();
    private final Map<Task, Runnable> immediate = new LinkedHashMap<>();
    private final Map<Task, Runnable> sentChecked = new LinkedHashMap<>();
    private boolean pendingDeferred;
    /** Between {@link #beginPlan} ({@code afterInput}) and the next {@link #beforeWalkingUpdate}. */
    private boolean planning;
    private Setting.Option syncBeforeAction;
    private final PacketState packets = new PacketState();
    private EntityPlayerSP packetPlayer;
    private Supplier<Vec3> placementAim;
    private Task placementTask;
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
        planning = true;
        claimed = aiming = keepFacing = false;
        currentTask = null;
        requestedClaim = requestedAim = requestedFacing = false;
    }

    void beginTick() {
        immediate.clear();
        sentChecked.clear();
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
    void discardPending(Task... tasks) {
        for (Task task : tasks) {
            pending.remove(task);
            sentChecked.remove(task);
        }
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
        if (currentTask == null || task.ordinal() > currentTask.ordinal()) {
            currentTask = task;
            discardLowerPriorityPending(task);
        }
    }

    private void discardLowerPriorityPending(Task task) {
        int priority = task.ordinal();
        sentChecked.keySet().removeIf(queued -> queued.ordinal() < priority);
        if (pending.isEmpty())
            return;
        pending.keySet().removeIf(queued -> queued.ordinal() < priority);
        if (pending.isEmpty())
            clearPending();
    }

    /**
     * A queued interaction that has aligned its view owns the body angle until it has run. {@link #face} and
     * {@link #aimAt} turn immediately during planning, before {@link #beforeWalkingUpdate} executes the queue, so
     * any turn here would move the angle away from the one that was sent and keep the action waiting forever.
     * Unaligned callbacks may still steer, so a moving target can be reached before the one-tick wait starts.
     */
    private boolean holdsRotationFor(Task task) {
        if (!pendingDeferred || pending.isEmpty())
            return false;
        for (Map.Entry<Task, DeferredAction> entry : pending.entrySet())
            if (entry.getValue().deferred && entry.getValue().aligned && entry.getKey().ordinal() >= task.ordinal())
                return true;
        return false;
    }

    /**
     * The previous walking update already sent this aligned angle, so the action will run before movement.
     * World updates advance {@code ticksExisted} before {@link #beforeWalkingUpdate}; while planning from
     * {@code afterInput} the action's own tick is therefore one ahead of the counter.
     */
    private boolean executable(DeferredAction queued) {
        if (owner == null)
            return false;
        int actionTick = planning ? owner.ticksExisted + 1 : owner.ticksExisted;
        return sameRotation(queued.yaw, queued.pitch, owner.rotationYaw, owner.rotationPitch)
            && packets.rotationReady(actionTick, queued.yaw, queued.pitch);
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
        if (!holdsRotationFor(task))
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
        if (!holdsRotationFor(task))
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
        if (!holdsRotationFor(task))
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
        if (holdsPlacementAim(task))
            return;
        placementAim = point;
        placementTask = task;
        placementTurn = step;
    }

    /**
     * A placement owner may queue its next look target while its previous aligned action is already executable.
     * The previous action still runs first; the new supplier is evaluated afterwards, once the block is present.
     */
    private boolean holdsPlacementAim(Task task) {
        if (!pendingDeferred || pending.isEmpty())
            return false;
        for (Map.Entry<Task, DeferredAction> entry : pending.entrySet()) {
            DeferredAction queued = entry.getValue();
            if (!queued.deferred || !queued.aligned)
                continue;
            if (entry.getKey().ordinal() > task.ordinal()
                || (entry.getKey() == task && !executable(queued)))
                return true;
        }
        return false;
    }

    /**
     * Physics has resolved edge clipping and movement. Aim the placement and run the queued interaction here so the
     * interaction precedes the movement packet. With rotation synchronization enabled, an interaction waits until the
     * previous walking update has sent the current angle.
     */
    public void beforeWalkingUpdate(EntityPlayerSP player) {
        planning = false;
        if (player != owner) {
            placementAim = null;
            pending.clear();
            sentChecked.clear();
            clearPending();
            return;
        }
        Supplier<Vec3> aim = placementAim;
        Task aimTask = placementTask;
        placementAim = null;
        placementTask = null;
        if (aim != null && holdsPlacementAim(aimTask))
            aim = null;
        if (!immediate.isEmpty()) {
            List<Runnable> actions = new ArrayList<>(immediate.values());
            immediate.clear();
            if (player.isEntityAlive())
                for (Runnable action : actions)
                    action.run();
        }
        if (!sentChecked.isEmpty()) {
            List<Runnable> actions = new ArrayList<>(sentChecked.values());
            sentChecked.clear();
            if (player.isEntityAlive())
                for (Runnable action : actions)
                    action.run();
        }
        if (!pending.isEmpty()) {
            // Once the target is aligned and the previous walking update has sent that angle, execute without
            // re-aiming. Rewriting the angle here would invalidate the very packet the wait is meant to verify.
            List<Task> ready = new ArrayList<>();
            for (Map.Entry<Task, DeferredAction> entry : pending.entrySet()) {
                DeferredAction queued = entry.getValue();
                if (queued.deferred && queued.aligned
                    && sameRotation(queued.yaw, queued.pitch, player.rotationYaw, player.rotationPitch)
                    && packets.rotationReady(player.ticksExisted, queued.yaw, queued.pitch)) {
                    ready.add(entry.getKey());
                }
            }
            if (!ready.isEmpty()) {
                List<Runnable> actions = new ArrayList<>();
                for (Task task : ready) {
                    DeferredAction queued = pending.remove(task);
                    if (queued != null)
                        actions.add(queued.action);
                }
                if (pending.isEmpty())
                    clearPending();
                if (player.isEntityAlive())
                    for (Runnable action : actions)
                        action.run();
                // Continue below so the producer can immediately aim at the next target. This is required for
                // path actions such as Telly bridging, where losing one tick after a placement leaves the player
                // past the next gap before its rotation can be synchronized.
            }
        }
        if (aim != null) {
            Vec3 point = aim.get();
            if (point != null)
                turnTowards(player, point, placementTurn);
        }
        bindAligned(player);
        if (!pending.isEmpty()) {
            List<Runnable> actions = new ArrayList<>();
            pending.entrySet().removeIf(entry -> {
                DeferredAction queued = entry.getValue();
                if (queued.deferred)
                    return false;
                actions.add(queued.action);
                return true;
            });
            if (pending.isEmpty())
                clearPending();
            if (player.isEntityAlive())
                for (Runnable action : actions)
                    action.run();
        }
    }

    private void bindAligned(EntityPlayerSP player) {
        for (DeferredAction queued : pending.values()) {
            if (!queued.deferred)
                continue;
            if (queued.aligned) {
                // Keep the angle latched for the packet wait. The aim point moves relative to the player while
                // walking, so re-testing aimedAt() here would continually reset the wait and delay the action.
                if (!sameRotation(queued.yaw, queued.pitch, player.rotationYaw, player.rotationPitch))
                    queued.aligned = false;
                continue;
            }
            if (queued.aimPoint == null || aimedAt(player, queued.aimPoint)) {
                queued.yaw = player.rotationYaw;
                queued.pitch = player.rotationPitch;
                queued.aligned = true;
            }
        }
    }

    /**
     * Records a movement packet only after the outgoing-packet pipeline has accepted it. Tracking continues while
     * no rotation module is active, so an already-sent identical angle remains valid when a module starts later.
     */
    public void onPacketSent(Packet<?> packet) {
        if (!(packet instanceof C03PacketPlayer))
            return;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        EntityPlayerSP player = mc == null ? null : mc.thePlayer;
        if (player == null)
            return;
        if (packetPlayer != player) {
            packetPlayer = player;
            packets.reset();
        }
        packets.observe((C03PacketPlayer) packet, player.ticksExisted);
    }

    /** Keeps aiming while the player walks away, without claiming an interaction that would pause movement. */
    void keepPlacementFacing() {
        keepFacing = facingPlacement && owner != null;
        if (keepFacing)
            claimed = false;
    }

    /**
     * Queues the interaction; it runs from {@link #beforeWalkingUpdate} before the current movement packet.
     * Each producer owns one slot, so a callback that is still waiting for rotation synchronization is replaced by
     * the producer's latest attempt instead of accumulating one runnable per tick.
     */
    void afterMovement(Task task, Runnable interaction) {
        afterMovement(task, null, 0, interaction);
    }

    /**
     * Queues an interaction together with the world point that its rotation is trying to reach. While the next
     * rotation packet is pending, the same point keeps steering the body so the angle can settle instead of being
     * rewritten by a target that moved during the wait.
     */
    void afterMovement(Task task, Vec3 aimPoint, float aimStep, Runnable interaction) {
        boolean deferred = syncActions();
        DeferredAction previous = pending.get(task);
        if (deferred && previous != null && previous.deferred && previous.aligned
            && sameRotation(previous.yaw, previous.pitch,
                owner == null ? 0 : owner.rotationYaw, owner == null ? 0 : owner.rotationPitch)) {
            previous.action = interaction;
            return;
        }
        DeferredAction queued = new DeferredAction(interaction, aimPoint, aimStep, deferred);
        if (deferred && aimPoint == null) {
            queued.yaw = owner == null ? 0 : owner.rotationYaw;
            queued.pitch = owner == null ? 0 : owner.rotationPitch;
            queued.aligned = true;
        }
        pending.put(task, queued);
        pendingDeferred = deferred;
    }

    /**
     * Queues an action that must precede the movement packet but does not depend on the body angle being acknowledged.
     * Holding a sword only changes the use state; it must not wait behind a rotation that an attack is waiting for,
     * otherwise the attack and guard cannot both complete in the same combat window.
     */
    void beforeMovement(Task task, Runnable action) {
        immediate.put(task, action);
    }

    /**
     * Runs an interaction before this tick's movement packet without waiting for the view to settle. The action must
     * itself verify the angle and position the server already holds ({@link #sentEyes}, {@link #sentRotation}); a
     * target that keeps moving relative to the player never holds still long enough for an aligned-angle wait.
     */
    void withSentRotation(Task task, Runnable action) {
        sentChecked.put(task, action);
    }

    /** Yaw and pitch carried by the last movement packet actually sent, or null when none is known. */
    float[] sentRotation(EntityPlayerSP player) {
        if (!syncActions() || player != packetPlayer || !packets.hasRotation)
            return null;
        return new float[] {packets.yaw, packets.pitch};
    }

    private boolean syncActions() {
        return syncBeforeAction != null && syncBeforeAction.get();
    }

    boolean syncEnabled() {
        return syncActions();
    }

    /** True when a sent movement packet carried the angle currently used by the local player. */
    boolean readyForAction(EntityPlayerSP player) {
        return !syncActions() || player == owner
            && packets.rotationReady(player.ticksExisted, player.rotationYaw, player.rotationPitch);
    }

    /**
     * A jump planned from {@code afterInput} is authorized by the last completed movement packet. At that point the
     * current tick has not updated {@code ticksExisted} yet, so the packet necessarily carries the same counter.
     */
    boolean readyForJump(EntityPlayerSP player) {
        return !syncActions() || readyForAction(player)
            && packets.jumpReady(player.ticksExisted, player.rotationYaw, player.rotationPitch, player.onGround, true);
    }

    /**
     * The eye position the server checks a synchronized interaction against: the position carried by the last movement
     * packet that was actually sent, or null when none is known. A deferred action runs one movement later than the
     * aim it waited for, so the local eyes have already moved past the point the sent angle was computed from.
     */
    Vec3 sentEyes(EntityPlayerSP player) {
        Vec3 feet = syncActions() ? sentPosition(player) : null;
        return feet == null ? null : feet.addVector(0, player.getEyeHeight(), 0);
    }

    /** Feet position from the last movement packet actually sent; the server judges an interaction from here. */
    Vec3 sentPosition(EntityPlayerSP player) {
        if (player != packetPlayer || !packets.hasPosition)
            return null;
        return new Vec3(packets.x, packets.y, packets.z);
    }

    static boolean sameRotation(float sentYaw, float sentPitch, float currentYaw, float currentPitch) {
        return Math.abs(MathHelper.wrapAngleTo180_float(sentYaw - currentYaw)) <= 1f
            && Math.abs(sentPitch - currentPitch) <= 1f;
    }

    private static boolean aimedAt(EntityPlayerSP player, Vec3 point) {
        Vec3 d = point.subtract(player.getPositionEyes(1));
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-d.xCoord, d.zCoord));
        float desiredPitch = (float) -Math.toDegrees(Math.atan2(d.yCoord, Math.hypot(d.xCoord, d.zCoord)));
        return Math.abs(MathHelper.wrapAngleTo180_float(desiredYaw - player.rotationYaw)) <= 1f
            && Math.abs(desiredPitch - player.rotationPitch) <= 1f;
    }

    public void release() {
        placementAim = null;
        pending.clear();
        immediate.clear();
        sentChecked.clear();
        clearPending();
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

    private static final class DeferredAction {
        private Runnable action;
        private final Vec3 aimPoint;
        private final float aimStep;
        private final boolean deferred;
        private float yaw, pitch;
        private boolean aligned;

        private DeferredAction(Runnable action, Vec3 aimPoint, float aimStep, boolean deferred) {
            this.action = action;
            this.aimPoint = aimPoint;
            this.aimStep = aimStep;
            this.deferred = deferred;
        }
    }

    /**
     * Server-visible movement-packet state. A cancelled packet never reaches this object, and a rotation is usable
     * only from the tick after the packet carrying it was actually sent.
     */
    static final class PacketState {
        private boolean hasRotation;
        private float yaw, pitch;
        private int rotationTick = -1;
        private int movementTick = -1;
        private boolean movementOnGround;
        private boolean hasPosition;
        private double x, y, z;

        void observe(C03PacketPlayer packet, int tick) {
            movementTick = tick;
            movementOnGround = packet.isOnGround();
            // A riding player reports -999 instead of a position; the server keeps the old one.
            if (packet.isMoving() && packet.getPositionY() > -999) {
                x = packet.getPositionX();
                y = packet.getPositionY();
                z = packet.getPositionZ();
                hasPosition = true;
            }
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

        int rotationTick() {
            return rotationTick;
        }

        boolean jumpReady(
            int tick, float currentYaw, float currentPitch, boolean onGround, boolean sameTickIsCompleted) {
            return rotationReady(tick, currentYaw, currentPitch)
                && movementTick == (sameTickIsCompleted ? tick : tick - 1) && movementOnGround == onGround;
        }

        void reset() {
            hasRotation = hasPosition = false;
            x = y = z = 0;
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
