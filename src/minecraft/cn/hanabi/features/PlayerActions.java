package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.platform.Mouse;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;

public final class PlayerActions extends FeatureGroup {
    public final Feature aura =
        add("killaura", COMBAT).modes("nearest", "nearest", "lowest_health", "crosshair_angle");
    public final Feature antiBot = add("antibot", COMBAT).modes("tab_list", "tab_list", "age_and_tab");
    public final Feature aim =
        add("aimassist", COMBAT).modes("tracking", "tracking", "bow_only").range("radius", 2, 48, 12);
    public final Feature strafe =
        add("targetstrafe", MOVEMENT).modes("clockwise", "clockwise", "counterclockwise");
    public final Feature rotation = add("rotationcomponent", COMBAT).range("turn_rate", 1, 90, 12);
    public final Feature moveFix = add("movementfix", MOVEMENT).modes("continuous", "continuous", "cardinal");
    public final Feature voidGuard = add("antivoid", MOVEMENT).modes("guard_rescue", "guard_rescue", "guard_only");
    public final Feature parkour = add("parkour", MOVEMENT).modes("moving", "moving", "sprint_only");
    public final Feature sprint = add("sprint", MOVEMENT).modes("auto", "auto", "forward_key");
    public final Feature autoClick =
        add("autoclicker", COMBAT).modes("any_hit", "any_hit", "entity_only").range("interval_ticks", 2, 20, 4);
    public final Feature safeWalk =
        add("safewalk", MOVEMENT).modes("always", "always", "holding_blocks", "sneak_key");
    public final Feature respawn = add("autorespawn", PLAYER).range("delay_ticks", 2, 100, 20);
    public final Feature middleFriend = add("middleclickfriend", PLAYER).text("friends", "");
    public final Feature walk = add("autowalk", MOVEMENT).modes("always", "always", "ground_only");
    public final Feature fish = add("autofish", PLAYER).modes("cast_reel", "cast_reel", "reel_only");
    public final Feature gg = add("autogg", PLAYER).text("message", "gg");
    public final Feature reconnect = add("autoreconnect", PLAYER).range("delay_seconds", 2, 60, 8);
    public final Feature jump = add("autojump", MOVEMENT).modes("moving", "moving", "obstacle");
    public final Feature bow = add("autobow", COMBAT).range("draw_ticks", 4, 20, 20);
    public final Feature autoFriend = add("autofriend", PLAYER).modes("team", "team", "team_or_named");
    public final Feature queue = add("autoqueue", PLAYER).text("command", "/playagain");
    public final Feature invMove =
        add("inventorymove", MOVEMENT).modes("inventory_only", "inventory_only", "containers");
    private final cn.hanabi.module.Setting.Slider orbitRadius = strafe.slider("orbit_radius", 1, 6, 3);
    private final cn.hanabi.module.Setting.Slider minAge =
        antiBot.sliderWhen("minimum_age", 1, 100, 20, () -> antiBot.using("age_and_tab"));
    private final KillAura combat = new KillAura(aura);
    private final cn.hanabi.module.Setting.Slider recast = fish.slider("interval_ticks", 4, 60, 16);
    private static final String END_MESSAGES = "Game Over|Victory!|Defeat!|游戏结束";
    private final cn.hanabi.module.Setting.Text ggTriggers = gg.textControl("end_messages", END_MESSAGES);
    private final cn.hanabi.module.Setting.Text queueTriggers = queue.textControl("end_messages", END_MESSAGES);
    private EntityLivingBase target;
    EntityLivingBase combatTarget() {
        return aura.isEnabled() ? target : null;
    }
    private int lastAttack, nextFish;
    private boolean middleDown;
    private float yawCorrection;
    private long lastEnd;
    private EntityPlayerSP life;

    public boolean holdingBlock(Minecraft mc) {
        return combat.holdingBlock(mc);
    }
    void releaseBlock(Minecraft mc) {
        combat.releaseBlock(mc);
    }
    void checkBlock(Minecraft mc) {
        combat.checkBlock(mc);
    }

    void reset(Minecraft mc) {
        target = null;
        combat.reset();
        lastAttack = -100;
        nextFish = 0;
        middleDown = false;
        yawCorrection = 0;
        lastEnd = 0;
        life = mc.thePlayer;
    }

