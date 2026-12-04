package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.event.GameEvents;
import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C00PacketKeepAlive;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C0FPacketConfirmTransaction;
import net.minecraft.network.play.client.C13PacketPlayerAbilities;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import java.util.ArrayList;
import java.util.List;

/**
 * Client-side disablers. All four modes only act on the local player; they never touch the integrated server's checks.
 *
 * <ul>
 * <li>{@code five_sec} - spoofs an airborne correction to trigger a server teleport, then hovers for five seconds.</li>
 * <li>{@code time_balance} - withholds stationary C03 packets and spends the saved "balance" on movement.</li>
 * <li>{@code c13} - keeps re-asserting flying/creative capabilities.</li>
 * <li>{@code c0f} - delays transaction and keep-alive confirmations so they leave in a burst.</li>
 * </ul>
 */
public final class Disabler extends FeatureGroup {
    public final Feature disabler = add("disabler", WORLD).modes(
        "five_sec", "five_sec", "time_balance", "c13", "c0f");
    final Setting.Slider c13Speed = disabler.sliderWhen("fly_speed", 1, 90, 30, () -> disabler.using("c13"));
    final Setting.Slider windowTicks =
        disabler.sliderWhen("window_ticks", 40, 140, 100, () -> disabler.using("five_sec"));
    final Setting.Slider balanceRate =
        disabler.sliderWhen("balance_rate", 1, 10, 6, () -> disabler.using("time_balance"));
    final Setting.Slider c0fDelay =
        disabler.sliderWhen("delay_ticks", 5, 60, 25, () -> disabler.using("c0f"));
    final Setting.Option flushKeepAlive =
        disabler.optionWhen("flush_keep_alive", true, () -> disabler.using("c0f"));

    private boolean fiveSecArmed;
    private int fiveSecTicks;

    private double balance;
    private final List<C03PacketPlayer> withheld = new ArrayList<>();

    private int c0fCounter;
    private final List<Packet<?>> transactions = new ArrayList<>();
    private final List<Packet<?>> keepAlives = new ArrayList<>();

