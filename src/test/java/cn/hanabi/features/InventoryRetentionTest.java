package cn.hanabi.features;

import cn.hanabi.module.ItemSetting;
import java.util.Arrays;
import java.util.Collections;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.junit.BeforeClass;
import org.junit.Test;
import static org.junit.Assert.*;

public class InventoryRetentionTest {
    @BeforeClass public static void bootstrap() { Bootstrap.register(); }
    private final InventoryActions actions = new InventoryActions();
    private final InventoryRetention lists = actions.retention;
    private boolean drop(ItemStack stack) { return lists.shouldDiscard(stack, actions.autoUse, false); }

    @Test public void armorCleanupAndEquipChooseTheSamePiecePerSlot() {
        net.minecraft.entity.player.InventoryPlayer bag = new net.minecraft.entity.player.InventoryPlayer(null);
        bag.setInventorySlotContents(39, new ItemStack(Items.iron_helmet));
        bag.setInventorySlotContents(10, new ItemStack(Items.iron_helmet));
        bag.setInventorySlotContents(38, new ItemStack(Items.iron_chestplate));
        bag.setInventorySlotContents(11, new ItemStack(Items.diamond_chestplate));
        bag.setInventorySlotContents(12, new ItemStack(Items.diamond_chestplate));
        ItemStack boots = new ItemStack(Items.diamond_boots);
        boots.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 1);
        bag.setInventorySlotContents(13, boots);
        bag.setInventorySlotContents(14, new ItemStack(Items.diamond_boots));
        assertArrayEquals(new int[]{39,11,37,13}, InventoryActions.bestArmorSlots(bag));
        lists.profile.set("skywars");
        assertTrue(lists.shouldDiscard(bag.getStackInSlot(12), actions.autoUse, true));
        lists.personal.select(ItemSetting.key(boots));
        assertFalse(lists.shouldDiscard(boots, actions.autoUse, true));
        lists.policy.set("outside_keep_list");
        assertFalse(lists.shouldDiscard(bag.getStackInSlot(11), actions.autoUse, false));
    }

    @Test public void keepsPersonalAndPresetItemsEvenWhenAlsoMarkedAsJunk() {
        ItemStack emerald = new ItemStack(Items.emerald);
        ItemStack flesh = new ItemStack(Items.rotten_flesh);
        lists.junk.replaceSelection(Arrays.asList(ItemSetting.key(emerald), ItemSetting.key(flesh)));
        assertTrue(drop(emerald));
        lists.profile.set("bedwars");
        assertFalse(drop(emerald));
        assertTrue(drop(flesh));
        lists.personal.select(ItemSetting.key(flesh));
        assertFalse(drop(flesh));
        lists.presets.get("bedwars").select(ItemSetting.key(emerald));
        assertTrue(drop(emerald));
    }

    @Test public void strictModeUsesOnlyTheSelectedPresetAndPreservesTaggedItems() {
        lists.policy.set("outside_keep_list");
        assertFalse(drop(new ItemStack(Items.stick))); // Empty custom whitelist.
        ItemStack pearl = new ItemStack(Items.ender_pearl);
        ItemStack redWool = new ItemStack(Blocks.wool, 1, 14);
        ItemStack gold = new ItemStack(Items.gold_ingot);
        for (String preset : lists.presets.keySet()) {
            lists.profile.set(preset);
            assertFalse(drop(pearl));
            assertFalse(drop(redWool));
            assertTrue(drop(new ItemStack(Items.rotten_flesh)));
            assertFalse(drop(new ItemStack(Items.rotten_flesh).setStackDisplayName("Kit item")));
        }
        lists.profile.set("skywars");
        assertTrue(drop(gold));
        lists.profile.set("uhc");
        assertFalse(drop(gold));
        lists.profile.set("custom");
        lists.personal.replaceSelection(Collections.singleton(ItemSetting.key(redWool)));
        assertFalse(drop(redWool));
        assertTrue(drop(new ItemStack(Blocks.wool, 1, 11)));
    }

    @Test public void everyPresetReferencesRegisteredItems() {
        for (ItemSetting preset : lists.presets.values())
            for (String key : preset.get())
                assertTrue(key, Item.itemRegistry.containsKey(new ResourceLocation(key.split("@")[0])));
    }
}
