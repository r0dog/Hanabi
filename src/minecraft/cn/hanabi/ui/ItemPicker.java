package cn.hanabi.ui;

import cn.hanabi.module.ItemSetting;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

final class ItemPicker implements SettingsPage {
    private static final int COLS = 9, ROWS = 7, CELL = 23;
    private final Minecraft mc;
    private final ItemSetting setting;
    private final EditField search;
    private final Map<String, ItemStack> catalog = new LinkedHashMap<>();
    private final List<String> results = new ArrayList<>();
    private int x, y, offset;

    ItemPicker(Minecraft mc, ItemSetting setting) {
        this.mc = mc;
        this.setting = setting;
        search = new EditField(mc, "", 80);
        List<ItemStack> variants = new ArrayList<>();
        for (Item item : Item.itemRegistry) {
            variants.clear();
            item.getSubItems(item, CreativeTabs.tabAllSearch, variants);
            if (variants.isEmpty())
                variants.add(new ItemStack(item));
            for (ItemStack stack : variants)
                if (stack != null)
                    catalog.putIfAbsent(ItemSetting.key(stack), stack);
        }
        filter();
    }

    private void filter() {
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        results.clear();
        offset = 0;
        for (Map.Entry<String, ItemStack> entry : catalog.entrySet()) {
            if (query.isEmpty() || entry.getKey().contains(query)
                    || entry.getValue().getDisplayName().toLowerCase(Locale.ROOT).contains(query))
                results.add(entry.getKey());
        }
    }

    private String at(int mx, int my) {
        int dx = mx - x - 16, dy = my - y - 72;
        if (dx < 0 || dy < 0 || dx >= COLS * CELL || dy >= ROWS * CELL)
            return null;
        int index = offset * COLS + (dy / CELL) * COLS + dx / CELL;
        return index < results.size() ? results.get(index) : null;
    }

    public void draw(GuiSpace space, int x, int y, int mx, int my) {
        this.x = x;
        this.y = y;
        HanabiUi.rounded(x + 16, y + 40, 208, 22, 2, 0xff383838);
        search.draw(space, x + 21, y + 45, 198, I18n.format("hanabi.find_item"));
        int end = Math.min(results.size(), (offset + ROWS) * COLS);
        String hover = at(mx, my);
        for (int i = offset * COLS; i < end; i++) {
            String key = results.get(i);
            int cx = x + 16 + (i % COLS) * CELL, cy = y + 72 + (i / COLS - offset) * CELL;
            Gui.drawRect(cx, cy, cx + 21, cy + 21,
                    setting.get().contains(key) ? 0xff507e94
                            : key.equals(hover) ? 0xff545454
                                                : 0xff333333);
        }
        RenderHelper.enableGUIStandardItemLighting();
        try {
            for (int i = offset * COLS; i < end; i++) {
                mc.getRenderItem().renderItemAndEffectIntoGUI(
                        catalog.get(results.get(i)), x + 18 + i % COLS * CELL, y + 74 + (i / COLS - offset) * CELL);
            }
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableDepth();
            GlStateManager.color(1, 1, 1, 1);
        }
        if (results.isEmpty())
            HanabiUi.text(mc, I18n.format("hanabi.no_items"), x + 16, y + 76, 10, -1, false);
        String caption = hover == null ? I18n.format("hanabi.selected", setting.get().size(), results.size())
                                       : catalog.get(hover).getDisplayName();
        HanabiUi.text(mc, caption, x + 16, y + 245, 10, -1, false);
    }
    public void click(int mx, int my, int button) {
        if (button != 0)
            return;
        if (mx >= x + 16 && mx < x + 224 && my >= y + 40 && my < y + 62) {
            search.click(mx, x + 21);
            return;
        }
        search.focus(false);
        String key = at(mx, my);
        if (key != null) {
            setting.select(key);
            mc.getHanabi().config().save();
        }
    }
    public boolean key(char ch, int code) {
        if (!search.key(ch, code))
            return false;
        filter();
        return true;
    }
    public void scroll(int delta) {
        offset = Math.max(0, Math.min(Math.max(0, (results.size() + COLS - 1) / COLS - ROWS), offset + delta));
    }
}
