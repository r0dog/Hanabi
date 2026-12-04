package cn.hanabi.ui;

import cn.hanabi.module.ItemSetting;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

final class ItemPicker implements SettingsPage {
    private static final int CELL = 23;
    private final int rows;
    private int columns = 9, width = 208;
    private final Minecraft mc;
    private final ItemSetting setting;
    private final EditField search;
    private final Map<String, ItemStack> catalog = new LinkedHashMap<>();
    private final List<String> results = new ArrayList<>();
    private int x, y, offset, firstRow;
    private float remainder;
    private final ScrollMotion smooth = new ScrollMotion();
    private final Animation scroll = new Animation(0);
    private final Map<String, Animation> selection = new java.util.HashMap<>();
    private final Map<String, Animation> hoverMotion = new java.util.HashMap<>();
    private final Runnable transition;

    ItemPicker(Minecraft mc, ItemSetting setting, Runnable transition) {
        this(mc, setting, transition, 7);
    }

    ItemPicker(Minecraft mc, ItemSetting setting, Runnable transition, int rows) {
        this.rows = rows;
        this.mc = mc;
        this.setting = setting;
        this.transition = transition;
        search = new EditField(mc, "", 80, true);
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
        smooth.reset();
        for (Map.Entry<String, ItemStack> entry : catalog.entrySet()) {
            if (query.isEmpty() || entry.getKey().contains(query)
                    || entry.getValue().getDisplayName().toLowerCase(Locale.ROOT).contains(query))
                results.add(entry.getKey());
        }
    }

    private int visibleRows() {
        return Math.max(1, Math.min(rows, (results.size() + columns - 1) / columns));
    }

    private String at(int mx, int my) {
        int dx = mx - x - 16, dy = my - y - 72;
        if (dx < 0 || dy < 0 || dx >= columns * CELL || dy >= visibleRows() * CELL)
            return null;
        if (dy + remainder < 0) return null;
        int index = firstRow * columns + (int)((dy + remainder) / CELL) * columns + dx / CELL;
        return index < results.size() ? results.get(index) : null;
    }

    public void draw(GuiSpace space, int x, int y, int width, int mx, int my) {
        this.width = width;
        columns = Math.max(1, width / CELL);
        offset = Math.min(offset, maxOffset());
        this.x = x;
        this.y = y;
        ControlStyle style = ControlStyle.of(mc);
        search.draw(space, x + 16, y + 40, width, 22, I18n.format("hanabi.find_item"), mx, my);
        float row = mc.getHanabi().clickGui().modern()
                ? smooth.offset(((results.size()+columns-1)/columns)*CELL,visibleRows()*CELL)/(float)CELL
                : scroll.toward(mc, offset, 34);
        firstRow = Math.max(0,(int)row);
        remainder = (row - firstRow) * CELL;
        int shown = visibleRows();
        int end = Math.min(results.size(), (firstRow + shown + 1) * columns);
        String hover = at(mx, my);
        space.clip(x+16, y+72, columns*CELL, shown*CELL);
        space.translate(0, -remainder);
        try {
            for (int i = firstRow*columns; i < end; i++) {
                String key = results.get(i);
                int cx = x+16 + (i%columns)*CELL, cy = y+72 + (i/columns-firstRow)*CELL;
                boolean chosen = setting.get().contains(key);
                float on = selection.computeIfAbsent(key, k -> new Animation(chosen ? 1 : 0)).toward(mc, chosen ? 1 : 0, 32);
                float hot = hoverMotion.computeIfAbsent(key, k -> new Animation(0)).toward(mc, key.equals(hover) ? 1 : 0, 38);
                int base = ControlStyle.mix(style.well, style.outline, hot*.6f);
                if (style == ControlStyle.AZURE)
                    HanabiUi.rounded(cx, cy, 21, 21, 0, ControlStyle.mix(base, 0xff0070c0, on));
                else UiShape.box(cx, cy, 21, 21, style.radius, base, ControlStyle.mix(style.outline, style.accent, on), .7f+.5f*on);
            }
            RenderHelper.enableGUIStandardItemLighting();
            try {
                for (int i = firstRow*columns; i < end; i++)
                    mc.getRenderItem().renderItemAndEffectIntoGUI(catalog.get(results.get(i)), x+18+i%columns*CELL,
                            y+74+(i/columns-firstRow)*CELL);
            } finally {
                RenderHelper.disableStandardItemLighting();
                GlStateManager.disableDepth();
                GlStateManager.color(1, 1, 1, 1);
            }
        } finally { space.translate(0, remainder); space.unclip(); }
        if (results.isEmpty())
            style.label(mc, I18n.format("hanabi.no_items"), x + 16, y + 82, 10, -1, false);
        String caption = hover == null ? I18n.format("hanabi.selected", setting.get().size(), results.size())
                                       : catalog.get(hover).getDisplayName();
        style.fittedLabel(mc, caption, x + 16, y + 89 + shown * CELL, 10, width, 0xffd8e2ec);
    }
    public void click(int mx, int my, int button) {
        if (button != 0)
            return;
        if (mx >= x + 16 && mx < x + 16 + width && my >= y + 40 && my < y + 62) {
            search.click(mx, x + 16);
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
        String previous = search.text();
        if (!search.key(ch, code))
            return false;
        if (!previous.equals(search.text())) {
            transition.run();
            filter();
            scroll.update(0, 0, false);
        }
        return true;
    }
    public int bodyHeight() { return 61 + visibleRows() * CELL; }
    public boolean focused() { return search.focused(); }
    public void blur() { search.focus(false); }
    private int maxOffset() { return Math.max(0, (results.size()+columns-1) / columns - rows); }
    public boolean wheel(int mx, int my, int delta) {
        if (mx < x+16 || mx >= x+16+columns*CELL || my < y+72 || my >= y+72+visibleRows()*CELL) return false;
        int previous = offset;
        scroll(delta);
        return previous != offset;
    }
    public void smoothScroll(double delta) { smooth.wheel(delta,CELL); }
    public void scroll(int delta) {
        offset = Math.max(0, Math.min(maxOffset(), offset + delta));
    }
}
