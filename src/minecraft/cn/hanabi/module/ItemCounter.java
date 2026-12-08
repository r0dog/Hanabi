package cn.hanabi.module;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

public final class ItemCounter extends ClientModule {
    private final Setting.Mode mode =
            setting("items", new Setting.Mode("selection", "single", "single", "multiple"));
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
        if (cn.hanabi.ui.GlassHud.active(mc)) {
            cn.hanabi.ui.GlassHud.counter("Items " + total);
            return;
        }
        String text = net.minecraft.client.resources.I18n.format("hanabi.count", total);
        java.awt.Rectangle bounds = cn.hanabi.ui.ModernClickGui.anchor(mc, cn.hanabi.ui.ModernClickGui.Part.COUNTER,
                5, 42, mc.fontRendererObj.getStringWidth(text), mc.fontRendererObj.FONT_HEIGHT);
        mc.fontRendererObj.drawStringWithShadow(text, bounds.x, bounds.y, 0xffffffff);
    }
}
