package cn.hanabi.features;

import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.Setting;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemPotion;
import net.minecraft.init.Items;
import net.minecraft.potion.PotionEffect;
import net.minecraft.entity.player.InventoryPlayer;

/** Inventory cleanup rules. Each preset is an editable item selection saved with the module. */
final class InventoryRetention {
    final Setting.Option enabled, protectTagged, spareTools;
    final Setting.Mode policy, profile;
    final Setting.Slider blockSlots, potionSlots, arrowSlots, miscSlots;
    final Setting.Option filterPotions;
    final Map<Integer, Setting.Slider> potionLimits = new LinkedHashMap<>();
    final ItemSetting cappedItems;
    enum Supply { BLOCK, POTION, ARROW, OTHER }
    final ItemSetting junk, personal;
    final Map<String, ItemSetting> presets = new LinkedHashMap<>();

    InventoryRetention(Feature inventory) {
        enabled = inventory.toggle("discard_junk", true);
        policy = inventory.choiceWhen("cleanup_policy", "listed_junk", enabled::get, "listed_junk", "outside_keep_list");
        profile = inventory.choiceWhen("keep_profile", "custom", enabled::get, "custom", "skywars", "bedwars", "uhc", "megawalls");
        protectTagged = inventory.optionWhen("keep_tagged", true, enabled::get);
        spareTools = inventory.optionWhen("discard_spare_tools", true, enabled::get);
        blockSlots = inventory.sliderWhen("block_stack_cap", 0, 36, 4, enabled::get);
        potionSlots = inventory.sliderWhen("potion_stack_cap", 0, 36, 5, enabled::get);
        arrowSlots = inventory.sliderWhen("arrow_stack_cap", 0, 36, 2, enabled::get);
        miscSlots = inventory.sliderWhen("other_stack_cap", 0, 36, 0, enabled::get);
        cappedItems = inventory.itemList("capped_items", () -> enabled.get() && miscSlots.get() > 0);
        filterPotions = inventory.optionWhen("filter_potion_effects", false, enabled::get);
        String[] effects = {"speed", "slowness", "haste", "fatigue", "strength", "heal", "harm", "jump", "nausea", "regen", "resistance", "fire", "breathing", "invisible", "blind", "night", "hunger", "weakness", "poison", "wither", "health_boost", "absorption", "saturation"};
        for (int i = 0; i < effects.length; i++) {
            int id = i + 1;
            Setting.Slider limit = inventory.sliderWhen("pot_limit_" + effects[i], 0, 36, 3,
                () -> enabled.get() && filterPotions.get());
            potionLimits.put(id, limit);
            inventory.groupSettings("potion_limits", limit);
        }
        inventory.groupSettings("stack_limits", blockSlots, potionSlots, arrowSlots, miscSlots, cappedItems, filterPotions);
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

    private int effectLimit(PotionEffect effect) {
        Setting.Slider cap = potionLimits.get(effect.getPotionID());
        return cap == null ? 0 : cap.get().intValue();
    }

    private boolean explicitlyKept(ItemStack stack, Feature autoUse) {
        String key = ItemSetting.key(stack);
        return personal.get().contains(key) || (autoUse != null && autoUse.isEnabled() && autoUse.items.get().contains(key));
    }

    private int excessPotion(InventoryPlayer bag, Feature autoUse) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        for (int i=0;i<bag.mainInventory.length;i++) {
            ItemStack stack = bag.getStackInSlot(i);
            if (stack != null && stack.getItem() instanceof ItemPotion) slots.add(i);
        }
        slots.sort(java.util.Comparator.<Integer>comparingInt(i -> i == bag.currentItem || explicitlyKept(bag.getStackInSlot(i),autoUse) ? 1 : 0)
            .thenComparingInt(i -> potionQuality(bag.getStackInSlot(i))).reversed());
        int[] used = new int[32];
        for (int slot : slots) {
            ItemStack stack = bag.getStackInSlot(slot);
            java.util.List<PotionEffect> effects = Items.potionitem.getEffects(stack);
            boolean keep = slot == bag.currentItem || explicitlyKept(stack, autoUse);
            if (effects != null) for (PotionEffect effect : effects) {
                int id = effect.getPotionID();
                if (effectLimit(effect) > 0 && used[id] < effectLimit(effect)) keep = true;
            }
            if (!keep) return slot;
            if (effects != null) for (PotionEffect effect : effects) {
                int id = effect.getPotionID();
                if (id >= 0 && id < used.length) used[id] += stack.stackSize;
            }
        }
        return -1;
    }

    private static int potionQuality(ItemStack stack) {
        int score = 0;
        java.util.List<PotionEffect> effects = Items.potionitem.getEffects(stack);
        if (effects != null) for (PotionEffect effect : effects)
            score = Math.max(score, (effect.getAmplifier()+1)*100000 + Math.min(99999,effect.getDuration()));
        return score;
    }

    private int cap(Supply supply) {
        return (supply == Supply.BLOCK ? blockSlots : supply == Supply.POTION ? potionSlots
            : supply == Supply.ARROW ? arrowSlots : miscSlots).get().intValue();
    }

