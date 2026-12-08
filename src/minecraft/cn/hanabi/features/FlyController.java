package cn.hanabi.features;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.network.play.client.C03PacketPlayer;

final class FlyController {
    private final Feature flight;
    private final Setting.Slider zoomSpeed;
    private EntityPlayerSP player;
    private boolean zoom, lift;
    private volatile boolean flat;

    FlyController(Feature flight, Setting.Slider zoomSpeed) {
        this.flight = flight;
        this.zoomSpeed = zoomSpeed;
    }

    void disabled(Minecraft mc) {
        if (mc != null && mc.thePlayer == player && player != null) {
            if (flat) player.motionX = player.motionY = player.motionZ = 0;
        }
        player = null;
        flat = zoom = lift = false;
    }

    void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (player != p) {
            flat = zoom = lift = false;
            player = p;
        }
        boolean playable = flight.isEnabled() && mc.currentScreen == null && p.isEntityAlive() && !p.isSpectator()
            && !p.isRiding() && !mc.getHanabi().features().display.freecam.isEnabled();
        // Permission flight uses the vanilla double-jump and landing transitions.
        boolean newZoom = playable && flight.using("zoomfly");
        lift = newZoom && !zoom && p.onGround && !p.isInWater() && !p.isInLava();
        zoom = newZoom;
        if (lift)
            damage(mc, p);
        flat = zoom || (playable && flight.using("hypixel"));
    }

    boolean flatFlight() { return flat && flight.isEnabled(); }

    boolean ownsMotion(EntityPlayerSP p) {
        return p.capabilities.isFlying || (p == player && flat && flight.isEnabled());
    }

    boolean move(EntityPlayerSP p) {
        if (p != player || !flat || !flight.isEnabled()) return false;
        double speed = zoom ? zoomSpeed.get() / 100d : .4;
        float forward = p.movementInput.moveForward, strafe = p.movementInput.moveStrafe;
        double factor = speed / Math.max(1, Math.hypot(forward, strafe));
        double yaw = Math.toRadians(p.rotationYaw);
        p.motionX = (strafe * Math.cos(yaw) - forward * Math.sin(yaw)) * factor;
        p.motionZ = (forward * Math.cos(yaw) + strafe * Math.sin(yaw)) * factor;
        p.motionY = lift ? .42 : p.movementInput.jump ? .4 : p.movementInput.sneak ? -.4 : 0;
        lift = false;
        p.fallDistance = 0;
        p.moveEntity(p.motionX, p.onGround && p.motionY == 0 ? -.001 : p.motionY, p.motionZ);
        p.fallDistance = 0;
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
