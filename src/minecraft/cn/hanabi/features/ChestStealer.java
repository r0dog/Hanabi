package cn.hanabi.features;

import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.*;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.StatCollector;
import net.minecraft.inventory.InventoryEnderChest;
import net.minecraft.inventory.InventoryLargeChest;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.MovingObjectPosition;

/** Uses the same shift-click as the chest GUI, with at most one unsettled transfer per window. */
public final class ChestStealer {
    private final Feature feature;
    private final ItemSetting selection;
    private final Setting.Option reverse, closeFinished, onlyChests, includeTools;
    private final Setting.Slider openingDelay;
    private ContainerChest window;
    private boolean recognizedChest;
    private int delay, pendingSlot = -1, rejectedRevision = -1;
    private short transaction;
    private ItemStack before;
    private ItemStack[] rejected;

    ChestStealer(Feature feature) {
        this.feature = feature;
        selection = feature.itemsWhen("minecraft:diamond", () -> feature.using("allow_list") || feature.using("deny_list")).items;
        reverse = feature.toggle("reverse_slots", false);
        closeFinished = feature.toggle("close_finished", true);
        onlyChests = feature.toggle("only_chests", true);
        includeTools = feature.optionWhen("loot_tools", true, () -> feature.using("useful_items"));
        openingDelay = feature.slider("chest_open_delay", 0, 20, 2);
    }

    void reset() {
        window = null;
        before = null;
        rejected = null;
        pendingSlot = rejectedRevision = -1;
    }

    void tick(Minecraft mc, ContainerChest chest) {
        IInventory source = chest.getLowerChestInventory();
        if (window != chest) {
            reset();
            window = chest;
            recognizedChest = isChest(source) || namedChestAtCrosshair(mc, source);
            delay = openingDelay.get().intValue();
            rejected = new ItemStack[source.getSizeInventory()];
        }
        if (onlyChests.get() && !recognizedChest) return;
        if (chest.getContentsRevision() == 0 || pendingSlot >= 0 || rejectedRevision == chest.getContentsRevision()) return;
        if (delay > 0) { delay--; return; }

        int slot = nextSlot(chest, mc.thePlayer.inventory);
        if (slot >= 0) {
            before = chest.getSlot(slot).getStack().copy();
            mc.playerController.windowClick(chest.windowId, slot, 0, 1, mc.thePlayer);
            transaction = chest.getTransactionID();
            pendingSlot = slot;
            delay = feature.value() - 1;
        } else if (closeFinished.get() && !hasRejectedItems(chest)) {
            mc.thePlayer.closeScreen();
            reset();
        }
    }

    /** Called on the client thread after vanilla has matched the server reply to its window. */
    public void confirm(ContainerChest chest, short action, boolean accepted) {
        if (chest != window || pendingSlot < 0 || action != transaction) return;
        if (!accepted) {
            rejected[pendingSlot] = before;
            rejectedRevision = chest.getContentsRevision();
        }
        pendingSlot = -1;
        before = null;
    }

    private boolean hasRejectedItems(ContainerChest chest) {
        for (int i = 0; i < rejected.length; i++)
            if (rejected[i] != null && ItemStack.areItemStacksEqual(rejected[i], chest.getSlot(i).getStack())) return true;
        return false;
    }

    static boolean isChest(IInventory source) {
        if (source instanceof TileEntityChest || source instanceof InventoryLargeChest || source instanceof InventoryEnderChest) return true;
        String title = source.getName();
        for (String key : CHEST_NAMES)
            if (key.equals(title) || StatCollector.translateToLocal(key).equals(title) || StatCollector.translateToFallback(key).equals(title)) return true;
        return false;
    }
    private static boolean namedChestAtCrosshair(Minecraft mc, IInventory source) {
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return false;
        TileEntity tile = mc.theWorld.getTileEntity(hit.getBlockPos());
        if (!(tile instanceof TileEntityChest)) return false;
        TileEntityChest chest = (TileEntityChest)tile;
        return chest.hasCustomName() && chest.getName().equals(source.getName());
    }

