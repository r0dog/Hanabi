package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.module.Setting;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.*;

/** Gameplay rules for the owner of a private integrated world. */
public final class LocalRules extends FeatureGroup {
    public final Feature flight = add("fly", MOVEMENT)
                                      .modes("vanilla", "vanilla", "hypixel", "zoomfly", "auto_takeoff",
                                          "jump_takeoff");
    final Setting.Slider zoomSpeed =
        flight.sliderWhen("zoom_speed", 50, 400, 150, () -> flight.using("zoomfly"));
    public final Feature speed = add("speed", MOVEMENT)
                                     .modes("adaptive", "adaptive", "potion", "private_rule", "bhop_low",
                                         "bhop_mid", "bhop_high", "custom", "legit")
                                     .range("percent", 105, 220, 135);
    final Setting.Slider jumpHeight = speed.sliderWhen("jump_height", 20, 80, 42, () -> speed.using("custom"));
    final Setting.Slider moveSpeed = speed.sliderWhen("move_speed", 20, 150, 70, () -> speed.using("custom"));
    final Setting.Slider strafeSpeed = speed.sliderWhen("strafe_speed", 0, 150, 70, () -> speed.using("custom"));
    public final Feature noSlow = add("noslow", MOVEMENT).modes("all_items", "all_items", "food_only", "bow_only");
    public final Feature noFall =
        add("nofall", PLAYER).modes("adaptive", "adaptive", "water_bucket", "warn", "private_rule");
    public final Feature velocity = add("velocity", COMBAT).range("percent", 0, 100, 50);
    public final Feature criticals = add("criticals", COMBAT).modes("always", "always", "sprint_only");
    public final Feature step = add("step", MOVEMENT).range("height", 1, 3, 1);
    public final Feature longJump = add("longjump", MOVEMENT).range("percent", 20, 150, 45);
    public final Feature phase = add("phase", MOVEMENT).modes("always", "always", "sneak_key");
    public final Feature timer = add("timer", WORLD).range("percent", 25, 200, 125);
    public final Feature jesus = add("jesus", MOVEMENT).range("buoyancy", 4, 30, 12);
    public final Feature reach = add("reach", PLAYER).range("distance", 3, 5, 5);
    public final Feature regen = add("regen", PLAYER)
                                     .modes("adaptive", "adaptive", "potion", "private_rule")
                                     .range("interval_ticks", 5, 100, 30);
    public final Feature fastUse = add("fastuse", PLAYER).range("use_rate", 2, 5, 2);
    public final Feature highJump = add("highjump", MOVEMENT)
                                        .modes("adaptive", "adaptive", "potion", "private_rule")
                                        .range("percent", 110, 200, 140);
    public final Feature spider = add("spider", MOVEMENT).modes("always", "always", "jump_held");
    public final Feature fastBreak = add("fastbreak", PLAYER).range("percent", 110, 400, 175);
    public final Feature fastLadder = add("fastladder", MOVEMENT).range("percent", 110, 250, 150);
    public final Feature noWeb = add("noweb", MOVEMENT).modes("always", "always", "sprint_only");
    public final Feature liquidWalk = add("liquidwalk", MOVEMENT).modes("all_liquid", "all_liquid", "source_only");
    public final Feature reverse = add("reverseknockback", COMBAT).modes("always", "always", "ground_only");
    public final Feature waterWalk = add("waterwalk", MOVEMENT).modes("all_liquid", "all_liquid", "source_only");
    public final Feature fastPlace = add("fastplace", WORLD).range("interval_ticks", 1, 4, 2);
    public static LocalRules forPlayer(Entity entity) {
        if (!(entity instanceof EntityPlayer))
            return null;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getHanabi() == null)
            return null;
        IntegratedServer server = mc.getIntegratedServer();
        if (server == null || server.getPublic())
            return null;
        if (entity != mc.thePlayer
            && (!(entity instanceof EntityPlayerMP) || ((EntityPlayerMP) entity).mcServer != server
                || !entity.getName().equals(server.getServerOwner())))
            return null;
        return mc.getHanabi().features().rules;
    }

    public static boolean updateFlightPermission(EntityPlayerMP p, boolean granted) {
        LocalRules rules = forPlayer(p);
        if (rules != null && rules.flight.isEnabled() && !p.capabilities.allowFlying) {
            p.capabilities.allowFlying = true;
            p.sendPlayerAbilities();
            return true;
        }
        if (granted && (rules == null || !rules.flight.isEnabled())) {
            p.theItemInWorldManager.getGameType().configurePlayerCapabilities(p.capabilities);
            p.sendPlayerAbilities();
            return false;
        }
        return granted;
    }

    public static void saveFlightPermission(
        EntityPlayerMP p, net.minecraft.nbt.NBTTagCompound data, boolean granted) {
        if (granted && !p.theItemInWorldManager.getGameType().isCreative() && !p.isSpectator()) {
            data.getCompoundTag("abilities").setBoolean("mayfly", false);
            data.getCompoundTag("abilities").setBoolean("flying", false);
        }
    }

    public boolean cancelFallDamage(Entity player) {
        return noFall.isEnabled() && (noFall.using("adaptive") || noFall.using("private_rule"))
            && forPlayer(player) == this;
    }

    public static float tickRate(Minecraft mc) {
        LocalRules rules = forPlayer(mc.thePlayer);
        return rules != null && rules.timer.isEnabled() ? rules.timer.value() / 100f : 1f;
    }

    public static boolean liquidSurface(Entity entity, Material material, BlockPos pos, boolean source) {
        LocalRules rules = forPlayer(entity);
        return rules != null && !entity.isSneaking() && entity.getEntityBoundingBox().minY >= pos.getY() + .88
            && ((rules.liquidWalk.isEnabled() && (source || !rules.liquidWalk.using("source_only")))
                || (rules.waterWalk.isEnabled() && material == Material.water
                    && (source || !rules.waterWalk.using("source_only"))));
    }

    public static void beforeUpdate(EntityPlayer p) {
        LocalRules rules = forPlayer(p);
        if (rules == null)
            return;
        if (rules.phase.isEnabled() && (!rules.phase.using("sneak_key") || p.isSneaking()))
            p.noClip = true;
        if (rules.regen.isEnabled() && !rules.regen.using("potion") && !p.worldObj.isRemote && p.isEntityAlive()
            && p.shouldHeal() && p.ticksExisted % rules.regen.value() == 0)
            p.heal(1);
        if (rules.jesus.isEnabled() && (p.isInWater() || p.isInLava()) && !p.isSneaking())
            p.motionY = Math.max(p.motionY, rules.jesus.value() / 100d);
    }

    public boolean fullUseSpeed(EntityPlayer player) {
        if (!noSlow.isEnabled() || player.getItemInUse() == null)
            return false;
        net.minecraft.item.Item item = player.getItemInUse().getItem();
        return noSlow.using("all_items")
            || (noSlow.using("food_only") && item instanceof net.minecraft.item.ItemFood)
            || (noSlow.using("bow_only") && item == net.minecraft.init.Items.bow);
    }

    public static double step(Entity entity, double normal) {
        LocalRules rules = forPlayer(entity);
        return rules != null && rules.step.isEnabled() ? Math.max(normal, rules.step.value()) : normal;
    }

    public static void jump(Entity entity) {
        LocalRules rules = forPlayer(entity);
        if (rules == null)
            return;
        if (rules.highJump.isEnabled() && !rules.highJump.using("potion"))
            entity.motionY *= rules.highJump.value() / 100d;
        if (rules.longJump.isEnabled()) {
            double angle = Math.toRadians(entity.rotationYaw), boost = rules.longJump.value() / 100d;
            entity.motionX -= Math.sin(angle) * boost;
            entity.motionZ += Math.cos(angle) * boost;
        }
    }
}
