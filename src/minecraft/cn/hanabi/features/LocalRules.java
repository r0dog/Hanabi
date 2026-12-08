package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.module.Setting;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.*;

/** Gameplay rules for the owner of a private integrated world. */
public final class LocalRules extends FeatureGroup {
    public final Feature flight = add("fly", MOVEMENT)
                                      .modes("vanilla", "vanilla", "hypixel", "zoomfly", "auto_takeoff",
                                          "jump_takeoff");
    final Setting.Slider zoomSpeed =
        flight.sliderWhen("zoom_speed", 50, 400, 150, () -> flight.using("zoomfly"));
    public final Feature correctionGuard = add("correctionguard", MOVEMENT);
    public final Feature speed = add("speed", MOVEMENT)
                                     .modes("adaptive", "adaptive", "potion", "bhop_low",
                                         "bhop_mid", "bhop_high", "custom", "legit", "ground_drive", "momentum_hop")
                                     .rangeWhen("percent", 105, 220, 135, "adaptive");
    final Setting.Option flagRecord = speed.toggle("flag_record", false);
    final Setting.Slider jumpHeight = speed.sliderWhen("jump_height", 20, 80, 42, () -> speed.using("custom") || speed.using("momentum_hop"));
    final Setting.Slider moveSpeed = speed.sliderWhen("move_speed", 20, 150, 70, () -> speed.using("custom"));
    final Setting.Slider strafeSpeed = speed.sliderWhen("strafe_speed", 0, 150, 70, () -> speed.using("custom"));
    final Setting.Slider cruise = speed.sliderWhen("cruise_speed", 10, 100, 36, this::acceleratedSpeed);
    final Setting.Slider acceleration = speed.sliderWhen("ground_acceleration", 1, 50, 8, this::acceleratedSpeed);
    final Setting.Slider airSteering = speed.sliderWhen("air_steering", 0, 100, 100,
        () -> speed.using("custom") || speed.using("momentum_hop"));
    final Setting.Option normalizeInput = speed.optionWhen("normalize_diagonal", false, () -> speed.using("custom"));

    private boolean acceleratedSpeed() {
        return speed.using("ground_drive") || speed.using("momentum_hop");
    }

    public final Feature noSlow = add("noslow", MOVEMENT).modes("all_items", "all_items", "food_only", "bow_only");
    public final Feature noFall =
        add("nofall", PLAYER).modes("adaptive", "adaptive", "water_bucket", "warn", "packet", "motion");
    public final Feature velocity = add("velocity", COMBAT).range("percent", 0, 100, 50);
    public final Feature criticals = add("criticals", COMBAT)
        .modes("always", "always", "sprint_only", "edit_packet", "jump_practice", "crit_window");
    public final Feature step = add("step", MOVEMENT).modes("vanilla", "vanilla", "packet", "hypixel", "aac");
    final Setting.Slider stepHeight = step.sliderWhen("height", 1, 3, 1,
        () -> step.using("vanilla") || step.using("packet") || step.using("aac"));
    public final Feature longJump = add("longjump", MOVEMENT).range("percent", 20, 150, 45);
    public final Feature phase = add("phase", MOVEMENT).modes("always", "always", "sneak_key");
    public final Feature timer = add("timer", WORLD).range("percent", 25, 200, 125);
    public final Feature jesus = add("jesus", MOVEMENT).range("buoyancy", 4, 30, 12);
    public final Feature reach = add("reach", PLAYER).range("distance", 3, 5, 5);
    public final Feature regen = add("regen", PLAYER)
                                     .modes("adaptive", "adaptive", "potion", "saturation")
                                     .range("interval_ticks", 5, 100, 30);
    public final Feature fastUse = add("fastuse", PLAYER).modes("food_and_drink", "food_and_drink", "food_only", "drink_only").range("use_rate", 2, 5, 2);
    public final Feature highJump = add("highjump", MOVEMENT)
                                        .modes("adaptive", "adaptive", "potion", "motion")
                                        .range("percent", 110, 200, 140);
    public final Feature spider = add("spider", MOVEMENT).modes("always", "always", "jump_held");
    public final Feature fastBreak = add("fastbreak", PLAYER).range("percent", 110, 400, 175);
    public final Feature fastLadder = add("fastladder", MOVEMENT).range("percent", 110, 250, 150);
    public final Feature noWeb = add("noweb", MOVEMENT).modes("always", "always", "sprint_only");
    public final Feature liquidWalk = add("liquidwalk", MOVEMENT).modes("all_liquid", "all_liquid", "source_only");
    public final Feature reverse = add("reverseknockback", COMBAT).modes("always", "always", "ground_only");
    public final Feature waterWalk = add("waterwalk", MOVEMENT).modes("all_liquid", "all_liquid", "source_only");
    public final Feature fastPlace = add("fastplace", WORLD).range("interval_ticks", 1, 4, 2);
    public double velocityScale() { return velocity.isEnabled() ? velocity.value() / 100.0 : 1.0; }

