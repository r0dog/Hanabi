package cn.hanabi.features;

import cn.hanabi.module.Setting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.*;

final class KillAura {
    private final Feature module;
    private final Setting.Mode policy, aimPoint, cadence;
    private final Setting.Slider range, fov, turn, switchDelay, rate;
    private final Setting.Option players, creatures, swordOnly, waitForDamage, skipTeam, autoBlock, continuousBlock, throughWalls;
    private ItemStack blockingSword;
    private EntityPlayerSP blocker;
    private int resumeBlockAt;
    private final Setting.Option inInventory;

    boolean allowsScreen(Minecraft mc) {
        return mc.currentScreen == null || inInventory.get() && mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiInventory
                && mc.thePlayer != null && mc.thePlayer.openContainer == mc.thePlayer.inventoryContainer;
    }
    private EntityLivingBase locked;
    private double nextAttack;
    private int nextSwitch;

    KillAura(Feature module) {
        this.module = module;
        inInventory = module.toggle("attack_in_inventory", false);
        policy = module.choice("target_policy", "lock_target", "lock_target", "rescan", "cycle_targets");
        switchDelay = module.sliderWhen("switch_ticks", 1, 60, 12, () -> policy.get().equals("cycle_targets"));
        cadence = module.choice("attack_timing", "per_second", "per_second", "ticks");
        module.amount = module.sliderWhen("interval_ticks", 2, 20, 10, () -> cadence.get().equals("ticks"));
        rate = module.sliderWhen("attacks_per_second", 1, 20, 6, () -> cadence.get().equals("per_second"));
        aimPoint = module.choice("aim_point", "chest", "chest", "head", "closest_point");
        range = module.distance("attack_range", 1, 6, 3);
        fov = module.slider("target_fov", 15, 360, 360);
        turn = module.slider("turn_rate", 1, 180, 65);
        players = module.toggle("target_players", true);
        creatures = module.toggle("target_creatures", true);
        skipTeam = module.toggle("skip_team", true);
        throughWalls = module.toggle("through_walls", true);
        swordOnly = module.toggle("sword_only", false);
        autoBlock = module.toggle("auto_block", false);
        continuousBlock = module.optionWhen("continuous_block", true, autoBlock::get);
        waitForDamage = module.toggle("wait_hurt", false);
        module.groupSettings(
            "targeting", module.mode, policy, switchDelay, players, creatures, skipTeam, throughWalls, fov, range);
        module.groupSettings("aiming", aimPoint, turn);
        module.groupSettings("attacks", cadence, module.amount, rate, swordOnly, waitForDamage, autoBlock, continuousBlock);
    }

    void reset() {
        locked = null;
        nextAttack = 0;
        nextSwitch = 0;
        blocker = null;
        blockingSword = null;
        resumeBlockAt = 0;
    }

    boolean renderBlock(Minecraft mc, ItemStack rendered) {
        return module.isEnabled() && autoBlock.get() && continuousBlock.get() && locked != null && locked.isEntityAlive()
            && allowsScreen(mc) && mc.thePlayer != null && mc.thePlayer.isEntityAlive() && locked.worldObj == mc.theWorld
            && rendered != null && rendered == mc.thePlayer.getHeldItem() && rendered.getItem() instanceof ItemSword;
    }

    boolean holdingBlock(Minecraft mc) {
        return blocker != null && blocker == mc.thePlayer && blocker.getItemInUse() == blockingSword
            && blocker.getHeldItem() == blockingSword && blocker.isBlocking();
    }

    void releaseBlock(Minecraft mc) {
        if (blocker != null && blocker == mc.thePlayer && blocker.getItemInUse() == blockingSword
            && !mc.gameSettings.keyBindUseItem.isKeyDown())
            mc.playerController.onStoppedUsingItem(blocker);
        blocker = null;
        blockingSword = null;
    }

    void loseTarget(Minecraft mc) {
        locked = null;
        releaseBlock(mc);
    }

    void checkBlock(Minecraft mc) {
        if (blocker != null
            && (!holdingBlock(mc) || !module.isEnabled() || !autoBlock.get() || !allowsScreen(mc)
                || mc.gameSettings.keyBindUseItem.isKeyDown()))
            releaseBlock(mc);
    }

    private void raiseSword(Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        ItemStack held = player.getHeldItem();
        if (!autoBlock.get() || player.isUsingItem() || held == null || !(held.getItem() instanceof ItemSword))
            return;
        mc.playerController.sendUseItem(player, mc.theWorld, held);
        if (player.getItemInUse() == held) {
            blocker = player;
            blockingSword = held;
        }
    }

