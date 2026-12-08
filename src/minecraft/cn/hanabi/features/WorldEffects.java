package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.RENDER;

import cn.hanabi.module.Setting;
import cn.hanabi.ui.WorldFx;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * When the light in the world appears (see WorldFx for how it is drawn): the glow of overlays, fireworks for
 * a kill, the end of a match and the night, the shock wave and sparks of a kill, and the night sky.
 */
public final class WorldEffects extends FeatureGroup {
    public final Feature glow = add("glow", RENDER).range("glow_strength", 20, 200, 100);
    public final Feature fireworks = add("fireworks", RENDER);
    private final Setting.Option onKill = fireworks.toggle("on_kill", true), onWin = fireworks.toggle("on_win", true),
            nightShow = fireworks.toggle("night_show", false), lightWorld = fireworks.toggle("light_world", true);
    public final Feature killEffect = add("killeffect", RENDER).tint(0xffffe2b0);
    private final Setting.Option shockwave = killEffect.toggle("shockwave", true), sparks = killEffect.toggle("sparks", true);
    public final Feature nightSky = add("nightsky", RENDER).range("star_brightness", 50, 200, 100);
    private final Setting.Option milkyWay = nightSky.toggle("milky_way", true);

    private static final String END_MESSAGES = "Game Over|Victory!|Defeat!|游戏结束";
    private final Random random = new Random();
    /** Whom the player has just struck, and in which of the player's ticks. */
    private final Map<EntityLivingBase, Integer> struck = new HashMap<>();
    private int nextShow;
    private long lastEnd;

    public static WorldEffects current() {
        Features features = Features.current();
        return features == null ? null : features.effects;
    }

    void reset() {
        struck.clear();
        nextShow = 0;
        WorldFx.reset();
    }

    /** The player strikes something: if it dies soon after, that is the player's kill. */
    public void attack(Minecraft mc, EntityLivingBase target) {
        if (killEffect.isEnabled() || fireworks.isEnabled() && onKill.get())
            struck.put(target, mc.thePlayer.ticksExisted);
    }

    void tick(Minecraft mc) {
        for (Iterator<Map.Entry<EntityLivingBase, Integer>> it = struck.entrySet().iterator(); it.hasNext();) {
            Map.Entry<EntityLivingBase, Integer> entry = it.next();
            EntityLivingBase target = entry.getKey();
            int since = mc.thePlayer.ticksExisted - entry.getValue();
            if (target.worldObj != mc.theWorld || since > 40 || since < 0) {
                it.remove();
                continue;
            }
            // a server that hides health still takes the body away
            if (target.getHealth() <= 0 || target.deathTime > 0 || target.isDead && since <= 10) {
                it.remove();
                kill(mc, target);
            }
        }
        if (fireworks.isEnabled() && nightShow.get() && mc.theWorld.getStarBrightness(1) > .25f) {
            if (--nextShow <= 0) {
                nextShow = 45 + random.nextInt(75);
                // most go up where the player is looking
                double yaw = Math.toRadians(mc.thePlayer.rotationYaw + (random.nextFloat() * 2 - 1) * (random.nextInt(4) == 0 ? 180 : 65));
                double far = 70 + random.nextFloat() * 50;
                launch(mc, mc.thePlayer.posX - Math.sin(yaw) * far, mc.thePlayer.posZ + Math.cos(yaw) * far,
                        mc.thePlayer.posY + 42 + random.nextFloat() * 30, 22 + random.nextFloat() * 10, 0);
            }
        } else nextShow = 20;
    }

    private void kill(Minecraft mc, EntityLivingBase target) {
        double x = target.posX, y = target.posY + target.height * .5, z = target.posZ;
        if (killEffect.isEnabled()) {
            if (shockwave.get()) WorldFx.wave(x, y, z, killEffect.argb());
            if (sparks.get()) WorldFx.sparks(x, y, z, killEffect.argb());
        }
        // a small shell that bursts where the enemy fell, in view; nothing climbs
        if (fireworks.isEnabled() && onKill.get())
            WorldFx.firework(x, y + .8, y + .8, z, 2.4f + random.nextFloat() * .6f,
                    random.nextInt(WorldFx.KINDS), random.nextInt(WorldFx.COLORS), 0);
    }