    private boolean friendly(Minecraft mc, EntityLivingBase entity) {
        if (!(entity instanceof EntityPlayer))
            return false;
        if (autoFriend.isEnabled()
            && (mc.thePlayer.isOnSameTeam(entity)
                || (autoFriend.using("team_or_named") && entity.hasCustomName())))
            return true;
        for (String name : middleFriend.text.get().split(","))
            if (entity.getName().equalsIgnoreCase(name.trim()))
                return true;
        return false;
    }

    private EntityLivingBase nearest(Minecraft mc, double range) {
        EntityLivingBase result = null;
        double best = Double.POSITIVE_INFINITY;
        for (Entity e : mc.theWorld.loadedEntityList) {
            if (e == mc.thePlayer || !(e instanceof EntityLivingBase)
                || e instanceof net.minecraft.entity.item.EntityArmorStand || !e.isEntityAlive()
                || e.isInvisible())
                continue;
            EntityLivingBase living = (EntityLivingBase) e;
            if (friendly(mc, living) || !mc.thePlayer.canEntityBeSeen(living))
                continue;
            if (e instanceof EntityPlayer
                && (((EntityPlayer) e).isSpectator()
                    || (antiBot.isEnabled() && mc.getNetHandler().getPlayerInfo(e.getUniqueID()) == null)))
                continue;
            double d = mc.thePlayer.getDistanceSqToEntity(e);
            if (d > range * range)
                continue;
            if (antiBot.isEnabled() && antiBot.using("age_and_tab") && e instanceof EntityPlayer
                && e.ticksExisted < minAge.get())
                continue;
            if (d < best) {
                best = d;
                result = living;
            }
        }
        return result;
    }

    void tick(Minecraft mc, boolean available, boolean bridging, ActionRotation actionRotation) {
        EntityPlayerSP p = mc.thePlayer;
        if (life != p)
            reset(mc);
        boolean down = Mouse.isButtonDown(2);
        if (middleFriend.isEnabled() && mc.currentScreen == null && down && !middleDown
            && mc.objectMouseOver != null && mc.objectMouseOver.entityHit instanceof EntityPlayer) {
            String name = mc.objectMouseOver.entityHit.getName();
            List<String> names = new ArrayList<>(Arrays.asList(middleFriend.text.get().split(",")));
            names.remove("");
            if (!names.removeIf(name::equalsIgnoreCase))
                names.add(name);
            middleFriend.text.set(String.join(",", names));
            mc.getHanabi().config().save();
        }
        middleDown = down;
        if (mc.currentScreen != null || !p.isEntityAlive() || p.isSpectator()
            || mc.getHanabi().features().display.freecam.isEnabled()) {
            target = null;
            combat.loseTarget(mc);
            yawCorrection = 0;
            return;
        }
        boolean aiming = aim.isEnabled()
            && (!aim.using("bow_only") || (p.getHeldItem() != null && p.getHeldItem().getItem() == Items.bow));
        if (aura.isEnabled() && available && !bridging) {
            target = combat.tick(mc, actionRotation,
                e
                -> friendly(mc, e)
                    || (e instanceof EntityPlayer && antiBot.isEnabled()
                        && (mc.getNetHandler().getPlayerInfo(e.getUniqueID()) == null
                            || (antiBot.using("age_and_tab") && e.ticksExisted < minAge.get()))));
        } else {
            combat.loseTarget(mc);
            target = !bridging && !aura.isEnabled() && (aiming || strafe.isEnabled() || rotation.isEnabled())
                ? nearest(mc,
                      aiming                     ? aim.value()
                          : rotation.isEnabled() ? 8
                                                 : orbitRadius.get() + 2)
                : null;
        }
        yawCorrection = 0;
        if (!aura.isEnabled() && !bridging && target != null && (rotation.isEnabled() || aiming)) {
            actionRotation.release();
            double dx = target.posX - p.posX, dz = target.posZ - p.posZ;
            double dy = target.posY + target.getEyeHeight() - p.posY - p.getEyeHeight();
            if (aim.isEnabled() && p.getHeldItem() != null && p.getHeldItem().getItem() == Items.bow) {
                double flight = Math.hypot(dx, dz) / 3;
                dx += (target.posX - target.lastTickPosX) * flight;
                dz += (target.posZ - target.lastTickPosZ) * flight;
                dy += .025 * flight * flight;
            }
            float desired = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
            float limit = rotation.isEnabled() ? rotation.value() : 18;
            yawCorrection =
                MathHelper.clamp_float(MathHelper.wrapAngleTo180_float(desired - p.rotationYaw), -limit, limit);
            p.rotationYaw += yawCorrection;
            float desiredPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
            p.rotationPitch += MathHelper.clamp_float(desiredPitch - p.rotationPitch, -limit, limit);
        }
        if (!bridging && autoClick.isEnabled() && mc.gameSettings.keyBindAttack.isKeyDown()
            && p.ticksExisted - lastAttack >= autoClick.value() && !p.isUsingItem()
            && (!autoClick.using("entity_only")
                || (mc.objectMouseOver != null && mc.objectMouseOver.entityHit != null))) {
            KeyBinding.onTick(mc.gameSettings.keyBindAttack.getKeyCode());
            lastAttack = p.ticksExisted;
        }
        if (bridging || actionRotation.handlingAction())
            return;
        ItemStack held = p.getHeldItem();
        if (bow.isEnabled() && p.isUsingItem() && p.getItemInUse().getItem() == Items.bow
            && p.getItemInUseDuration() >= bow.value())
            mc.playerController.onStoppedUsingItem(p);
        if (fish.isEnabled() && held != null && held.getItem() == Items.fishing_rod
            && p.ticksExisted >= nextFish) {
            if (p.fishEntity == null ? fish.using("cast_reel")
                                     : p.fishEntity.caughtEntity != null
                        || (p.fishEntity.isInWater() && p.fishEntity.motionY < -.05)) {
                mc.playerController.sendUseItem(p, mc.theWorld, held);
                nextFish = p.ticksExisted + recast.get().intValue();
            }
        }
    }

