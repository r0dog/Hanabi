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
    private int takeoff;

    FlyController(Feature flight, Setting.Slider zoomSpeed) {
        this.flight = flight;
        this.zoomSpeed = zoomSpeed;
    }

    void disabled(Minecraft mc) {
        if (flight.using("zoomfly") && mc != null && mc.thePlayer != null) {
            EntityPlayerSP player = mc.thePlayer;
            player.motionX = player.motionY = player.motionZ = 0;
        }
        damaged = false;
        takeoff = 0;
    }

    void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null)
            return;
        boolean active = flight.isEnabled() && mc.currentScreen == null && !p.isSpectator() && !p.isRiding()
            && !mc.getHanabi().features().display.freecam.isEnabled();
        if (active && flight.using("vanilla")) {
            p.capabilities.isFlying = true;
            if (!vanillaActive) {
                vanillaActive = true;
                p.sendPlayerAbilities();
            }
        } else if (vanillaActive) {
            p.capabilities.isFlying = false;
            p.sendPlayerAbilities();
            vanillaActive = false;
        }
        if (!active || !flight.using("zoomfly")) {
            damaged = false;
            takeoff = 0;
            return;
        }
        if (!damaged && p.onGround && !p.isInWater() && !p.isInLava()) {
            damage(mc, p);
            damaged = true;
            takeoff = 1;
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
        // Zoom fly lifts off once after the damage burst, then holds altitude like the flat modes.
        if (takeoff > 0) {
            p.motionY = .42;
            takeoff--;
        } else if (p.movementInput.jump) {
            p.motionY = .4;
        } else if (p.movementInput.sneak) {
            p.motionY = -.4;
        } else {
            p.motionY = 0;
        }
        p.onGround = false;
        p.fallDistance = 0;
        p.moveEntity(p.motionX, p.motionY, p.motionZ);
        p.onGround = false;
        return true;
    }

    /**
     * The server accumulates fall distance from downward position deltas, then applies fall damage when a packet
     * reports {@code onGround}. Alternating up/down jumps nets one 0.0625 chunk per pair, so this builds just over
     * three blocks and lands one heart of damage to launch zoom fly.
     */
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