    /** A shell from the ground at x, z to a burst at height y, radius blocks wide. */
    private void launch(Minecraft mc, double x, double z, double y, float radius, float delay) {
        BlockPos column = new BlockPos(x, 0, z);
        double ground = mc.theWorld.isBlockLoaded(column) ? mc.theWorld.getHeight(column).getY() : mc.thePlayer.posY - 4;
        WorldFx.firework(x, Math.min(ground, y - 20), y, z, radius, random.nextInt(WorldFx.KINDS), random.nextInt(WorldFx.COLORS), delay);
    }

    /** A match that ends is answered with a volley around the player. */
    public void serverMessage(Minecraft mc, IChatComponent message, byte type) {
        if (!fireworks.isEnabled() || !onWin.get() || type == 2 || mc.thePlayer == null) return;
        String line = EnumChatFormatting.getTextWithoutFormattingCodes(message.getUnformattedText()).trim().toLowerCase(Locale.ROOT);
        if (!PlayerActions.matchesMessage(line, END_MESSAGES)) return;
        long now = System.currentTimeMillis();
        if (now - lastEnd < 15000) return;
        lastEnd = now;
        volley(mc);
    }

    /** Seven shells in three and a half seconds, in an arc in front of the player. */
    public void volley(Minecraft mc) {
        for (int i = 0; i < 7; i++) {
            double yaw = Math.toRadians(mc.thePlayer.rotationYaw + (i - 3) * 17 + (random.nextFloat() - .5f) * 14);
            double far = 62 + random.nextFloat() * 36;
            launch(mc, mc.thePlayer.posX - Math.sin(yaw) * far, mc.thePlayer.posZ + Math.cos(yaw) * far,
                    mc.thePlayer.posY + 38 + random.nextFloat() * 26, 20 + random.nextFloat() * 9, i * .55f + random.nextFloat() * .3f);
        }
    }

    /** True when an overlay whose colour is set to glow should also be drawn into the glow layer. */
    boolean overlaysGlow(Minecraft mc) {
        return glow.isEnabled() && WorldFx.available(mc);
    }

    /** The end of the world pass. */
    public void world(Minecraft mc, float partial) {
        float night = mc.theWorld == null ? 0 : 1 - Math.max(0, Math.min(1, (mc.theWorld.getSunBrightness(partial) - .2f) / .8f));
        WorldFx.world(mc, partial, fireworks.isEnabled() && lightWorld.get() ? .12f + .88f * night : 0);
    }

    /** Once the world is drawn, before the interface. */
    public static void post(Minecraft mc) {
        Features features = Features.current();
        if (features == null || mc.theWorld == null) return;
        WorldEffects fx = features.effects;
        WorldFx.post(mc, fx.glow.isEnabled() ? fx.glow.value() / 100f : 1, features.display.grade());
    }

    /**
     * How much of a resource pack's own sky (OptiFine's custom sky) is drawn: all of it by day, and less as
     * NightSky's stars come out, so that the two cross over at dusk. stars is the game's star brightness.
     */
    public static float packSky(float stars) {
        WorldEffects fx = current();
        if (fx == null || !fx.nightSky.isEnabled() || !WorldFx.available(Minecraft.getMinecraft())) return 1;
        return 1 - Math.min(1, stars * 2 * fx.nightSky.value() / 100f);
    }

    /** The night sky in place of the game's stars: true when it has been drawn. brightness is the game's own, for its stars. */
    public static boolean sky(float brightness, float partial) {
        WorldEffects fx = current();
        Minecraft mc = Minecraft.getMinecraft();
        if (fx == null || !fx.nightSky.isEnabled() || mc.theWorld == null) return false;
        // the game's stars reach half brightness at midnight
        return WorldFx.sky(mc, Math.min(1, brightness * 2 * fx.nightSky.value() / 100f), fx.milkyWay.get() ? 1 : 0,
                mc.theWorld.getCelestialAngle(partial));
    }
}