    public float move(Minecraft mc, MovementInput input) {
        if (mc.getHanabi().features().display.freecam.isEnabled()) {
            input.moveForward = input.moveStrafe = 0;
            input.jump = input.sneak = false;
            return input.moveForward;
        }
        if (mc.currentScreen != null) {
            if (invMove.isEnabled()
                && (mc.currentScreen instanceof GuiInventory
                    || (invMove.using("containers")
                        && mc.currentScreen instanceof net.minecraft.client.gui.inventory.GuiChest))) {
                GameSettings s = mc.gameSettings;
                input.moveForward = key(s.keyBindForward) - key(s.keyBindBack);
                input.moveStrafe = key(s.keyBindLeft) - key(s.keyBindRight);
                input.jump = GameSettings.isKeyDown(s.keyBindJump);
            }
            return input.moveForward;
        }
        EntityPlayerSP p = mc.thePlayer;
        if (walk.isEnabled() && (!walk.using("ground_only") || p.onGround) && input.moveForward == 0
            && !input.sneak)
            input.moveForward = 1;
        float forwardIntent = input.moveForward;
        if (strafe.isEnabled() && target != null) {
            double angle = Math.atan2(target.posZ - p.posZ, target.posX - p.posX) - Math.toRadians(p.rotationYaw);
            double radial = MathHelper.clamp_double(p.getDistanceToEntity(target) - orbitRadius.get(), -1, 1);
            int side = strafe.using("clockwise") ? 1 : -1;
            input.moveForward = (float) (Math.sin(angle) * radial + Math.cos(angle) * side);
            input.moveStrafe = (float) (Math.cos(angle) * radial - Math.sin(angle) * side);
            forwardIntent = input.moveForward;
        } else {
            ActionRotation action = mc.getHanabi().features().viewRotation;
            float correction = action.active() ? p.rotationYaw - action.yaw(p.rotationYaw)
                : moveFix.isEnabled()          ? yawCorrection
                                               : 0;
            double a = Math.toRadians(correction);
            float f = input.moveForward, s = input.moveStrafe;
            input.moveForward = (float) (f * Math.cos(a) - s * Math.sin(a));
            input.moveStrafe = (float) (s * Math.cos(a) + f * Math.sin(a));
            if (correction != 0 && !action.active() && moveFix.using("cardinal")) {
                input.moveForward = Math.round(input.moveForward);
                input.moveStrafe = Math.round(input.moveStrafe);
            }
        }
        boolean moving = input.moveForward != 0 || input.moveStrafe != 0;
        if (jump.isEnabled() && (!jump.using("obstacle") || p.isCollidedHorizontally) && moving && p.onGround
            && !input.sneak)
            input.jump = true;
        if ((parkour.isEnabled() || voidGuard.isEnabled()) && moving && p.onGround && !input.sneak) {
            double yaw = Math.toRadians(p.rotationYaw);
            double x = (-Math.sin(yaw) * input.moveForward + Math.cos(yaw) * input.moveStrafe) * .55;
            double z = (Math.cos(yaw) * input.moveForward + Math.sin(yaw) * input.moveStrafe) * .55;
            AxisAlignedBB foot = p.getEntityBoundingBox().offset(x, -.55, z);
            if (mc.theWorld.getCollidingBoundingBoxes(p, foot).isEmpty()) {
                if (voidGuard.isEnabled()
                    && mc.theWorld.getCollidingBoundingBoxes(p, foot.addCoord(0, -Math.max(0, p.posY), 0))
                        .isEmpty()) {
                    input.sneak = true;
                    input.moveForward = input.moveStrafe = forwardIntent = 0;
                } else if (parkour.isEnabled() && (!parkour.using("sprint_only") || p.isSprinting()))
                    input.jump = true;
            }
        }
        return mc.getHanabi().features().building.bridgeInput(mc, input, forwardIntent);
    }

