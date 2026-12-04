package cn.hanabi.features;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.Vec3;

/** Bhop presets plus a custom variant and a legit 45-degree body turn. */
final class SpeedController {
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
        float view = mc.getHanabi().features().display.yaw(p.rotationYaw);
        Vec3 point = p.getPositionEyes(1).add(ActionRotation.direction(view + 45, 0));
        rotation.aimAt(p, point, 180, ActionRotation.Task.SPEED);
    }

    boolean move(EntityPlayerSP p) {
        if (!speed.isEnabled() || speed.using("legit"))
            return false;
        String mode = speed.mode.get();
        if (!isBhop(mode))
            return false;
        float forward = p.movementInput.moveForward, strafe = p.movementInput.moveStrafe;
        if (forward == 0 && strafe == 0)
            return false;
        if (p.isInWater() || p.isInLava() || p.isOnLadder() || p.isRiding() || p.capabilities.isFlying)
            return false;

        double forwardSpeed, strafeSpeedValue, jump;
        switch (mode) {
            case "bhop_low":
                forwardSpeed = strafeSpeedValue = .5;
                jump = .36;
                break;
            case "bhop_mid":
                forwardSpeed = strafeSpeedValue = .7;
                jump = .42;
                break;
            case "bhop_high":
                forwardSpeed = strafeSpeedValue = 1.0;
                jump = .5;
                break;
            default:
                forwardSpeed = moveSpeed.get() / 100d;
                strafeSpeedValue = strafeSpeed.get() / 100d;
                jump = jumpHeight.get() / 100d;
        }

        if (p.onGround)
            p.motionY = jump;
        double radians = Math.toRadians(p.rotationYaw);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        p.motionX = strafe * strafeSpeedValue * cos - forward * forwardSpeed * sin;
        p.motionZ = forward * forwardSpeed * cos + strafe * strafeSpeedValue * sin;
        p.moveEntity(p.motionX, p.motionY, p.motionZ);
        p.motionY = (p.motionY - .08) * .98;
        return true;
    }

    private static boolean isBhop(String mode) {
        return mode.equals("bhop_low") || mode.equals("bhop_mid") || mode.equals("bhop_high")
            || mode.equals("custom");
    }

    private boolean playable(Minecraft mc, EntityPlayerSP p) {
        return mc.currentScreen == null && !p.isSpectator() && !p.isRiding() && !p.isInWater() && !p.isInLava()
            && !p.isOnLadder() && !p.capabilities.isFlying
            && !mc.getHanabi().features().display.freecam.isEnabled();
    }
}