    /** Called once per client tick from {@link Features#tick}. */
    void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null) {
            reset();
            return;
        }
        if (!disabler.isEnabled()) {
            flush(mc);
            reset();
            return;
        }
        switch (disabler.mode.get()) {
            case "five_sec":
                tickFiveSec(mc, p);
                break;
            case "time_balance":
                tickBalance(mc);
                break;
            case "c13":
                tickC13(mc, p);
                break;
            case "c0f":
                tickC0f(mc, p);
                break;
        }
    }

    /** Outgoing packets pass through here (hooked from {@link net.minecraft.client.network.NetHandlerPlayClient}). */
    public void onPacketSend(GameEvents.PacketOut event) {
        if (!disabler.isEnabled())
            return;
        Packet<?> packet = event.packet;
        switch (disabler.mode.get()) {
            case "five_sec":
                if (fiveSecArmed && packet instanceof C03PacketPlayer)
                    event.cancel();
                break;
            case "time_balance":
                if (packet instanceof C03PacketPlayer) {
                    C03PacketPlayer c03 = (C03PacketPlayer) packet;
                    if (!c03.isMoving() && !c03.getRotating()) {
                        event.cancel();
                    } else if (balance < 0) {
                        withheld.add(c03);
                        event.cancel();
                    }
                }
                break;
            case "c0f":
                if (packet instanceof C0FPacketConfirmTransaction) {
                    transactions.add(packet);
                    event.cancel();
                } else if (flushKeepAlive.get() && packet instanceof C00PacketKeepAlive) {
                    keepAlives.add(packet);
                    event.cancel();
                }
                break;
        }
    }

    /** Incoming packets pass through here (hooked from {@link net.minecraft.network.NetworkManager}). */
    public void onPacketReceive(GameEvents.PacketIn event) {
        if (!disabler.isEnabled() || !disabler.using("five_sec"))
            return;
        if (event.packet instanceof S08PacketPlayerPosLook) {
            fiveSecArmed = true;
            fiveSecTicks = windowTicks.get().intValue();
        }
    }

    private void tickFiveSec(Minecraft mc, EntityPlayerSP p) {
        if (fiveSecTicks > 0) {
            fiveSecTicks--;
            p.motionX = 0;
            p.motionY = 0;
            p.motionZ = 0;
            p.noClip = true;
            p.onGround = false;
            if (fiveSecTicks == 0) {
                fiveSecArmed = false;
                p.noClip = false;
            }
            return;
        }
        if (!fiveSecArmed) {
            if (p.ticksExisted % 20 == 0)
                armFiveSec(mc);
        }
    }

    /** Spoofs the airborne correction that makes the server send a position-look. */
    private void armFiveSec(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null)
            return;
        mc.getNetHandler().sendPacketNoEvent(
            new C03PacketPlayer.C04PacketPlayerPosition(p.posX, p.posY, p.posZ, true));
        mc.getNetHandler().sendPacketNoEvent(
            new C03PacketPlayer.C04PacketPlayerPosition(p.posX, p.posY + 0.16, p.posZ, true));
        mc.getNetHandler().sendPacketNoEvent(
            new C03PacketPlayer.C04PacketPlayerPosition(p.posX, p.posY + 0.07, p.posZ, true));
    }

    private void tickBalance(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p.ticksExisted <= 1) {
            balance = 0;
            lastTickTime = System.currentTimeMillis();
            withheld.clear();
            return;
        }
        long now = System.currentTimeMillis();
        long elapsed = now - lastTickTime;
        lastTickTime = now;
        balance += elapsed * (balanceRate.get() / 100d);
        if (balance > 1000)
            balance = 1000;
        while (balance > 0 && !withheld.isEmpty()) {
            mc.getNetHandler().sendPacketNoEvent(withheld.remove(0));
            balance -= 50;
        }
        mc.getTimer().timerSpeed = balance < 0 ? 0.6f : 1.0f;
    }

    private long lastTickTime;

    private void tickC13(Minecraft mc, EntityPlayerSP p) {
        if (p.ticksExisted % 5 != 0)
            return;
        PlayerCapabilities capabilities = new PlayerCapabilities();
        capabilities.allowFlying = true;
        capabilities.isFlying = true;
        capabilities.disableDamage = true;
        capabilities.isCreativeMode = true;
        capabilities.setFlySpeed((float) (c13Speed.get() / 100d));
        mc.getNetHandler().sendPacketNoEvent(new C13PacketPlayerAbilities(capabilities));
    }

    private void tickC0f(Minecraft mc, EntityPlayerSP p) {
        c0fCounter++;
        if (c0fCounter < c0fDelay.get().intValue())
            return;
        c0fCounter = 0;
        for (Packet<?> packet : transactions)
            mc.getNetHandler().sendPacketNoEvent(packet);
        transactions.clear();
        for (Packet<?> packet : keepAlives)
            mc.getNetHandler().sendPacketNoEvent(packet);
        keepAlives.clear();
    }

    private void reset() {
        fiveSecArmed = false;
        fiveSecTicks = 0;
        balance = 0;
        lastTickTime = 0;
        withheld.clear();
        c0fCounter = 0;
        transactions.clear();
        keepAlives.clear();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null) {
            mc.getTimer().timerSpeed = 1.0f;
            if (mc.thePlayer != null)
                mc.thePlayer.noClip = false;
        }
    }

    /** Flushes withheld packets when the module is switched off. */
    public void flush(Minecraft mc) {
        if (mc == null || mc.getNetHandler() == null)
            return;
        for (C03PacketPlayer c03 : withheld)
            mc.getNetHandler().sendPacketNoEvent(c03);
        for (Packet<?> packet : transactions)
            mc.getNetHandler().sendPacketNoEvent(packet);
        for (Packet<?> packet : keepAlives)
            mc.getNetHandler().sendPacketNoEvent(packet);
        withheld.clear();
        transactions.clear();
        keepAlives.clear();
    }
}
