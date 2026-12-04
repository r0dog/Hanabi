package cn.hanabi.features;

import java.util.function.Supplier;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

/** Keeps the mouse-controlled view independent of the local character's action direction. */
public final class ActionRotation {
    /** Rotation requests ordered by precedence; the highest task submitted each tick steers the body. */
    public enum Task { SPEED, AIM, SUPPLY, KILLAURA, SCAFFOLD, MOVE_TOWER, NOFALL }

    private EntityPlayerSP owner;
    private float yaw, pitch;
    private boolean claimed, aiming, facingPlacement, keepFacing;
    private Task currentTask;
    private Runnable pending;
    private Supplier<Vec3> placementAim;
    private float placementTurn;

    void beginTick() {
        claimed = aiming = keepFacing = false;
        currentTask = null;
        pending = null;
        placementAim = null;
    }
    void endTick() {
        if (!claimed && !aiming && !keepFacing)
            release();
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

    boolean steeringMovement(EntityPlayerSP player) {
        return owner == player && (currentTask == Task.SPEED || currentTask == Task.MOVE_TOWER);
    }

    void faceMovement(EntityPlayerSP player, float viewYaw, float viewPitch) {
        if (!accepts(Task.SPEED))
            return;
        attach(player);
        adopt(Task.SPEED);
        aiming = true;
        facingPlacement = false;
        player.rotationYaw += MathHelper.wrapAngleTo180_float(viewYaw + 45 - player.rotationYaw);
        player.rotationPitch = viewPitch;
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
        }
    }

    private void claim(EntityPlayerSP player) {
        attach(player);
        claimed = true;
    }

    void face(EntityPlayerSP player, Vec3 point, float step, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        claim(player);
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
        player.rotationPitch = pitch;
    }

    private static void turnTowards(EntityPlayerSP player, Vec3 point, float step) {
        Vec3 d = point.subtract(player.getPositionEyes(1));
        float desiredYaw = (float) Math.toDegrees(Math.atan2(-d.xCoord, d.zCoord));
        float desiredPitch = (float) -Math.toDegrees(Math.atan2(d.yCoord, Math.hypot(d.xCoord, d.zCoord)));
        float dy = MathHelper.wrapAngleTo180_float(desiredYaw - player.rotationYaw);
        float dp = desiredPitch - player.rotationPitch;
        player.rotationYaw += MathHelper.clamp_float(dy, -step, step);
        player.rotationPitch += MathHelper.clamp_float(dp, -step, step);
    }

    void aimPlacement(EntityPlayerSP player, Supplier<Vec3> point, float step, Task task) {
        if (!accepts(task))
            return;
        adopt(task);
        claim(player);
        facingPlacement = true;
        placementAim = point;
        placementTurn = step;
    }

    /**
     * Physics has resolved edge clipping and movement. Aim the placement and run the queued interaction here so
     * both are enqueued in the same window as the input, before the walking update writes the movement packet.
     */
    public void beforeWalkingUpdate(EntityPlayerSP player) {
        if (player != owner) {
            placementAim = null;
            pending = null;
            return;
        }
        Supplier<Vec3> aim = placementAim;
        placementAim = null;
        if (aim != null) {
            Vec3 point = aim.get();
            if (point != null)
                turnTowards(player, point, placementTurn);
        }
        Runnable action = pending;
        pending = null;
        if (action != null && player.isEntityAlive())
            action.run();
    }

    void keepPlacementFacing() {
        keepFacing = facingPlacement && owner != null;
    }

    /** Queues the interaction; it runs from {@link #beforeWalkingUpdate} so it precedes the movement packet. */
    void afterMovement(Runnable interaction) {
        pending = interaction;
    }

    public void release() {
        placementAim = null;
        pending = null;
        if (owner == null)
            return;
        owner.rotationYaw = owner.prevRotationYaw = yaw;
        owner.rotationPitch = owner.prevRotationPitch = pitch;
        owner = null;
        claimed = aiming = facingPlacement = keepFacing = false;
    }

    public static Vec3 direction(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }
}