    public boolean wantsSprint(Minecraft mc) {
        return sprint.isEnabled() && (!sprint.using("forward_key") || mc.gameSettings.keyBindForward.isKeyDown());
    }

    public boolean guardsEdge(EntityPlayer p) {
        Features features = Features.current();
        if (features != null && features.building.guardsEdge() && !features.display.freecam.isEnabled())
            return true;
        if (!safeWalk.isEnabled())
            return false;
        if (safeWalk.using("holding_blocks"))
            return p.getHeldItem() != null && p.getHeldItem().getItem() instanceof net.minecraft.item.ItemBlock;
        return !safeWalk.using("sneak_key") || Minecraft.getMinecraft().gameSettings.keyBindSneak.isKeyDown();
    }

    public void deathScreen(Minecraft mc, int elapsed) {
        if (respawn.isEnabled() && elapsed >= respawn.value() && mc.thePlayer != null
            && !mc.theWorld.getWorldInfo().isHardcoreModeEnabled()) {
            mc.thePlayer.respawnPlayer();
            mc.displayGuiScreen(null);
        }
    }

    private static int key(KeyBinding key) {
        return GameSettings.isKeyDown(key) ? 1 : 0;
    }

    static boolean matchesMessage(String line, String triggers) {
        for (String trigger : triggers.split("\\|")) {
            String match = trigger.trim();
            if (!match.isEmpty() && match.equalsIgnoreCase(line))
                return true;
        }
        return false;
    }

    public void serverMessage(Minecraft mc, String text) {
        if (!gg.isEnabled() && !queue.isEnabled())
            return;
        String line = EnumChatFormatting.getTextWithoutFormattingCodes(text).trim().toLowerCase(Locale.ROOT);
        boolean sendGG = gg.isEnabled() && matchesMessage(line, ggTriggers.get());
        boolean sendQueue = queue.isEnabled() && matchesMessage(line, queueTriggers.get());
        if (!sendGG && !sendQueue)
            return;
        long now = System.currentTimeMillis();
        if (now - lastEnd < 15000 || mc.thePlayer == null)
            return;
        lastEnd = now;
        if (sendGG && !gg.text.get().trim().isEmpty())
            mc.thePlayer.sendChatMessage(gg.text.get().trim());
        if (sendQueue && queue.text.get().startsWith("/"))
            mc.thePlayer.sendChatMessage(queue.text.get());
    }
}
