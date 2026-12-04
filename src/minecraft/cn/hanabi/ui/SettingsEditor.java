package cn.hanabi.ui;

import cn.hanabi.module.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;

final class SettingsEditor extends Gui {
    static final int W = 240, H = 280, HEADER = 40, BOTTOM = 275;
    private final Minecraft mc;
    private final ClientModule module;
    private final boolean azure;
    private final Animation entrance = new Animation(1);
    private final Set<String> collapsed = new HashSet<>();
    private final Map<Setting.Option, Animation> switches = new HashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private Setting.Mode dropdown;
    private Setting.Slider dragging;
    private Setting.Text editing;
    private EditField field;
    private SettingsPage page;
    private String pageTitle;
    private int x, y, scroll, contentHeight;

    SettingsEditor(Minecraft mc, ClientModule module) {
        this.mc = mc;
        this.module = module;
        this.azure = mc.getHanabi().config().azureGui();
        rebuild();
    }
    static String title(Setting<?> setting) {
        return I18n.format("hanabi.setting." + setting.id);
    }
    static String choice(String id) {
        String key = "hanabi.value." + id;
        return I18n.getLocaleProperties().containsKey(key) ? I18n.format(key) : id;
    }
    private static final class Row {
        final String group;
        final Setting<?> setting;
        final String alternative;
        final int top, height;
        Row(String group, Setting<?> setting, String alternative, int top, int height) {
            this.group = group;
            this.setting = setting;
            this.alternative = alternative;
            this.top = top;
            this.height = height;
        }
    }
    private void add(String group, Setting<?> setting, String alt, int h) {
        rows.add(new Row(group, setting, alt, contentHeight, h));
        contentHeight += h;
    }
    private void rebuild() {
        rows.clear();
        contentHeight = 0;
        Map<String, List<Setting<?>>> groups = new LinkedHashMap<>();
        for (Setting<?> s : module.settings())
            if (s.visible())
                groups.computeIfAbsent(s.group(), k -> new ArrayList<>()).add(s);
        for (Map.Entry<String, List<Setting<?>>> entry : groups.entrySet()) {
            String group = entry.getKey();
            add(group, null, null, 19);
            if (collapsed.contains(group))
                continue;
            for (Setting<?> s : entry.getValue()) {
                add(group, s, null, s == dropdown ? 21 : 30);
                if (s == dropdown)
                    for (String option : dropdown.choices)
                        if (!option.equals(dropdown.get()))
                            add(group, s, option, 18);
            }
        }
        scroll = Math.min(scroll, Math.max(0, contentHeight - (BOTTOM - HEADER)));
    }

    boolean contains(int mx, int my) {
        return mx >= x && mx < x + W && my >= y && my < y + H;
    }
    void draw(GuiSpace space, int mx, int my) {
        x = (space.w - W) / 2;
        y = (space.h - H) / 2
                + Math.round(entrance.update(0, mc.getHanabi().animations().halfLife(34), mc.getHanabi().animate())
                        * space.h);
        int opacity = (int) Math.round(mc.getHanabi().animations().sheetOpacity.get() * 2.55);
        if (azure)
            AzurePage.Skin.NAVIBAR_NO.draw(mc, x, y, W, H);
        else
            HanabiUi.rounded(x, y, W, H, 4, (opacity << 24) | 0x1e1e1e);
        if (page != null) {
            HanabiUi.text(mc, "‹", x + 12, y + 9, 17, -1, false);
            HanabiUi.text(mc, pageTitle, x + 30, y + 12, 13, -1, false);
            page.draw(space, x, y, mx, my);
            return;
        }
        HanabiUi.text(mc, ModulePanel.label(module), x + 15, y + 12, 13, -1, false);
        HanabiUi.icon(mc, module.category.ordinal(), x + 210, y + 12, 15);
        space.clip(x, y + HEADER, W, BOTTOM - HEADER);
        try {
            for (Row r : rows) {
                int top = y + HEADER + r.top - scroll;
                if (top + r.height <= y + HEADER || top >= y + BOTTOM)
                    continue;
                drawRow(space, r, top, mx, my);
            }
        } finally {
            space.unclip();
        }
        if (contentHeight > BOTTOM - HEADER) {
            int v = BOTTOM - HEADER, t = y + HEADER + scroll * v / contentHeight;
            drawRect(x + 235, t, x + 236, t + v * v / contentHeight, 0x99ffffff);
        }
    }

