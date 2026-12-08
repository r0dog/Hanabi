package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.MOVEMENT;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;

/** Actions performed through vanilla abilities and ordinary hotbar interactions. */
public final class MultiplayerAbilities extends FeatureGroup {
    public final Feature blink = add("blink", MOVEMENT).modes("pearl", "pearl", "server_blink");
    private final LocalRules rules;
    private final Setting.Slider fallDistance;
    private final Setting.Option lookDown;
    private boolean wasAllowed, startedFlight, handledFall, turnedDown;

    MultiplayerAbilities(LocalRules rules) {
        this.rules = rules;
        fallDistance =
            rules.noFall.sliderWhen("fall_distance", 3, 12, 3, () -> rules.noFall.using("adaptive"));
        lookDown = rules.noFall.optionWhen(
            "look_down", true, () -> rules.noFall.using("adaptive") || rules.noFall.using("water_bucket"));
    }

    void reset() {
        wasAllowed = startedFlight = handledFall = turnedDown = false;
    }

    /** Returns true when the bucket needs exclusive use of the camera and held item this tick. */
    boolean tick(Minecraft mc) {
        EntityPlayerSP player = mc.thePlayer;
        boolean blinkPressed = mc.gameSettings.hanabiBlink.isPressed();
        boolean playing = mc.currentScreen == null && player.isEntityAlive() && !player.isSpectator()
            && !mc.getHanabi().features().display.freecam.isEnabled();
        boolean canTakeOff = playing && rules.flight.isEnabled() && player.capabilities.allowFlying;
        boolean permissionMode = rules.flight.isEnabled() && (rules.flight.using("auto_takeoff") || rules.flight.using("jump_takeoff"));
        if (!permissionMode && startedFlight && player.capabilities.isFlying && !player.isSpectator()) {
            player.capabilities.isFlying = false;
            player.sendPlayerAbilities();
        }
        if (!permissionMode || !player.capabilities.allowFlying || !player.capabilities.isFlying)
            startedFlight = false;
        if (canTakeOff && !player.capabilities.isFlying
            && ((rules.flight.using("auto_takeoff") && !wasAllowed)
                || (rules.flight.using("jump_takeoff") && mc.gameSettings.keyBindJump.isKeyDown()))) {
            if (player.onGround)
                player.jump();
            player.capabilities.isFlying = true;
            player.sendPlayerAbilities();
            startedFlight = true;
        }
        if (playing)
            wasAllowed = canTakeOff && rules.flight.using("auto_takeoff");
        boolean flying = mc.getHanabi().features().flightOwnsMotion(player);
        if (turnedDown
            && (flying || handledFall || !playing || !rules.noFall.isEnabled() || player.onGround || player.isInWater()))
            restorePitch(mc);
        if (flying || player.onGround || player.isInWater() || player.motionY >= 0)
            handledFall = false;
        if (!playing || (player.isUsingItem() && !mc.getHanabi().features().actions.holdingBlock(mc)))
            return false;
        boolean awaitingRescue = rules.noFall.isEnabled() && player.fallDistance >= 2
            && mc.getHanabi().features().actions.awaitingVoidRescue(player);
        if (!flying && !awaitingRescue && rules.packetNoFall(player)) {
            mc.getNetHandler().sendPacketNoEvent(new net.minecraft.network.play.client.C03PacketPlayer(true));
            player.fallDistance = 0;
            return false;
        }
        if (!flying && !awaitingRescue && rules.motionNoFall(player)) {
            mc.getNetHandler().sendPacketNoEvent(new net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition(
                player.posX, player.posY, player.posZ, true));
            player.fallDistance = 0;
            return false;
        }
        if (blink.isEnabled() && blinkPressed) {
            mc.getHanabi().features().actions.releaseBlock(mc);
            mc.getHanabi().features().viewRotation.release();
            turnedDown = false;
            if (blink.using("server_blink"))
                player.sendChatMessage("/blink");
            else if (!useHotbar(mc, Items.ender_pearl))
                hint(mc, "need_pearl");
            return true;
        }
        boolean protect = !flying && !awaitingRescue && rules.noFall.isEnabled() && !player.capabilities.isFlying && !handledFall
            && !player.onGround && player.motionY < 0 && !player.isInWater()
            && player.fallDistance >= fallDistance.get() && !rules.cancelFallDamage(player);
        if (!protect) {
            if (turnedDown)
                restorePitch(mc);
            return false;
        }
        if (rules.noFall.using("warn")) {
            hint(mc, "fall_warning");
            handledFall = true;
            return false;
        }
        if (mc.theWorld.provider.doesWaterVaporize() || slot(player, Items.water_bucket) < 0) {
            if (turnedDown)
                restorePitch(mc);
            return false;
        }
        Vec3 eyes = player.getPositionEyes(1);
        double reach = mc.playerController.getBlockReachDistance();
        // Lock the landing surface while it is still above interaction range. Looking down only once the
        // target is clickable leaves no time for the synchronized rotation to reach the server before impact.
        double scan = Math.max(reach, Math.min(32, player.fallDistance + 4));
        MovingObjectPosition ground =
            mc.theWorld.rayTraceBlocks(eyes, eyes.addVector(0, -scan, 0), false, false, false);
        if (ground == null || ground.sideHit != EnumFacing.UP
            || !mc.theWorld.isAirBlock(ground.getBlockPos().up())) {
            if (turnedDown)
                restorePitch(mc);
            return false;
        }
        mc.getHanabi().features().actions.releaseBlock(mc);
        if (!turnedDown) {
            mc.getHanabi().features().viewRotation.release();
            if (lookDown.get() && player.rotationPitch < 89) {
                turnedDown = true;
                mc.getHanabi().features().viewRotation.holdPitch(player, 90f, ActionRotation.Task.NOFALL);
                return true;
            }
        } else {
            mc.getHanabi().features().viewRotation.holdPitch(player, 90f, ActionRotation.Task.NOFALL);
        }
        if (!mc.getHanabi().features().viewRotation.readyForAction(player))
            return true;
        MovingObjectPosition hit = player.rayTrace(reach, 1);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
            || hit.sideHit != EnumFacing.UP || !ground.getBlockPos().equals(hit.getBlockPos()))
            return turnedDown;
        handledFall = true;
        useHotbar(mc, Items.water_bucket);
        return true;
    }

    private void restorePitch(Minecraft mc) {
        if (turnedDown)
            mc.getHanabi().features().viewRotation.release();
        turnedDown = false;
    }

    private static int slot(EntityPlayerSP player, Item item) {
        int current = player.inventory.currentItem;
        for (int i = 0; i < 9; i++) {
            int slot = (current + i) % 9;
            ItemStack stack = player.inventory.getStackInSlot(slot);
            if (stack != null && stack.stackSize > 0 && stack.getItem() == item)
                return slot;
        }
        return -1;
    }

    private static boolean useHotbar(Minecraft mc, Item item) {
        EntityPlayerSP player = mc.thePlayer;
        int selected = slot(player, item);
        if (selected < 0)
            return false;
        int original = player.inventory.currentItem;
        player.inventory.currentItem = selected;
        try {
            mc.playerController.sendUseItem(player, mc.theWorld, player.getHeldItem());
            return true;
        } finally {
            player.inventory.currentItem = original;
            mc.playerController.syncCurrentPlayItem();
        }
    }

    private static void hint(Minecraft mc, String key) {
        mc.ingameGUI.setRecordPlaying(I18n.format("hanabi.notice." + key), false);
    }
}
