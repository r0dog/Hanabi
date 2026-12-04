package cn.hanabi.features;

import cn.hanabi.module.Setting;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChestStealerTest {
    @BeforeClass public static void bootstrap() { Bootstrap.register(); }
    private final InventoryActions actions = new InventoryActions();
    private final InventoryPlayer player = new InventoryPlayer(null);
    private final InventoryBasic items = new InventoryBasic("container.chestDouble", false, 54);
    private final ContainerChest chest = new ContainerChest(player, items, null);

    private int next() { return actions.chestStealer.nextSlot(chest, player); }

    @Test public void distinguishesSlotCorrectionsFromPredictedClicksAndOtherSlotUpdates() {
        ItemStack[] contents = new ItemStack[chest.inventorySlots.size()];
        contents[1] = new ItemStack(Items.apple);
        chest.putStacksInSlots(contents);
        int before = chest.getChestSlotRevision(1);
        chest.transferStackInSlot(null, 1);
        chest.putStackInSlot(3, new ItemStack(Items.stick));
        chest.putStackInSlot(54, null);
        assertEquals(before, chest.getChestSlotRevision(1));
        chest.putStackInSlot(1, new ItemStack(Items.apple));
        int restored = chest.getChestSlotRevision(1);
        assertTrue(restored > before);
        chest.putStacksInSlots(contents);
        assertTrue(chest.getChestSlotRevision(1) > restored);
    }

    @Test public void scansAllChestRowsWithLiveFiltersAndDirection() {
        items.setInventorySlotContents(1, new ItemStack(Items.stick));
        items.setInventorySlotContents(53, new ItemStack(Items.diamond));
        assertEquals(1, next());
        for (Setting<?> s : actions.chest.settings())
            if (s.id.equals("reverse_slots")) ((Setting.Option)s).set(true);
        assertEquals(53, next());
        actions.chest.mode.set("allow_list");
        assertEquals(53, next());
        actions.chest.mode.set("deny_list");
        assertEquals(1, next());
        assertTrue(ChestStealer.isChest(items));
        assertFalse(ChestStealer.isChest(new InventoryBasic("Shop",true,27)));
        assertFalse(ChestStealer.isChest(new net.minecraft.client.player.inventory.ContainerLocalMenu(
                "minecraft:chest",new net.minecraft.util.ChatComponentText("Shop"),27)));
    }

    @Test public void fillsPartialStacksWithoutMergingDifferentTagsOrVariants() {
        for (int i=0; i<36; i++) player.mainInventory[i]=new ItemStack(Items.stick,64);
        player.mainInventory[11]=new ItemStack(Items.dye,62,3);
        items.setInventorySlotContents(0,new ItemStack(Items.dye,12,1));
        items.setInventorySlotContents(1,new ItemStack(Items.dye,12,3));
        items.getStackInSlot(1).setTagCompound(new NBTTagCompound());
        assertEquals(-1,next());
        items.getStackInSlot(1).setTagCompound(null);
        assertEquals(1,next());
        chest.transferStackInSlot(null,1);
        assertEquals(10,items.getStackInSlot(1).stackSize);
        assertEquals(64,player.mainInventory[11].stackSize);
        assertEquals(-1,next());
    }

    @Test public void usefulModePrefersUpgradesAndSkipsJunkAndWater() {
        actions.chest.mode.set("useful_items");
        items.setInventorySlotContents(0,new ItemStack(Items.stick));
        items.setInventorySlotContents(1,new ItemStack(Items.potionitem));
        items.setInventorySlotContents(2,new ItemStack(Items.wooden_sword));
        items.setInventorySlotContents(3,new ItemStack(Items.diamond_sword));
        items.setInventorySlotContents(4,new ItemStack(Items.iron_helmet));
        items.setInventorySlotContents(5,new ItemStack(Items.apple));
        assertEquals(3,next());
        chest.transferStackInSlot(null,3);
        player.armorInventory[3]=new ItemStack(Items.diamond_helmet);
        assertEquals(5,next());
    }
}
