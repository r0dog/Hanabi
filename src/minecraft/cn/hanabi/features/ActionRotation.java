package cn.hanabi.features;

import java.util.function.Supplier;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

/** Keeps the mouse-controlled view independent of the local character's action direction. */
public final class ActionRotation {
    private EntityPlayerSP owner;
    private float yaw, pitch;
    private boolean claimed, facingPlacement, keepFacing;
    private Runnable pending;
    private Supplier<Vec3> placementAim;
    private float placementTurn;

    void beginTick() {
        claimed = keepFacing = false;
        pending = null;
        placementAim = null;
    }
    void endTick() {
        if (!claimed && !keepFacing)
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

    private void claim(EntityPlayerSP player) {
        if (owner != player) {
            release();
            owner = player;
            yaw = player.rotationYaw;
            pitch = player.rotationPitch;
        }
        claimed = true;
    }

    void face(EntityPlayerSP player, Vec3 point, float step) {
        claim(player);
        facingPlacement = false;
        turnTowards(player, point, step);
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

    void aimPlacement(EntityPlayerSP player, Supplier<Vec3> point, float step) {
        claim(player);
        facingPlacement = true;
        placementAim = point;
        placementTurn = step;
    }

    /** Physics has resolved edge clipping and movement; this is the eye position used by the interaction. */
    public void beforeWalkingUpdate(EntityPlayerSP player) {
        if (player == owner && placementAim != null) {
            Vec3 point = placementAim.get();
            if (point != null)
                turnTowards(player, point, placementTurn);
        }
        placementAim = null;
    }

    void keepPlacementFacing() {
        keepFacing = facingPlacement && owner != null;
    }

    void afterMovement(Runnable interaction) {
        pending = interaction;
    }

    public void movementSent(EntityPlayerSP player) {
        Runnable action = pending;
        pending = null;
        if (action != null && player == owner && player.isEntityAlive())
            action.run();
    }

    public void release() {
        placementAim = null;
        pending = null;
        if (owner == null)
            return;
        owner.rotationYaw = owner.prevRotationYaw = yaw;
        owner.rotationPitch = owner.prevRotationPitch = pitch;
        owner = null;
        claimed = facingPlacement = keepFacing = false;
    }

    public static Vec3 direction(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }
}