    private void drawRow(GuiSpace space, Row row, int t, int mx, int my) {
        Setting<?> s = row.setting;
        if (s == null) {
            drawRect(x + 10, t, x + 230, t + 17, 0x45252525);
            HanabiUi.text(mc, I18n.format("hanabi.group." + row.group), x + 16, t + 3, 10, 0xffd0d0d0, false);
            HanabiUi.text(mc, collapsed.contains(row.group) ? "+" : "−", x + 213, t + 2, 11, -1, false);
            return;
        }
        if (row.alternative != null) {
            drawRect(x + 130, t, x + 220, t + 18, 0xffdfdfdf);
            drawRect(x + 131, t, x + 219, t + 17, 0xff272727);
            HanabiUi.centered(mc, choice(row.alternative), x + 175, t + 3, 10, -1, false);
            return;
        }
        HanabiUi.text(mc, title(s), x + 20, t + 8, 10, -1, false);
        if (s instanceof Setting.Option) {
            Setting.Option a = (Setting.Option) s;
            if (azure) {
                (a.get() ? AzurePage.Skin.VALUE_BOOLEAN_TRUE : AzurePage.Skin.VALUE_BOOLEAN_FALSE)
                        .draw(mc, x + 209, t + 7, 12, 12);
                return;
            }
            Animation anim = switches.computeIfAbsent(a, k -> new Animation(a.get() ? 1 : 0));
            switchAt(x + 205, t + 7,
                    anim.update(
                            a.get() ? 1 : 0, mc.getHanabi().animations().halfLife(40), mc.getHanabi().animate()));
        } else if (s instanceof Setting.Slider) {
            Setting.Slider a = (Setting.Slider) s;
            if (azure) {
                int fill = Math.round(90 * a.fraction());
                AzurePage.Skin.VALUE_BOOLEAN_FALSE.draw(mc, x + 130, t + 11, 90, 2);
                AzurePage.Skin.VALUE_BOOLEAN_TRUE.draw(mc, x + 130, t + 11, fill, 2);
                AzurePage.Skin.VALUE_BOOLEAN_TRUE.draw(mc, x + 128 + fill, t + 9, 6, 6);
            } else
                track(x + 130, t + 12, 90, a.fraction());
            if (a == dragging || (mx >= x + 120 && mx < x + 230 && my >= t && my < t + 28))
                HanabiUi.centered(mc, a.formatted(), x + 130 + 90 * a.fraction(), t - 3, 9, -1, false);
        } else if (s instanceof Setting.Mode) {
            if (azure)
                AzurePage.Skin.VALUE_MENU.draw(mc, x + 130, t + 2, 90, 19);
            else {
                HanabiUi.rounded(x + 130, t + 2, 90, 19, 2, 0xffdfdfdf);
                HanabiUi.rounded(x + 131, t + 3, 88, 17, 2, 0xff1e1e1e);
            }
            HanabiUi.centered(mc, choice(((Setting.Mode) s).get()), x + 175, t + 6, 10, -1, false);
        } else if (s instanceof ColorSetting) {
            ColorSetting.Paint paint = ((ColorSetting) s).get();
            long now = System.currentTimeMillis();
            drawRect(x + 130, t + 4, x + 220, t + 20, 0xff666666);
            for (int i = 0; i < 12; i++) {
                int l = 130 + 90 * i / 12, r = 130 + 90 * (i + 1) / 12;
                int a = paint.sample(i / 12f, now), b = paint.sample((i + 1) / 12f, now);
                HanabiUi.gradient(x + l, t + 5, r - l, 14, a, b, a, b);
            }
        } else if (s instanceof ItemSetting) {
            HanabiUi.rounded(x + 130, t + 3, 90, 18, 2, 0xff393939);
            HanabiUi.centered(
                    mc, I18n.format("hanabi.pick", ((ItemSetting) s).get().size()), x + 175, t + 6, 10, -1, false);
        } else if (s instanceof Setting.Text) {
            drawRect(x + 130, t + 3, x + 220, t + 22, 0xff393939);
            if (editing == s)
                field.draw(space, x + 134, t + 6, 82, "");
            else {
                space.clip(x + 134, t, 82, 24);
                try {
                    HanabiUi.text(mc, ((Setting.Text) s).get(), x + 134, t + 6, 10, -1, false);
                } finally {
                    space.unclip();
                }
            }
        }
    }