    EntityLivingBase tick(Minecraft mc, ActionRotation rotation, Predicate<EntityLivingBase> excluded) {
        EntityPlayerSP p = mc.thePlayer;
        if (swordOnly.get() && (p.getHeldItem() == null || !(p.getHeldItem().getItem() instanceof ItemSword))) {
            loseTarget(mc);
            return null;
        }
        double reach = Math.min(range.get(), mc.playerController.extendedReach() ? 6 : 3);
        Vec3 eyes = p.getPositionEyes(1);
        // The angle chosen now leaves with this tick's movement packet, from the position after that movement.
        Vec3 aimEyes = eyes.addVector(p.posX - p.lastTickPosX, p.posY - p.lastTickPosY, p.posZ - p.lastTickPosZ);
        DisplayFeatures display = mc.getHanabi().features().display;
        Vec3 view = ActionRotation.direction(display.yaw(p.rotationYaw), display.pitch(p.rotationPitch));
        List<Candidate> candidates = new ArrayList<>();
        AxisAlignedBB region = p.getEntityBoundingBox().expand(reach, reach, reach);
        for (EntityLivingBase e : mc.theWorld.getEntitiesWithinAABB(EntityLivingBase.class, region)) {
            if (e == p || e == p.ridingEntity || !e.isEntityAlive() || !e.canBeCollidedWith() || e.isInvisible()
                || e instanceof EntityArmorStand || excluded.test(e) || (skipTeam.get() && p.isOnSameTeam(e)))
                continue;
            if (e instanceof EntityPlayer ? !players.get() || ((EntityPlayer) e).isSpectator() : !creatures.get())
                continue;
            AxisAlignedBB box = e.getEntityBoundingBox();
            Vec3 point = point(aimEyes, box);
            double distance = eyes.squareDistanceTo(point);
            if (distance > reach * reach
                || (!throughWalls.get() && mc.theWorld.rayTraceBlocks(eyes, point, false, true, false) != null))
                continue;
            double angle = Math.toDegrees(
                Math.acos(MathHelper.clamp_double(view.dotProduct(point.subtract(eyes).normalize()), -1, 1)));
            if (angle > fov.get() * .5)
                continue;
            double score = module.using("lowest_health") ? e.getHealth()
                : module.using("crosshair_angle")        ? angle
                                                         : distance;
            candidates.add(new Candidate(e, point, score, distance));
        }
        candidates.sort(Comparator.comparingDouble((Candidate c) -> c.score)
                .thenComparingDouble(c -> c.distance)
                .thenComparingInt(c -> c.entity.getEntityId()));
        Candidate best = candidates.isEmpty() ? null : candidates.get(0);
        if (!policy.get().equals("rescan")) {
            for (int i = 0; i < candidates.size(); i++) {
                if (candidates.get(i).entity != locked)
                    continue;
                best = policy.get().equals("cycle_targets") && p.ticksExisted >= nextSwitch
                    ? candidates.get((i + 1) % candidates.size())
                    : candidates.get(i);
                break;
            }
        }
        if (best != null && best.entity != locked)
            nextSwitch = p.ticksExisted + switchDelay.get().intValue();
        locked = best == null ? null : best.entity;
        if (best == null) {
            rotation.discardPending(ActionRotation.Task.KILLAURA);
            loseTarget(mc);
            return null;
        }
        Feature rotationSettings = mc.getHanabi().features().actions.rotation;
        float turnLimit = turn.get().floatValue();
        if (rotationSettings.isEnabled()) turnLimit = Math.min(turnLimit, rotationSettings.value());
        rotation.face(p, best.point, turnLimit, ActionRotation.Task.KILLAURA);
        EntityLivingBase target = locked;
        // Planning runs from afterInput; the queued callbacks run after the world update has advanced ticksExisted.
        // Judge the guard window by that later tick, otherwise the tick an attack falls due raises the sword (C08)
        // right before the callback releases it (C07) and attacks: C08, C07, C0A, C02 in one movement window.
        int actionTick = p.ticksExisted + 1;
        boolean duringGuard = autoBlock.get() && actionTick < nextAttack;
        if (resumeBlockAt > 0 && actionTick >= resumeBlockAt) {
            if (duringGuard)
                rotation.beforeMovement(ActionRotation.Task.KILLAURA, () -> raiseSword(mc));
            resumeBlockAt = 0;
        }
        if (duringGuard) {
            ItemStack held = p.getHeldItem();
            if (held != null && held.getItem() instanceof ItemSword && !p.isUsingItem())
                rotation.beforeMovement(ActionRotation.Task.KILLAURA, () -> raiseSword(mc));
        }
        Runnable attack = () -> {
            if (!module.isEnabled() || !allowsScreen(mc) || !target.isEntityAlive() || (p.isUsingItem() && !holdingBlock(mc)))
                return;
            boolean attacked = p.ticksExisted >= nextAttack
                && (!waitForDamage.get() || target.hurtResistantTime <= target.maxHurtResistantTime / 2)
                && firstHit(mc, target, reach);
            if (attacked) {
                // Mirror vanilla: stop using (C07), swing (C0A), then attack (C02). Re-blocking here would put a
                // use-item packet directly after the attack in the same window, so defer it to a later tick.
                releaseBlock(mc);
                p.swingItem();
                mc.getHanabi().knives().awaitAutoHit(mc, target);
                mc.playerController.attackEntity(p, target);
                resumeBlockAt = p.ticksExisted + 1;
                double interval = cadence.get().equals("per_second") ? 20d / rate.get() : module.value();
                nextAttack = (nextAttack <= p.ticksExisted - 1 ? p.ticksExisted : nextAttack) + interval;
            } else {
                if (duringGuard)
                    raiseSword(mc);
            }
        };
        // With sync, attack whenever the angle the server already holds reaches the target. Waiting for a settled
        // angle never ends while either player strafes, which left the aura attacking only at direction changes.
        if (rotation.syncEnabled())
            rotation.withSentRotation(ActionRotation.Task.KILLAURA, attack);
        else
            rotation.afterMovement(ActionRotation.Task.KILLAURA, best.point, turnLimit, attack);
        return locked;
    }

