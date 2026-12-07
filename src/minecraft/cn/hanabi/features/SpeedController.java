package cn.hanabi.features;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

/** Bhop presets plus a custom variant and a legit 45-degree body turn. */
final class SpeedController {
    private static final double BASE_HOP_SPEED = .2873; // Blocks per tick.
    private static final double AIR_RETENTION = .97;
    private final Feature speed;
    private final LocalRules rules;

    SpeedController(LocalRules rules) {
        this.rules = rules;
        this.speed = rules.speed;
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
        boolean groundDrive = mode.equals("ground_drive");
        boolean momentum = mode.equals("momentum_hop");
        if ((groundDrive || momentum) && (!playable(Minecraft.getMinecraft(), p) || p.isSneaking())) return false;
        if (groundDrive && !p.onGround) return false;
        double length = Math.max(1, Math.hypot(forward, strafe));
        if (momentum || groundDrive) {
            double target = rules.cruise.get() / 100d;
            forwardMotion = target * forward / length;
            strafeMotion = target * strafe / length;
            jump = groundDrive ? p.motionY : rules.jumpHeight.get() / 100d;
        } else if (mode.equals("custom")) {
            double divisor = rules.normalizeInput.get() ? length : 1;
            forwardMotion = forward * rules.moveSpeed.get() / (100d * divisor);
            strafeMotion = strafe * rules.strafeSpeed.get() / (100d * divisor);
            jump = rules.jumpHeight.get() / 100d;
        } else {
            double takeoff;
            switch (mode) {
                case "bhop_low":  takeoff = .32; break;
                case "bhop_mid":  takeoff = .38; break;
                case "bhop_high": takeoff = .45; break;
                default: return false;
            }
            double inputLength = Math.hypot(forward, strafe);
            double input = Math.min(1, inputLength);
            double horizontal = takeoff * input;
            if (!p.onGround) {
                double carried = Math.hypot(p.motionX, p.motionZ) * AIR_RETENTION;
                horizontal = Math.min(horizontal, Math.max(BASE_HOP_SPEED * input, carried));
            }
            double scale = horizontal / inputLength;
            forwardMotion = forward * scale;
            strafeMotion = strafe * scale;
            jump = .42;
        }

        if (p.onGround)
            p.motionY = jump;
        double radians = Math.toRadians(p.rotationYaw);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        double dx = strafeMotion * cos - forwardMotion * sin - p.motionX;
        double dz = forwardMotion * cos + strafeMotion * sin - p.motionZ;
        double blend = 1;
        if (groundDrive || momentum) {
            double step = rules.acceleration.get() / 100d;
            if (!p.onGround) step *= rules.airSteering.get() / 100d;
            blend = Math.min(1, step / Math.max(1e-8, Math.hypot(dx, dz)));
        } else if (mode.equals("custom") && !p.onGround) {
            blend = rules.airSteering.get() / 100d;
        }
        p.motionX += dx * blend;
        p.motionZ += dz * blend;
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