    static void switchAt(int x, int y, float amount) {
        HanabiUi.rounded(x + 1, y + 1, 18, 8, 4, 0xff464646);
        int travel = Math.round(10 * amount);
        HanabiUi.rounded(x + 1, y + 1, 8 + travel, 8, 4, 0xffb4b4b4);
        HanabiUi.rounded(x + travel, y, 10, 10, 5, -1);
    }
    static void track(int x, int y, int width, float fraction) {
        int v = Math.round(width * fraction);
        drawRect(x, y - 1, x + width, y + 1, 0xff464646);
        drawRect(x, y - 1, x + v, y + 1, -1);
        HanabiUi.rounded(x + v - 2, y - 2, 4, 4, 2, -1);
    }

    void click(int mx, int my, int button) {
        if (button != 0)
            return;
        if (page != null) {
            if (my < y + 35 && mx < x + 42)
                back();
            else
                page.click(mx, my, button);
            return;
        }
        flushText();
        if (my < y + HEADER || my >= y + BOTTOM)
            return;
        int dy = my - (y + HEADER) + scroll, dx = mx - x;
        for (Row r : rows)
            if (dy >= r.top && dy < r.top + r.height) {
                Setting<?> s = r.setting;
                if (s == null) {
                    if (!collapsed.remove(r.group))
                        collapsed.add(r.group);
                    dropdown = null;
                } else if (dx >= 126 && dx <= 228) {
                    if (r.alternative != null) {
                        dropdown.set(r.alternative);
                        dropdown = null;
                    } else if (s instanceof Setting.Mode)
                        dropdown = dropdown == s ? null : (Setting.Mode) s;
                    else if (s instanceof Setting.Option) {
                        Setting.Option a = (Setting.Option) s;
                        a.set(!a.get());
                    } else if (s instanceof Setting.Slider) {
                        dragging = (Setting.Slider) s;
                        move(mx, my);
                    } else if (s instanceof Setting.Text) {
                        editing = (Setting.Text) s;
                        field = new EditField(mc, editing.get(), editing.limit);
                        field.click(mx, x + 134);
                    } else if (s instanceof ColorSetting) {
                        page = new ColorPicker(mc, (ColorSetting) s);
                        pageTitle = title(s);
                    } else if (s instanceof ItemSetting) {
                        page = new ItemPicker(mc, (ItemSetting) s);
                        pageTitle = title(s);
                    }
                }
                rebuild();
                if (dragging == null)
                    mc.getHanabi().config().save();
                return;
            }
    }
    void move(int mx, int my) {
        if (page != null)
            page.move(mx, my);
        if (dragging != null) {
            double old = dragging.get();
            dragging.set(dragging.min + (dragging.max - dragging.min) * (mx - x - 130) / 90d);
            if (old != dragging.get())
                rebuild();
        }
    }
    void release() {
        if (page != null)
            page.release();
        dragging = null;
        mc.getHanabi().config().save();
    }
    void scroll(int delta) {
        if (page != null)
            page.scroll(delta);
        else
            scroll = Math.max(0, Math.min(Math.max(0, contentHeight - (BOTTOM - HEADER)), scroll + delta * 22));
    }
    boolean key(char ch, int code) {
        if (page != null)
            return page.key(ch, code);
        if (editing == null)
            return false;
        if (code == 28) {
            flushText();
            return true;
        }
        if (field.key(ch, code)) {
            editing.set(field.text());
            rebuild();
            return true;
        }
        return false;
    }
    private void flushText() {
        if (editing != null) {
            editing.set(field.text());
            editing = null;
            field = null;
            mc.getHanabi().config().save();
        }
    }
    boolean back() {
        release();
        flushText();
        if (page != null) {
            page = null;
            rebuild();
            return true;
        }
        if (dropdown != null) {
            dropdown = null;
            rebuild();
            return true;
        }
        return false;
    }
}