    private Vec3 point(Vec3 eyes, AxisAlignedBB box) {
        if (aimPoint.get().equals("closest_point")) {
            return new Vec3(inset(eyes.xCoord, box.minX, box.maxX), inset(eyes.yCoord, box.minY, box.maxY),
                inset(eyes.zCoord, box.minZ, box.maxZ));
        }
        return new Vec3((box.minX + box.maxX) * .5,
            box.minY + (box.maxY - box.minY) * (aimPoint.get().equals("head") ? .85 : .62),
            (box.minZ + box.maxZ) * .5);
    }

    private static double inset(double pos, double min, double max) {
        double margin = Math.min(.03, (max - min) * .25);
        return MathHelper.clamp_double(pos, min + margin, max - margin);
    }

    /** The first collidable entity on the actual character ray must be the selected target. */
    private boolean firstHit(Minecraft mc, EntityLivingBase target, double reach) {
        EntityPlayerSP p = mc.thePlayer;
        ActionRotation rotation = mc.getHanabi().features().viewRotation;
        if (!rotation.syncEnabled())
            return ActionRaycast.firstEntity(p, p.getPositionEyes(1), rayEnd(mc, p.getPositionEyes(1), p.getLook(1), reach))
                == target;
        // The attack precedes this tick's movement packet, so the server judges it with the last angle and position
        // it received. Test that ray against the target where it is now or where it was when the angle was chosen.
        Vec3 eyes = rotation.sentEyes(p);
        float[] angle = rotation.sentRotation(p);
        if (eyes == null || angle == null)
            return false;
        Vec3 end = rayEnd(mc, eyes, ActionRotation.direction(angle[0], angle[1]), reach);
        if (ActionRaycast.firstEntity(p, eyes, end) == target)
            return true;
        double border = target.getCollisionBorderSize();
        AxisAlignedBB aimed = target.getEntityBoundingBox()
            .offset(target.lastTickPosX - target.posX, target.lastTickPosY - target.posY,
                target.lastTickPosZ - target.posZ)
            .expand(border, border, border);
        return aimed.isVecInside(eyes) || aimed.calculateIntercept(eyes, end) != null;
    }

    private Vec3 rayEnd(Minecraft mc, Vec3 eyes, Vec3 d, double reach) {
        Vec3 end = eyes.addVector(d.xCoord * reach, d.yCoord * reach, d.zCoord * reach);
        if (!throughWalls.get()) {
            MovingObjectPosition wall = mc.theWorld.rayTraceBlocks(eyes, end, false, true, false);
            if (wall != null) end = wall.hitVec;
        }
        return end;
    }

    private static final class Candidate {
        final EntityLivingBase entity;
        final Vec3 point;
        final double score, distance;

        Candidate(EntityLivingBase entity, Vec3 point, double score, double distance) {
            this.entity = entity;
            this.point = point;
            this.score = score;
            this.distance = distance;
        }
    }
}
