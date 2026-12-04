package cn.hanabi.features;

import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemArmor;

/** Inventory cleanup rules. Each preset is an editable item selection saved with the module. */
final class InventoryRetention {
    final Setting.Option enabled;
    final Setting.Mode policy, profile;
    final ItemSetting junk, personal;
    final Map<String, ItemSetting> presets = new LinkedHashMap<>();

    InventoryRetention(Feature inventory) {
        enabled = inventory.toggle("discard_junk", true);
        policy = inventory.choiceWhen("cleanup_policy", "listed_junk", enabled::get, "listed_junk", "outside_keep_list");
        profile = inventory.choiceWhen("keep_profile", "custom", enabled::get, "custom", "skywars", "bedwars", "uhc", "megawalls");
        personal = inventory.itemList("keep_items", enabled::get);
        junk = inventory.itemList("junk_items", () -> enabled.get() && policy.get().equals("listed_junk"),
                "minecraft:rotten_flesh", "minecraft:bowl", "minecraft:glass_bottle", "minecraft:poisonous_potato");

        addPreset(inventory, "skywars",
                "snowball egg fishing_rod lava_bucket flint_and_steel web slime_ball tnt experience_bottle anvil "
                + "enchanting_table enchanted_book diamond fence sand sandstone");
        addPreset(inventory, "bedwars",
                "iron_ingot gold_ingot diamond emerald wool sandstone end_stone stained_hardened_clay "
                + "hardened_clay stained_glass glass obsidian ladder sponge tnt fire_charge shears stick "
                + "snowball egg spawn_egg spawn_egg@60 spawn_egg@99 milk_bucket chest ender_chest");
        addPreset(inventory, "uhc",
                "apple skull@3 gold_ingot gold_nugget gold_block gold_ore iron_ingot iron_block iron_ore diamond "
                + "diamond_ore coal coal@1 reeds paper leather book bookshelf feather flint string bone gunpowder "
                + "sugar nether_wart blaze_rod blaze_powder ghast_tear spider_eye glass_bottle "
                + "speckled_melon brewing_stand obsidian enchanting_table enchanted_book anvil furnace "
                + "crafting_table bucket lava_bucket milk_bucket fishing_rod flint_and_steel beef porkchop chicken gravel");
        addPreset(inventory, "megawalls",
                "iron_ingot iron_ore iron_block gold_ingot diamond coal coal@1 furnace crafting_table chest "
                + "ender_chest baked_potato wheat hay_block carrot potato pumpkin_pie milk_bucket compass "
                + "tnt flint_and_steel ladder iron_bars sand gravel obsidian");
    }

    private void addPreset(Feature inventory, String name, String supplies) {
        Set<String> items = new LinkedHashSet<>();
        add(items, "bow arrow golden_apple golden_apple@1 ender_pearl compass water_bucket cobblestone dirt "
                + "bread cooked_beef cooked_porkchop cooked_chicken cooked_fish cooked_fish@1 cooked_mutton "
                + "mushroom_stew torch stick");
        for (String material : new String[]{"wooden", "stone", "iron", "golden", "diamond"}) {
            for (String tool : new String[]{"sword", "pickaxe", "axe", "shovel"})
                add(items, material + "_" + tool);
        }
        for (String material : new String[]{"leather", "chainmail", "iron", "golden", "diamond"}) {
            for (String piece : new String[]{"helmet", "chestplate", "leggings", "boots"})
                add(items, material + "_" + piece);
        }
        variants(items, "planks", 6);
        variants(items, "log", 4);
        variants(items, "log2", 2);
        variants(items, "stone", 7);
        variants(items, "stonebrick", 4);
        // Effect metadata for normal, extended and strengthened 1.8 utility and healing potions.
        for (int effect : new int[]{1,65,33,2,66,34,3,67,5,37,6,70,8,72,9,73,41,11,75,43,13,77,14,78}) {
            add(items, "potion@" + (8192 + effect));
            add(items, "potion@" + (16384 + effect));
        }
        add(items, supplies);
        variants(items, "wool", 16);
        if ("bedwars".equals(name)) {
            variants(items, "stained_hardened_clay", 16);
            variants(items, "stained_glass", 16);
        }
        presets.put(name, inventory.itemList("keep_" + name, () -> enabled.get() && profile.get().equals(name),
                items.toArray(new String[0])));
    }

    private static void add(Set<String> items, String ids) {
        for (String id : ids.split(" ")) items.add("minecraft:" + id);
    }

    private static void variants(Set<String> items, String id, int count) {
        add(items, id);
        for (int meta = 1; meta < count; meta++) add(items, id + "@" + meta);
    }

    boolean shouldDiscard(ItemStack stack, Feature autoUse, boolean spareArmor) {
        if (!enabled.get() || stack == null) return false;
        String key = ItemSetting.key(stack);
        if (personal.get().contains(key) || (autoUse.isEnabled() && autoUse.items.get().contains(key))) return false;
        if (stack.getItem() instanceof ItemArmor) return spareArmor;
        ItemSetting preset = presets.get(profile.get());
        if (stack.hasTagCompound() || (preset != null && preset.get().contains(key))) return false;
        if (policy.get().equals("listed_junk")) return junk.get().contains(key);
        return !personal.get().isEmpty() || (preset != null && !preset.get().isEmpty());
    }
}