    private boolean matches(Supply supply, ItemStack stack) {
        return supply == Supply.BLOCK ? stack.getItem() instanceof net.minecraft.item.ItemBlock
            : supply == Supply.POTION ? stack.getItem() instanceof ItemPotion
            : supply == Supply.ARROW ? stack.getItem() == Items.arrow : cappedItems.get().contains(ItemSetting.key(stack));
    }

    boolean withinLootLimits(ItemStack stack, InventoryPlayer bag) {
        if (stack.getItem() instanceof ItemPotion && filterPotions.get()) {
            java.util.List<PotionEffect> effects=Items.potionitem.getEffects(stack);
            boolean room=false;
            if (effects!=null) for (PotionEffect effect : effects) {
                int remaining=effectLimit(effect);
                if (remaining==0) continue;
                for (ItemStack held : bag.mainInventory) {
                    if (held==null || !(held.getItem() instanceof ItemPotion)) continue;
                    java.util.List<PotionEffect> owned=Items.potionitem.getEffects(held);
                    if (owned!=null) for (PotionEffect e : owned) if (effect.getPotionID()==e.getPotionID()) {remaining-=held.stackSize; break;}
                }
                if (remaining>=stack.stackSize) room=true;
            }
            if (!room) return false;
        }
        for (Supply supply : Supply.values()) {
            int limit=cap(supply);
            if (limit==0 || !matches(supply, stack)) continue;
            int count=0, mergeSpace=0;
            for (ItemStack held : bag.mainInventory) {
                if (held==null || !matches(supply,held)) continue;
                count++;
                if (stack.isStackable() && held.isItemEqual(stack) && ItemStack.areItemStackTagsEqual(held,stack))
                    mergeSpace += Math.max(0,held.getMaxStackSize()-held.stackSize);
            }
            if (count>=limit && mergeSpace<stack.stackSize && !(bag.getFirstEmptyStack()<0 && mergeSpace>0)) return false;
        }
        return true;
    }

    int excessSlot(InventoryPlayer bag, Feature autoUse, Supply supply) {
        if (supply == Supply.POTION && filterPotions.get()) {
            int excess = excessPotion(bag, autoUse);
            if (excess >= 0) return excess;
        }
        int cap = cap(supply);
        if (cap == 0) return -1;
        int count = 0, candidate = -1, lowest = Integer.MAX_VALUE;
        java.util.Set<String> potionTypes = new java.util.HashSet<>();
        for (int i = 0; i < bag.mainInventory.length; i++) {
            ItemStack stack = bag.getStackInSlot(i);
            if (stack == null) continue;
            if (!matches(supply, stack)) continue;
            count++;
            String key = ItemSetting.key(stack);
            boolean first = supply == Supply.POTION && potionTypes.add(key);
            if (i == bag.currentItem || explicitlyKept(stack, autoUse)) continue;
            int priority = (first ? 1000 : 0) + stack.stackSize * 10 + (i < 9 ? 1 : 0);
            if (priority <= lowest) { lowest = priority; candidate = i; }
        }
        return count > cap ? candidate : -1;
    }

    boolean discardSpareTools() {
        return spareTools.get();
    }

    boolean shouldDiscard(ItemStack stack, Feature autoUse, boolean spare) {
        return enabled.get() && wouldDiscard(stack,autoUse,spare);
    }

    boolean wouldDiscard(ItemStack stack, Feature autoUse, boolean spare) {
        return stack != null && policyReason(stack, autoUse, spare).drop;
    }

    enum Reason {
        PERSONAL(false), BEST(false), TAGGED(false), POTION(false), PRESET(false), UNLISTED(false),
        SPARE(true), JUNK(true), OUTSIDE(true);
        final boolean drop;
        Reason(boolean drop) { this.drop = drop; }
    }

    Reason policyReason(ItemStack stack, Feature autoUse, boolean spare) {
        String key = ItemSetting.key(stack);
        if (explicitlyKept(stack,autoUse)) return Reason.PERSONAL;
        if (stack.getItem() instanceof ItemArmor) return spare ? Reason.SPARE : Reason.BEST;
        ItemSetting preset = presets.get(profile.get());
        if (spare && (!protectTagged.get() || !stack.hasTagCompound() || stack.getTagCompound().getKeySet().stream()
                .allMatch(k -> k.equals("ench") || k.equals("RepairCost")))) return Reason.SPARE;
        if (protectTagged.get() && stack.hasTagCompound() && !stack.getTagCompound().hasNoTags()) return Reason.TAGGED;
        if (filterPotions.get() && stack.getItem() instanceof ItemPotion) return Reason.POTION;
        if (preset != null && preset.get().contains(key)) return Reason.PRESET;
        if (policy.get().equals("listed_junk")) return junk.get().contains(key) ? Reason.JUNK : Reason.UNLISTED;
        return !personal.get().isEmpty() || (preset != null && !preset.get().isEmpty()) ? Reason.OUTSIDE : Reason.UNLISTED;
    }
}
