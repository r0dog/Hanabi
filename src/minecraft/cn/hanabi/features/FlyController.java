package cn.hanabi.features;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.network.play.client.C03PacketPlayer;

/** Client-side motion for the public flight modes. Permission flight stays with {@link LocalRules}. */
final class FlyController {
    private final Feature flight;
    private final Setting.Slider zoomSpeed;
    private boolean vanillaActive, damaged;

    FlyController(Feature flight, Setting.Slider zoomSpeed) {
        this.flight = flight;
        this.zoomSpeed = zoomSpeed;
    }

    void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null)
            return;
        boolean active = flight.isEnabled() && mc.currentScreen == null && !p.isSpectator() && !p.isRiding()
            && !mc.getHanabi().features().display.freecam.isEnabled();
        if (active && flight.using("vanilla")) {
            p.capabilities.isFlying = true;
            vanillaActive = true;
        } else if (vanillaActive) {
            p.capabilities.isFlying = false;
            vanillaActive = false;
        }
        if (!active || !flight.using("zoomfly")) {
            damaged = false;
            return;
        }
        if (!damaged && p.onGround && !p.isInWater() && !p.isInLava()) {
            damage(mc, p);
            damaged = true;
        }
    }

    /** Applies flat flight; returns true when the mode owns movement this tick. */
    boolean move(EntityPlayerSP p) {
        if (!flight.isEnabled())
            return false;
        if (flight.using("hypixel"))
            return apply(p, .4);
        if (flight.using("zoomfly"))
            return apply(p, zoomSpeed.get() / 100d);
        return false;
    }

    private boolean apply(EntityPlayerSP p, double speed) {
        float forward = p.movementInput.moveForward, strafe = p.movementInput.moveStrafe;
        double length = Math.hypot(forward, strafe);
        if (length > 1e-4) {
            forward /= length;
            strafe /= length;
        }
        double radians = Math.toRadians(p.rotationYaw);
        double cos = Math.cos(radians), sin = Math.sin(radians);
        p.motionX = (strafe * cos - forward * sin) * speed;
        p.motionZ = (forward * cos + strafe * sin) * speed;
        p.motionY = 0;
        if (p.movementInput.jump)
            p.motionY = .4;
        else if (p.movementInput.sneak)
            p.motionY = -.4;
        p.onGround = false;
        p.fallDistance = 0;
        p.moveEntity(p.motionX, p.motionY, p.motionZ);
        p.onGround = false;
        return true;
    }

    /** Up/down position packets make the server accumulate fall distance, so zoom fly loses health to launch. */
    private static void damage(Minecraft mc, EntityPlayerSP p) {
        double offset = .0625;
        int steps = (int) Math.ceil(3.25 / offset);
        for (int i = 0; i < steps; i++) {
            mc.getNetHandler().addToSendQueue(
                new C03PacketPlayer.C04PacketPlayerPosition(p.posX, p.posY + offset, p.posZ, false));
            mc.getNetHandler().addToSendQueue(
                new C03PacketPlayer.C04PacketPlayerPosition(p.posX, p.posY, p.posZ, i == steps - 1));
        }
    }
}
