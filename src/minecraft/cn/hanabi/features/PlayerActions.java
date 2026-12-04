package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.platform.Mouse;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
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
    public final Feature keepSprint = add("keepsprint", COMBAT);
    private final cn.hanabi.module.Setting.Slider keepSpeed = keepSprint.slider("keep_speed", 60, 100, 100);
    private final cn.hanabi.module.Setting.Option keepSprinting = keepSprint.toggle("keep_sprinting", true);
    public final Feature voidGuard = add("antivoid", MOVEMENT).modes("void_brake", "void_brake", "guard_rescue", "guard_only");
    final cn.hanabi.module.Setting.Slider voidDistance = voidGuard.sliderWhen("fall_distance", 2, 12, 2,
        () -> voidGuard.using("guard_rescue"));
    private final cn.hanabi.module.Setting.Slider motionDistance = voidGuard.sliderWhen("motion_distance", 4, 10, 5,
        () -> voidGuard.using("void_brake"));
    private final cn.hanabi.module.Setting.Option voidOnly = voidGuard.optionWhen("only_void", true,
        () -> voidGuard.using("void_brake"));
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
    public final Feature invMove = add("inventorymove", MOVEMENT);
    private final cn.hanabi.module.Setting.Slider orbitRadius = strafe.distance("orbit_radius", 0, 5, 3);
    private final cn.hanabi.module.Setting.Option requireSpeed = strafe.toggle("require_speed", false);
    private EntityLivingBase orbitTarget;
    private boolean reverseOrbit;
    private int lastOrbitKey;
    private final cn.hanabi.module.Setting.Mode movementFix =
        rotation.choice("movement_fix", "always", "always", "ground_only", "off");
    private final cn.hanabi.module.Setting.Slider minAge =
        antiBot.sliderWhen("minimum_age", 1, 100, 20, () -> antiBot.using("age_and_tab"));
    private final KillAura combat = new KillAura(aura);
    private final cn.hanabi.module.Setting.Slider recast = fish.slider("interval_ticks", 4, 60, 16);
    private static final String END_MESSAGES = "Game Over|Victory!|Defeat!|游戏结束";
    private final cn.hanabi.module.Setting.Text ggTriggers = gg.textControl("end_messages", END_MESSAGES);
    private final cn.hanabi.module.Setting.Text queueTriggers = queue.textControl("end_messages", END_MESSAGES);
    private EntityLivingBase auraTarget;

    void clearCombatTarget() {
        auraTarget = null;
    }

    EntityLivingBase combatTarget() {
        return aura.isEnabled() && auraTarget != null && auraTarget.isEntityAlive() ? auraTarget : null;
    }
    private int lastAttack, nextFish;
    private boolean middleDown;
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
        clearCombatTarget();
        orbitTarget = null;
        combat.reset();
        lastAttack = -100;
        nextFish = 0;
        middleDown = false;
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
            clearCombatTarget();
            combat.loseTarget(mc);
            return;
        }
        boolean aiming = aim.isEnabled()
            && (!aim.using("bow_only") || (p.getHeldItem() != null && p.getHeldItem().getItem() == Items.bow));
        if (aura.isEnabled() && available && !bridging) {
            auraTarget = combat.tick(mc, actionRotation,
                e
                -> friendly(mc, e)
                    || (e instanceof EntityPlayer && antiBot.isEnabled()
                        && (mc.getNetHandler().getPlayerInfo(e.getUniqueID()) == null
                            || (antiBot.using("age_and_tab") && e.ticksExisted < minAge.get()))));
        } else {
            combat.loseTarget(mc);
        }
        EntityLivingBase target = !aura.isEnabled() && !bridging && (aiming || rotation.isEnabled())
            ? nearest(mc, aiming ? aim.value() : 8) : null;
        if (target != null) {
            double dx = target.posX - p.posX, dz = target.posZ - p.posZ;
            double dy = target.posY + target.getEyeHeight() - p.posY - p.getEyeHeight();
            if (aim.isEnabled() && p.getHeldItem() != null && p.getHeldItem().getItem() == Items.bow) {
                double flight = Math.hypot(dx, dz) / 3;
                dx += (target.posX - target.lastTickPosX) * flight;
                dz += (target.posZ - target.lastTickPosZ) * flight;
                dy += .025 * flight * flight;
            }
            actionRotation.aimAt(p, p.getPositionEyes(1).addVector(dx, dy, dz),
                rotation.isEnabled() ? rotation.value() : 18, ActionRotation.Task.AIM);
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

    public boolean supportsInventoryMove(GuiScreen screen) {
        return invMove.isEnabled() && screen != null && !(screen instanceof GuiChat);
    }

    public void restoreMovementKeys(GameSettings settings) {
        for (KeyBinding binding : new KeyBinding[] {settings.keyBindForward, settings.keyBindBack,
            settings.keyBindLeft, settings.keyBindRight, settings.keyBindJump, settings.keyBindSneak, settings.keyBindSprint})
            KeyBinding.setKeyBindState(binding.getKeyCode(), GameSettings.isKeyDown(binding));
    }

    public float move(Minecraft mc, MovementInput input) {
        if (mc.getHanabi().features().display.freecam.isEnabled()) {
            input.moveForward = input.moveStrafe = 0;
            input.jump = input.sneak = false;
            return input.moveForward;
        }
        if (mc.currentScreen != null) {
            GuiScreen screen = mc.currentScreen;
            if (supportsInventoryMove(screen)) {
                GameSettings s = mc.gameSettings;
                input.moveForward = key(s.keyBindForward) - key(s.keyBindBack);
                input.moveStrafe = key(s.keyBindLeft) - key(s.keyBindRight);
                input.jump = GameSettings.isKeyDown(s.keyBindJump);
                input.sneak = GameSettings.isKeyDown(s.keyBindSneak);
                if (input.sneak) {
                    input.moveForward *= .3f;
                    input.moveStrafe *= .3f;
                }
            } else if (invMove.isEnabled() && screen instanceof GuiChat) {
                input.moveForward = input.moveStrafe = 0;
                input.jump = input.sneak = false;
            }
            return input.moveForward;
        }
        EntityPlayerSP p = mc.thePlayer;
        if (walk.isEnabled() && (!walk.using("ground_only") || p.onGround) && input.moveForward == 0
            && !input.sneak)
            input.moveForward = 1;
        float forwardIntent = input.moveForward;
        EntityLivingBase target = combatTarget();
        if (strafe.isEnabled() && target != null && (!requireSpeed.get() || mc.getHanabi().features().rules.speed.isEnabled())) {
            orbit(mc, p, target, input);
            forwardIntent = input.moveForward;
        } else {
            orbitTarget = null;
            ActionRotation action = mc.getHanabi().features().viewRotation;
            if (action.active() && movementFixApplies(p)) {
                float view = mc.getHanabi().features().display.yaw(p.rotationYaw);
                double a = Math.toRadians(p.rotationYaw - view);
                float f = input.moveForward, s = input.moveStrafe;
                input.moveForward = (float) (f * Math.cos(a) - s * Math.sin(a));
                input.moveStrafe = (float) (s * Math.cos(a) + f * Math.sin(a));
            }
        }
        boolean moving = input.moveForward != 0 || input.moveStrafe != 0;
        if (jump.isEnabled() && (!jump.using("obstacle") || p.isCollidedHorizontally) && moving && p.onGround
            && !input.sneak)
            input.jump = true;
        boolean guardEdge = voidGuard.isEnabled() && !voidGuard.using("void_brake");
        if ((parkour.isEnabled() || guardEdge) && moving && p.onGround && !input.sneak) {
            double yaw = Math.toRadians(p.rotationYaw);
            double x = (-Math.sin(yaw) * input.moveForward + Math.cos(yaw) * input.moveStrafe) * .55;
            double z = (Math.cos(yaw) * input.moveForward + Math.sin(yaw) * input.moveStrafe) * .55;
            AxisAlignedBB foot = p.getEntityBoundingBox().offset(x, -.55, z);
            if (mc.theWorld.getCollidingBoundingBoxes(p, foot).isEmpty()) {
                if (guardEdge && VoidRescue.aboveVoid(mc.theWorld, p.getEntityBoundingBox().offset(x, 0, z))) {
                    input.sneak = true;
                    input.moveForward = input.moveStrafe = forwardIntent = 0;
                } else if (parkour.isEnabled() && (!parkour.using("sprint_only") || p.isSprinting()))
                    input.jump = true;
            }
        }
        if (mc.getHanabi().features().rules.stepJump(p, input)) input.jump = true;
        return mc.getHanabi().features().building.bridgeInput(mc, input, forwardIntent);
    }

    private void orbit(Minecraft mc, EntityPlayerSP player, EntityLivingBase target, MovementInput input) {
        if (orbitTarget != target) {
            orbitTarget = target;
            reverseOrbit = false;
            lastOrbitKey = 0;
        }
        double x = target.posX - player.posX, z = target.posZ - player.posZ;
        double angle = Math.atan2(z, x);
        double radial = MathHelper.clamp_double(Math.hypot(x, z) - orbitRadius.get(), -1, 1);
        int defaultSide = strafe.using("clockwise") ? 1 : -1;
        int key = Boolean.compare(mc.gameSettings.keyBindLeft.isKeyDown(), mc.gameSettings.keyBindRight.isKeyDown());
        if (key != 0 && key != lastOrbitKey) {
            double view = Math.toRadians(mc.getHanabi().features().display.yaw(player.rotationYaw));
            int leftSide = Math.sin(view - angle) > .001 ? 1 : -1;
            reverseOrbit = key * leftSide != defaultSide;
        }
        lastOrbitKey = key;
        int side = reverseOrbit ? -defaultSide : defaultSide;
        double lookAhead = Math.max(1.6, Math.min(3, Math.hypot(player.motionX, player.motionZ) + .6));
        if (!orbitPathClear(player, player.motionX, player.motionZ))
            player.motionX = player.motionZ = 0;
        for (int attempt = 0; attempt < 2; attempt++, side = -side) {
            double dx = Math.cos(angle) * radial - Math.sin(angle) * side;
            double dz = Math.sin(angle) * radial + Math.cos(angle) * side;
            double scale = lookAhead / Math.hypot(dx, dz);
            if (!orbitPathClear(player, dx * scale, dz * scale)) continue;
            if (attempt == 1) reverseOrbit = !reverseOrbit;
            double yaw = Math.toRadians(player.rotationYaw);
            input.moveForward = (float)(dz * Math.cos(yaw) - dx * Math.sin(yaw));
            input.moveStrafe = (float)(dx * Math.cos(yaw) + dz * Math.sin(yaw));
            return;
        }
        player.motionX = player.motionZ = 0;
        input.moveForward = input.moveStrafe = 0;
    }

    private static boolean orbitPathClear(EntityPlayerSP player, double dx, double dz) {
        double distance = Math.hypot(dx, dz);
        if (distance < .001) return true;
        if (distance > 4) return false;
        int steps = (int)Math.ceil(distance / .35);
        AxisAlignedBB box = player.getEntityBoundingBox();
        double y = box.minY;
        double step = player.onGround && !player.isCollidedHorizontally ? player.stepHeight : 0;
        AxisAlignedBB body = new AxisAlignedBB(box.minX, y + step, box.minZ, box.maxX, box.maxY, box.maxZ);
        for (int i = 1; i <= steps; i++) {
            double offsetX = dx * i / steps, offsetZ = dz * i / steps;
            double x = player.posX + offsetX, z = player.posZ + offsetZ;
            if (!player.worldObj.isBlockLoaded(new BlockPos(x, 64, z), false)) return false;
            if (!player.worldObj.getCollisionBoxes(body.offset(offsetX, 0, offsetZ)).isEmpty()) return false;
            if (player.worldObj.isBlockFullCube(new BlockPos(x, y - .01, z))) continue;
            AxisAlignedBB feet = new AxisAlignedBB(x - .01, y, z - .01, x + .01, y + .01, z + .01);
            if (VoidRescue.aboveVoid(player.worldObj, feet)) return false;
        }
        return true;
    }

    boolean awaitingVoidRescue(EntityPlayerSP player) {
        return voidGuard.isEnabled() && voidGuard.using("guard_rescue") && !player.onGround && player.motionY < 0
            && !player.capabilities.isFlying && !player.isRiding() && !player.isSpectator() && player.isEntityAlive()
            && LocalRules.forPlayer(player) != null && VoidRescue.aboveVoid(player.worldObj, player.getEntityBoundingBox());
    }

    public double voidFallMotion(EntityPlayerSP player, double dy) {
        if (dy >= 0 || !voidGuard.isEnabled() || !voidGuard.using("void_brake") || player.onGround
            || player.getVoidBrakeDescent() <= motionDistance.get()
            || player.capabilities.isFlying || player.isRiding()
            || player.isSpectator() || !player.isEntityAlive() || Features.current().rules.flight.isEnabled())
            return dy;
        if (voidOnly.get() && !VoidRescue.aboveVoid(player.worldObj, player.getEntityBoundingBox()))
            return dy;
        player.motionY = 0;
        return 0;
    }

    private boolean movementFixApplies(EntityPlayerSP player) {
        Features features = Features.current();
        if (features != null && features.rules.speed.isEnabled() && features.rules.speed.using("legit"))
            return true;
        String mode = movementFix.get();
        return mode.equals("always") || (mode.equals("ground_only") && player.onGround);
    }

    /**
     * Replaces vanilla's post-hit slowdown for the local player. Returns false on the server copy or when the module
     * is off so the caller keeps vanilla behaviour.
     */
    public boolean handleKeepSprint(EntityPlayer player) {
        if (!(player instanceof EntityPlayerSP) || !keepSprint.isEnabled())
            return false;
        double retained = keepSpeed.get() / 100d;
        player.motionX *= retained;
        player.motionZ *= retained;
        if (!keepSprinting.get())
            player.setSprinting(false);
        return true;
    }

    public boolean wantsSprint(Minecraft mc) {
        if (supportsInventoryMove(mc.currentScreen) && GameSettings.isKeyDown(mc.gameSettings.keyBindSprint)) return true;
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