    public static void addKnockback(Entity target, double x, double y, double z) {
        LocalRules rules = forPlayer(target);
        double scale = rules == null ? 1.0 : rules.velocityScale();
        if (scale != 0) target.addVelocity(x*scale, y*scale, z*scale);
    }

    public static double incomingVelocityScale(Minecraft mc) {
        return forPlayer(mc.thePlayer) == null ? mc.getHanabi().features().rules.velocityScale() : 1.0;
    }

    public int useRate(net.minecraft.item.ItemStack stack) {
        if (!fastUse.isEnabled()) return 1;
        net.minecraft.item.EnumAction action = stack.getItemUseAction();
        if (action == net.minecraft.item.EnumAction.EAT && !fastUse.using("drink_only")
                || action == net.minecraft.item.EnumAction.DRINK && !fastUse.using("food_only")) return fastUse.value();
        return 1;
    }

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

    /** Local controls also apply to the host player when their integrated world is shared. */
    public static LocalRules forLocalControl(Entity entity) {
        if (!(entity instanceof EntityPlayer)) return null;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.getHanabi() == null) return null;
        if (entity == mc.thePlayer) return mc.getHanabi().features().rules;
        IntegratedServer server = mc.getIntegratedServer();
        return server != null && entity instanceof EntityPlayerMP && ((EntityPlayerMP)entity).mcServer == server
                && entity.getName().equals(server.getServerOwner()) ? mc.getHanabi().features().rules : null;
    }

    /**
     * Client-side no-fall helpers. These act on the local player through outgoing position packets, so they work on
     * any remote server; {@link #cancelFallDamage} only suppresses damage the integrated host would otherwise take.
     */
    public boolean packetNoFall(EntityPlayerSP player) {
        return noFall.isEnabled() && noFall.using("packet")
            && player.fallDistance > 2.5f && !player.onGround && !player.capabilities.isFlying;
    }

    public boolean motionNoFall(EntityPlayerSP player) {
        return noFall.isEnabled() && noFall.using("motion")
            && player.fallDistance > 2.0f && !player.onGround && !player.capabilities.isFlying;
    }

    public boolean critPracticeTarget(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        return criticals.isEnabled() && mc.currentScreen == null && p != null && p.isEntityAlive()
            && !p.capabilities.isFlying && !p.isSpectator() && !p.isRiding() && !p.isOnLadder() && !p.isInWater()
            && !p.isPotionActive(net.minecraft.potion.Potion.blindness) && !mc.getHanabi().features().flightOwnsMotion(p)
            && mc.objectMouseOver != null && mc.objectMouseOver.entityHit instanceof net.minecraft.entity.EntityLivingBase;
    }

    /**
     * Remix's packet critique sequence. The four offsets are sent as airborne positions before the attack so the
     * server sees a fall without moving or braking the local player.
     */
    public static double[] criticalPacketOffsets() {
        return new double[] {0.0625, 0.0, 1.0E-4, 0.0};
    }

    /** Called from the outgoing-packet channel, before the attack reaches the server. */
    public void onPacketSend(cn.hanabi.event.GameEvents.PacketOut event) {
        if (!(event.packet instanceof C02PacketUseEntity)
            || ((C02PacketUseEntity)event.packet).getAction() != C02PacketUseEntity.Action.ATTACK)
            return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP player = mc == null ? null : mc.thePlayer;
        if (!criticals.isEnabled() || !criticals.using("edit_packet") || player == null || !player.onGround)
            return;
        if (!player.isEntityAlive() || player.isSpectator() || player.isRiding() || player.isOnLadder()
            || player.isInWater() || player.isInLava() || player.capabilities.isFlying
            || player.isPotionActive(net.minecraft.potion.Potion.blindness)
            || (mc.getHanabi() != null && mc.getHanabi().features().flightOwnsMotion(player)))
            return;
        for (double offset : criticalPacketOffsets()) {
            player.sendQueue.sendPacketNoEvent(
                new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
                    player.posX, player.getEntityBoundingBox().minY + offset, player.posZ, false));
        }
    }

    public boolean motionHighJump(EntityPlayerSP player) {
        return highJump.isEnabled() && usingHighJumpMotion();
    }

    private boolean usingHighJumpMotion() {
        return highJump.using("motion");
    }

    public boolean saturationRegen() {
        return regen.isEnabled() && regen.using("saturation");
    }

    public static boolean updateFlightPermission(EntityPlayerMP p, boolean granted) {
        LocalRules rules = forPlayer(p);
        if (rules == null || p.isSpectator() || p.theItemInWorldManager.isCreative()) return false;
        boolean requested = rules.flight.isEnabled() && (rules.flight.using("vanilla")
            || rules.flight.using("auto_takeoff") || rules.flight.using("jump_takeoff"));
        if (requested && !p.capabilities.allowFlying) {
            p.capabilities.allowFlying = true;
            p.sendPlayerAbilities();
            return true;
        }
        if (!requested && granted) {
            p.capabilities.allowFlying = p.capabilities.isFlying = false;
            p.sendPlayerAbilities();
            return false;
        }
        return granted;
    }

    public static void saveFlightPermission(
        EntityPlayerMP p, net.minecraft.nbt.NBTTagCompound data, boolean granted) {
        if (!granted) return;
        net.minecraft.nbt.NBTTagCompound abilities = data.getCompoundTag("abilities");
        abilities.setBoolean("mayfly", false);
        abilities.setBoolean("flying", false);
    }

    public boolean cancelFallDamage(Entity player) {
        return noFall.isEnabled() && noFall.using("adaptive") && forPlayer(player) == this;
    }

    public static float tickRate(Minecraft mc) {
        LocalRules rules = forLocalControl(mc.thePlayer);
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
        LocalRules rules = forLocalControl(entity);
        return rules != null && rules.step.isEnabled()
                && (rules.step.using("vanilla") || rules.step.using("packet") || rules.step.using("aac"))
            ? rules.stepHeight.get() : normal;
    }

    /** Heights a vanilla jump reaches on its rising ticks, measured from the takeoff surface. */
    private static final double[] JUMP_ARC = {
        0.41999998688698, 0.7531999805212, 1.00133597911214, 1.16610926093821, 1.24918707874468};

    /**
     * The rising part of a vanilla jump, cut below the real step height. These packets stand where the step began; the
     * ordinary movement packet that follows carries the stepped position itself, so none of them reports the top.
     */
    public static double[] stepPacketOffsets(double realHeight, double height) {
        int count = 0;
        while (count < JUMP_ARC.length && JUMP_ARC[count] < realHeight - 1e-3)
            count++;
        return java.util.Arrays.copyOf(JUMP_ARC, count);
    }

    /** AAC-style trigger packet plus ordinary step packets; the final airborne packet has no matching ground packet. */
    public static double[] aacStepOffsets(double realHeight, double height) {
        double top = Math.max(.618, realHeight);
        return new double[] {top * .42, top * .75, top};
    }

    /**
     * Sends the step ladder from the horizontal position before the move. At the stepped position these heights would
     * put the body inside the block just climbed, which the server rejects and pulls the player back.
     */
    public static void stepPacket(EntityPlayerSP player, double startX, double startZ, double realHeight, double height) {
        LocalRules rules = forLocalControl(player);
        if (rules == null || !rules.step.isEnabled() || (!rules.step.using("packet") && !rules.step.using("aac"))
            || player.capabilities.isFlying || player.isRiding() || player.isInWater() || player.isInLava()
            || player.isOnLadder() || player.isSpectator())
            return;
        double[] offsets = rules.step.using("aac")
            ? aacStepOffsets(realHeight, height) : stepPacketOffsets(realHeight, height);
        for (double offset : offsets) {
            player.sendQueue.sendPacketNoEvent(
                new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
                    startX, player.posY - realHeight + offset, startZ, false));
        }
    }

    boolean stepJump(EntityPlayerSP player, MovementInput input) {
        if (!step.isEnabled() || !step.using("hypixel") || !player.onGround || !player.isCollidedHorizontally
            || input.sneak || player.isInWater() || player.isInLava() || player.isOnLadder()
            || player.isRiding() || player.capabilities.isFlying || player.isSpectator())
            return false;
        double length = Math.hypot(input.moveForward, input.moveStrafe);
        if (length == 0) return false;
        double yaw = Math.toRadians(player.rotationYaw);
        double dx = (input.moveStrafe * Math.cos(yaw) - input.moveForward * Math.sin(yaw)) * .25 / length;
        double dz = (input.moveForward * Math.cos(yaw) + input.moveStrafe * Math.sin(yaw)) * .25 / length;
        AxisAlignedBB body = player.getEntityBoundingBox();
        AxisAlignedBB ahead = body.offset(dx, 0, dz);
        return !player.worldObj.getCollisionBoxes(ahead.offset(0, player.stepHeight, 0)).isEmpty()
            && player.worldObj.getCollisionBoxes(body.addCoord(dx, 0, dz).offset(0, 1, 0).addCoord(0, .25, 0)).isEmpty();
    }

    public static float jumpYaw(Entity entity) {
        if (entity instanceof EntityPlayerSP) {
            Features features = Features.current();
            if (features != null)
                return features.actions.jumpYaw(Minecraft.getMinecraft(), (EntityPlayerSP)entity);
        }
        return entity.rotationYaw;
    }

    public static void jump(Entity entity) {
        LocalRules rules = forLocalControl(entity);
        if (rules == null)
            return;
        if (rules.highJump.isEnabled() && !rules.highJump.using("potion"))
            entity.motionY *= rules.highJump.value() / 100d;
        LocalRules owned = forPlayer(entity);
        if (owned != null && owned.longJump.isEnabled()) {
            double angle = Math.toRadians(jumpYaw(entity)), boost = owned.longJump.value() / 100d;
            entity.motionX -= Math.sin(angle) * boost;
            entity.motionZ += Math.cos(angle) * boost;
        }
    }
}
