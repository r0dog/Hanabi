package cn.hanabi.features;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

/** Bhop presets plus a custom variant and a legit 45-degree body turn. */
final class SpeedController {
    private static final double BASE_HOP_SPEED = .2873; // Blocks per tick.
    private static final double AIR_RETENTION = .97;
    private final Feature speed;
    private final Setting.Slider jumpHeight, moveSpeed, strafeSpeed;

    SpeedController(Feature speed, Setting.Slider jumpHeight, Setting.Slider moveSpeed, Setting.Slider strafeSpeed) {
        this.speed = speed;
        this.jumpHeight = jumpHeight;
        this.moveSpeed = moveSpeed;
        this.strafeSpeed = strafeSpeed;
    }

    /** Legit mode silently turns the body 45 degrees so the unified movement fix feeds diagonal input. */
    void tick(Minecraft mc, ActionRotation rotation) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || !speed.isEnabled() || !speed.using("legit"))
            return;
        if (!playable(mc, p) || (p.movementInput.moveForward == 0 && p.movementInput.moveStrafe == 0))
            return;
        DisplayFeatures display = mc.getHanabi().features().display;
        rotation.faceMovement(p, display.yaw(p.rotationYaw), display.pitch(p.rotationPitch));
    }

    boolean move(EntityPlayerSP p) {
        if (!speed.isEnabled() || speed.using("legit"))
            return false;
        String mode = speed.mode.get();
        float forward = p.movementInput.moveForward, strafe = p.movementInput.moveStrafe;
        if (forward == 0 && strafe == 0)
            return false;
        if (p.isInWater() || p.isInLava() || p.isOnLadder() || p.isRiding() || p.capabilities.isFlying)
            return false;

        double forwardMotion, strafeMotion, jump;
        if (mode.equals("custom")) {
            forwardMotion = forward * moveSpeed.get() / 100d;
            strafeMotion = strafe * strafeSpeed.get() / 100d;
            jump = jumpHeight.get() / 100d;
        } else {
            double takeoff;
            switch (mode) {
                case "bhop_low":  takeoff = .32; break;
                case "bhop_mid":  takeoff = .38; break;
                case "bhop_high": takeoff = .45; break;
                default: return false;
            }
            double length = Math.hypot(forward, strafe);
            double input = Math.min(1, length);
            double horizontal = takeoff * input;
            if (!p.onGround) {
                double carried = Math.hypot(p.motionX, p.motionZ) * AIR_RETENTION;
                horizontal = Math.min(horizontal, Math.max(BASE_HOP_SPEED * input, carried));
            }
            double scale = horizontal / length;
            forwardMotion = forward * scale;
            strafeMotion = strafe * scale;
            jump = .42;
        }

        if (p.onGround)
            p.motionY = jump;
        double radians = Math.toRadians(p.rotationYaw);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        p.motionX = strafeMotion * cos - forwardMotion * sin;
        p.motionZ = forwardMotion * cos + strafeMotion * sin;
        p.moveEntity(p.motionX, p.motionY, p.motionZ);
        p.motionY = (p.motionY - .08) * .98;
        return true;
    }

    private boolean playable(Minecraft mc, EntityPlayerSP p) {
        return mc.currentScreen == null && !p.isSpectator() && !p.isRiding() && !p.isInWater() && !p.isInLava()
            && !p.isOnLadder() && !p.capabilities.isFlying
            && !mc.getHanabi().features().display.freecam.isEnabled();
    }
}
