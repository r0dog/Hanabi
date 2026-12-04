package cn.hanabi.knife;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

public enum WeaponTarget {
    ALL("all", null),
    SWORDS("swords", ALL),
    WOODEN_SWORD("wooden_sword", SWORDS), STONE_SWORD("stone_sword", SWORDS),
    IRON_SWORD("iron_sword", SWORDS), GOLDEN_SWORD("golden_sword", SWORDS), DIAMOND_SWORD("diamond_sword", SWORDS),
    AXES("axes", ALL),
    WOODEN_AXE("wooden_axe", AXES), STONE_AXE("stone_axe", AXES), IRON_AXE("iron_axe", AXES),
    GOLDEN_AXE("golden_axe", AXES), DIAMOND_AXE("diamond_axe", AXES),
    BOW("bow", ALL);

    public final String key;
    public final WeaponTarget parent;
    private static final Map<ResourceLocation, WeaponTarget> ITEMS = new HashMap<>();
    static {
        for (WeaponTarget target : values()) {
            if (target.isItem()) ITEMS.put(new ResourceLocation(target.key), target);
        }
    }

    WeaponTarget(String key, WeaponTarget parent) {
        this.key = key;
        this.parent = parent;
    }

    public boolean isItem() { return this != ALL && this != SWORDS && this != AXES; }

    public static WeaponTarget of(ItemStack stack) {
        if (stack == null) return null;
        return ITEMS.get(Item.itemRegistry.getNameForObject(stack.getItem()));
    }

    public String label() {
        if (!isItem()) return I18n.format("hanabi.knife.target." + key);
        return new ItemStack(Item.getByNameOrId("minecraft:" + key)).getDisplayName();
    }
}
