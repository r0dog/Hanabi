package cn.hanabi.features;

import static cn.hanabi.module.ClientModule.Category.*;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;

/**
 * Purely client-side consumable helpers. FastUse floods position packets so the server's use counter drains quickly;
 * SaturationRegen spends stored food saturation to top up health, mimicking instant regeneration on remote servers.
 */
public final class ClientDisablers extends FeatureGroup {
    public final Feature fastUse = add("fasteat", PLAYER)
        .modes("food_and_drink", "food_and_drink", "food_only", "drink_only")
        .range("packets", 5, 40, 20);
    public final Feature saturationRegen = add("satregen", PLAYER)
        .modes("health_threshold", "health_threshold", "always")
        .range("threshold", 2, 18, 14);

    private final Setting.Slider fastPackets = fastUse.amount;
    private final Setting.Slider regenThreshold = saturationRegen.amount;
    private int regenCooldown;

    void tick(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null)
            return;
        if (fastUse.isEnabled())
            tickFastUse(mc, p);
        if (saturationRegen.isEnabled())
            tickSaturation(mc, p);
    }

    private void tickFastUse(Minecraft mc, EntityPlayerSP p) {
        if (!p.isUsingItem() || p.getItemInUseDuration() < 3)
            return;
        ItemStack using = p.getItemInUse();
        if (using == null || !matches(fastUse, using))
            return;
        int packets = fastPackets.get().intValue();
        for (int i = 0; i < packets; i++)
            mc.getNetHandler().sendPacketNoEvent(new C03PacketPlayer(true));
        mc.getNetHandler().sendPacketNoEvent(new C07PacketPlayerDigging(
            C07PacketPlayerDigging.Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN));
        // Clear the local use state so a single consumption only floods once instead of every tick.
        p.stopUsingItem();
    }

    private void tickSaturation(Minecraft mc, EntityPlayerSP p) {
        // The server regenerates health only while foodLevel is full and saturation remains. Keep both topped up by
        // eating from the hotbar so natural regeneration never stalls below the health threshold.
        if (regenCooldown > 0) {
            regenCooldown--;
            return;
        }
        if (!p.onGround || p.isUsingItem())
            return;
        boolean doRegen = saturationRegen.using("always") || p.getHealth() <= regenThreshold.get();
        if (!doRegen || p.getFoodStats().getFoodLevel() >= 20 && p.getFoodStats().getSaturationLevel() > 0)
            return;
        int slot = foodSlot(p);
        if (slot < 0)
            return;
        int original = p.inventory.currentItem;
        p.inventory.currentItem = slot;
        mc.playerController.sendUseItem(p, mc.theWorld, p.getHeldItem());
        p.inventory.currentItem = original;
        mc.playerController.syncCurrentPlayItem();
        regenCooldown = 20;
    }

    private static int foodSlot(EntityPlayerSP p) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (i == Minecraft.getMinecraft().getHanabi().features().inventory.appleSlot()
                    && stack != null && stack.getItem() == net.minecraft.init.Items.golden_apple) continue;
            if (stack != null && stack.stackSize > 0 && stack.getItem() instanceof ItemFood
                && p.canEat(false))
                return i;
        }
        return -1;
    }

    private static boolean matches(Feature feature, ItemStack stack) {
        if (stack.getItem() instanceof ItemFood)
            return !feature.using("drink_only");
        if (stack.getItem() instanceof ItemPotion)
            return !feature.using("food_only");
        return false;
    }
}
