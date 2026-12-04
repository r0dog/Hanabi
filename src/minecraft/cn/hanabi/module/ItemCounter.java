package cn.hanabi.module;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

public final class ItemCounter extends ClientModule {
    private final Setting.Choice mode =
            setting("items", new Setting.Choice("selection", "single", "single", "multiple"));
    private final ItemSetting one =
            setting("items", new ItemSetting("item", false, "minecraft:apple"), () -> mode.get().equals("single"));
    private final ItemSetting many = setting(
            "items", new ItemSetting("items", true, "minecraft:apple"), () -> mode.get().equals("multiple"));

    public ItemCounter() {
        super("item_counter", Category.PLAYER, false);
    }

    @Override
    protected void renderHud(Minecraft mc) {
        Set<String> selected = one.visible() ? one.get() : many.get();
        int total = 0;
        for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
            if (stack != null && selected.contains(ItemSetting.key(stack)))
                total += stack.stackSize;
        }
        mc.fontRendererObj.drawStringWithShadow(
                net.minecraft.client.resources.I18n.format("hanabi.count", total), 5, 42, 0xffffffff);
    }
}