    private static final String[] CHEST_NAMES = {"container.chest", "container.chestDouble", "container.enderchest"};

    int nextSlot(ContainerChest chest, InventoryPlayer inventory) {
        int count = chest.getLowerChestInventory().getSizeInventory();
        for (int offset = 0; offset < count; offset++) {
            int index = reverse.get() ? count - 1 - offset : offset;
            Slot slot = chest.getSlot(index);
            ItemStack stack = slot.getStack();
            if (stack == null || stack.stackSize <= 0 || !slot.canTakeStack(inventory.player)) continue;
            if (rejected != null && rejected[index] != null) {
                if (ItemStack.areItemStacksEqual(rejected[index], stack)) continue;
                rejected[index] = null;
            }
            if (accepted(stack, chest, inventory) && fits(stack, chest, count)) return index;
        }
        return -1;
    }

    private boolean accepted(ItemStack stack, ContainerChest chest, InventoryPlayer inventory) {
        if (feature.using("all_items")) return true;
        if (feature.using("useful_items")) return useful(stack, chest, inventory);
        return selection.get().contains(ItemSetting.key(stack)) == feature.using("allow_list");
    }

    private static boolean fits(ItemStack stack, ContainerChest chest, int firstPlayerSlot) {
        for (int i = firstPlayerSlot; i < chest.inventorySlots.size(); i++) {
            Slot slot = chest.getSlot(i);
            if (!slot.isItemValid(stack)) continue;
            ItemStack held = slot.getStack();
            if (held == null) return true;
            if (stack.isStackable() && held.getItem() == stack.getItem()
                    && (!stack.getHasSubtypes() || held.getMetadata() == stack.getMetadata())
                    && ItemStack.areItemStackTagsEqual(held, stack)
                    && held.stackSize < Math.min(stack.getMaxStackSize(), slot.getSlotStackLimit())) return true;
        }
        return false;
    }

    private boolean useful(ItemStack stack, ContainerChest chest, InventoryPlayer inventory) {
        Item item = stack.getItem();
        if (item instanceof ItemSword || item instanceof ItemArmor) {
            double score = score(stack);
            for (int i = 0; i < inventory.getSizeInventory(); i++) {
                ItemStack owned = inventory.getStackInSlot(i);
                if (sameEquipment(item, owned) && score(owned) >= score) return false;
            }
            IInventory source = chest.getLowerChestInventory();
            for (int i = 0; i < source.getSizeInventory(); i++) {
                ItemStack other = source.getStackInSlot(i);
                if (sameEquipment(item, other) && score(other) > score) return false;
            }
            return true;
        }
        if (item instanceof ItemPotion) {
            List<PotionEffect> effects = ((ItemPotion)item).getEffects(stack);
            if (effects == null || effects.isEmpty()) return false;
            for (PotionEffect effect : effects) {
                int id = effect.getPotionID();
                if (id < 0 || id >= Potion.potionTypes.length || Potion.potionTypes[id] == null || Potion.potionTypes[id].isBadEffect()) return false;
            }
            return true;
        }
        return item instanceof ItemBlock || item instanceof ItemFood || item instanceof ItemEnderPearl
                || item instanceof ItemBow || item == Items.arrow || (includeTools.get() && item instanceof ItemTool);
    }

    private static boolean sameEquipment(Item candidate, ItemStack other) {
        if (other == null) return false;
        Item item = other.getItem();
        if (candidate instanceof ItemSword) return item instanceof ItemSword;
        return item instanceof ItemArmor && ((ItemArmor)candidate).armorType == ((ItemArmor)item).armorType;
    }

    private static double score(ItemStack stack) {
        return stack.getItem() instanceof ItemSword ? InventoryActions.swordScore(stack) : InventoryActions.armorScore(stack);
    }
}
