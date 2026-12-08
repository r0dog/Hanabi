package cn.hanabi.ui;

import cn.hanabi.module.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

final class SettingsEditor {
    static final int W = 240, H = 280, HEADER = 40, BOTTOM = 275;
    private final Minecraft mc;
    private final ClientModule module;
    private final KeybindControl keybind;
    private final Animation entrance = new Animation(1), scrollMotion = new Animation(0);
    private final Set<String> collapsed = new HashSet<>();
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, List<Setting<?>>> groups = new LinkedHashMap<>();
    private final ModeCombo combo;
    private Setting.Slider dragging;
    private Row editing;
    private SettingsPage page;
    private String pageTitle;
    private int x, y, scroll;
    private float sheetY, drawnScroll, contentHeight;
    private GuiSpace space;

    SettingsEditor(Minecraft mc, ClientModule module, KeybindControl keybind, ModeCombo combo) {
        this.mc = mc;
        this.module = module;
        this.keybind = keybind;
        this.combo = combo;
        for (Setting<?> s : module.settings()) groups.computeIfAbsent(s.group(), k -> new ArrayList<>()).add(s);
        for (Map.Entry<String, List<Setting<?>>> group : groups.entrySet()) {
            rows.add(new Row(group.getKey(), null));
            for (Setting<?> s : group.getValue()) rows.add(new Row(group.getKey(), s));
        }
    }

    static String title(Setting<?> setting) { return I18n.format("hanabi.setting." + setting.id); }
    static String choice(Setting.Mode setting, String id) {
        return choiceLabel(setting.choiceKey(id), id);
    }
    static String choice(String id) {
        return choiceLabel("hanabi.value." + id, id);
    }
    private static String choiceLabel(String key, String id) {
        return I18n.getLocaleProperties().containsKey(key) ? I18n.format(key) : id;
    }

    private final class Row {
        final String group;
        final Setting<?> setting;
        final EditField field;
        final Animation height, hover = new Animation(0), value;
        float top, shown;
        Row(String group, Setting<?> s) {
            this.group = group;
            this.setting = s;
            height = new Animation(targetHeight());
            value = new Animation(s instanceof Setting.Option && ((Setting.Option)s).get() ? 1
                    : s instanceof Setting.Slider ? ((Setting.Slider)s).fraction() : 0);
            field = s instanceof Setting.Text ? new EditField(mc, ((Setting.Text)s).get(), ((Setting.Text)s).limit) : null;
        }
        int targetHeight() {
            if (setting == null) {
                for (Setting<?> s : groups.get(group)) if (s.visible()) return 19;
                return 0;
            }
            if (!setting.visible() || collapsed.contains(group)) return 0;
            return 30;
        }
    }

    boolean contains(int mx, int my) {
        return mx >= x && mx < x + W && my >= sheetY && my < sheetY + H;
    }
    private void layout() {
        contentHeight = 0;
        for (Row r : rows) {
            r.top = contentHeight;
            r.shown = r.height.toward(mc, r.targetHeight(), 26);
            contentHeight += r.shown;
        }
        scroll = Math.min(scroll, maxScroll());
        drawnScroll = scrollMotion.toward(mc, scroll, 34);
    }
    private int maxScroll() { return Math.max(0, (int)Math.ceil(contentHeight) - (BOTTOM - HEADER)); }

    void draw(GuiSpace space, int mx, int my) {
        this.space = space;
        x = (space.w - W) / 2;
        y = (space.h - H) / 2;
        sheetY = y + 14 * entrance.toward(mc, 0, 36);
        if (mc.getHanabi().clickGui().glass()) {
            // One frosted card over whatever is on screen now, the panels under it included.
            LiquidGlass.capture();
            LiquidGlass.space(space.pixels(), mx, my);
            LiquidGlass.card(x, sheetY, W, H, 14, 1, .68f, 4 / space.pixels(), .08f);
        }
        space.translate(x, sheetY);
        try {
            drawSheet(space, mx - x, (int)Math.floor(my - sheetY));
        } finally { space.translate(-x, -sheetY); }
    }

    private void drawSheet(GuiSpace space, int mx, int my) {
        boolean glass = mc.getHanabi().clickGui().glass();
        ControlStyle style = glass ? ControlStyle.GLASS : ControlStyle.CLASSIC;
        int opacity = (int)Math.round(mc.getHanabi().clickGui().sheetOpacity.get() * 2.55);
        if (!glass) UiShape.box(0, 0, W, H, 6, opacity << 24 | 0x202022, 0x486f6d69, .8f);
        HanabiUi.rounded(16, 33, W - 32, .75f, .35f, glass ? 0x1affffff : 0x41696565);
        if (page != null) {
            style.chevron(16, 18, 180);
            style.label(mc, pageTitle, 31, 18, 13, -1, false);
        } else {
            style.label(mc, ModulePanel.label(module), 16, 19.5f, 13, -1, false);
            HanabiUi.icon(mc, module.category.ordinal(), 210, 12, 15);
        }
        if (page != null) {
            page.draw(space, 0, 0, 208, mx, my);
            return;
        }
        layout();
        space.clip(4, HEADER, W-8, BOTTOM - HEADER);
        try {
            for (Row r : rows) {
                float t = HEADER + r.top - drawnScroll;
                if (r.shown < .3f || t + r.shown <= HEADER || t >= BOTTOM) continue;
                space.translate(0, t);
                space.clip(6, 0, W-12, r.shown);
                try { drawRow(style, r, mx, my - t); }
                finally { space.unclip(); space.translate(0, -t); }
            }
        } finally { space.unclip(); }
        if (contentHeight > BOTTOM - HEADER + .5f) {
            float v = BOTTOM - HEADER;
            HanabiUi.rounded(235, HEADER + drawnScroll*v/contentHeight, 1.5f, v*v/contentHeight, .75f, 0x88c2c1c1);
        }
    }

    private void drawRow(ControlStyle style, Row row, int mx, float my) {
        Setting<?> s = row.setting;
        boolean over = mx >= (s == null ? 12 : 126) && mx < 226 && my >= 0 && my < row.shown;
        if (s instanceof Setting.Mode) over = mx >= 130 && mx < 220 && my >= 2 && my < 22;
        float hot = row.hover.toward(mc, over ? 1 : 0, 38);
        if (s == null) {
            style.label(mc, I18n.format("hanabi.group." + row.group), 16, 8, 9, 0xffc4c3c2, false);
            HanabiUi.rounded(211, 7.5f, 6, 1, .5f, style.accent);
            float fold = row.value.toward(mc, collapsed.contains(row.group) ? 1 : 0, 32);
            HanabiUi.rounded(213.5f, 8-3*fold, 1, 6*fold, .5f, style.accent);
            return;
        }
        if (s instanceof KeybindSetting) {
            keybind.draw(mc, style, (KeybindSetting)s, 20, 130, 2, 90, hot);
            return;
        }
        style.label(mc, title(s), 20, 12.5f, 10, 0xfff0eff1, false);
        if (s instanceof Setting.Option) {
            style.toggle(mc, 202, 7, row.value.toward(mc, ((Setting.Option)s).get() ? 1 : 0, 32), hot);
        } else if (s instanceof Setting.Slider) {
            Setting.Slider a = (Setting.Slider)s;
            float fraction = row.value.toward(mc, a.fraction(), dragging == a ? 0 : 30);
            style.track(130, 15, 90, fraction, hot);
            if (hot > .015f || dragging == a)
                style.label(mc, a.formatted(), 130 + 90*fraction, 5, 8,
                        (Math.round(255 * (dragging == a ? 1 : hot)) << 24) | 0xffffff, true);
        } else if (s instanceof Setting.Mode) {
            combo.field(mc, space, style, (Setting.Mode)s, 130, 2, 90, 20, hot);
        } else if (s instanceof ItemSetting || s instanceof ModuleSelection) {
            style.field(mc, 130, 2, 90, 20, hot, 0);
            String label = I18n.format("hanabi.pick", ((Set<?>)s.get()).size());
            UiIcon.PACKAGE.draw(mc, 135, 6, 11, style.accent);
            style.fittedLabel(mc, label, 151, 12, 10, 51, -1);
            style.chevron(211, 12, 0);
        } else if (s instanceof ColorSetting) {
            UiIcon.PALETTE.draw(mc, 131, 6, 12, style.accent);
            style.preview(148, 4, 72, 16, ((ColorSetting)s).get(), hot);
        } else if (row.field != null) {
            row.field.draw(space, 130, 2, 90, 21, "", mx, (int)Math.floor(my));
        }
    }

    void click(int mx, int my, int button) {
        if (button != 0 || space == null) return;
        int dx = mx - x, dy = (int)Math.floor(my - sheetY);
        if (page != null) {
            if (dy < 35 && dx < 42) back();
            else page.click(dx, dy, button);
            return;
        }
        flushText();
        if (dy < HEADER || dy >= BOTTOM) return;
        float pos = dy - HEADER + drawnScroll;
        for (Row r : rows) {
            if (pos < r.top || pos >= r.top + r.shown || r.targetHeight() == 0) continue;
            Setting<?> s = r.setting;
            if (s == null) {
                if (!collapsed.remove(r.group)) collapsed.add(r.group);
            } else if (dx >= 126 && dx <= 228) {
                if (s instanceof KeybindSetting) {
                    keybind.listen((KeybindSetting)s);
                } else if (s instanceof Setting.Mode) {
                    if (dx >= 130 && dx < 220 && pos - r.top >= 2 && pos - r.top < 22)
                        combo.open((Setting.Mode)s);
                } else if (s instanceof Setting.Option) {
                    Setting.Option a = (Setting.Option)s;
                    a.set(!a.get());
                } else if (s instanceof Setting.Slider) {
                    dragging = (Setting.Slider)s;
                    move(mx, my);
                } else if (r.field != null) {
                    editing = r;
                    r.field.click(dx, 130);
                } else if (s instanceof ColorSetting || s instanceof ItemSetting || s instanceof ModuleSelection) {
                    transitionPage();
                    openPage(s);
                }
            }
            if (dragging == null) mc.getHanabi().config().save();
            return;
        }
    }
    void openPage(Setting<?> s) {
        if (s instanceof ColorSetting) page = new ColorPicker(mc, (ColorSetting)s, this::transitionPage);
        else if (s instanceof ItemSetting) page = new ItemPicker(mc, (ItemSetting)s, this::transitionPage);
        else if (s instanceof ModuleSelection) page = new ModulePicker(mc, (ModuleSelection)s, 9);
        else return;
        pageTitle = title(s);
    }
    private void transitionPage() {
        if (space != null) UiTransition.region(mc, space, x - 1, (int)sheetY - 1, W + 2, H + 2);
    }
    void move(int mx, int my) {
        if (page != null) page.move(mx - x, (int)Math.floor(my - sheetY));
        if (dragging != null) dragging.set(dragging.min + (dragging.max - dragging.min) * (mx - x - 130) / 90d);
    }
    void release() {
        if (page != null) page.release();
        dragging = null;
        mc.getHanabi().config().save();
    }
    void smoothScroll(double delta) {
        if (page != null) page.smoothScroll(delta);
    }
    void scroll(int delta) {
        if (page != null) page.scroll(delta);
        else scroll = Math.max(0, Math.min(maxScroll(), scroll + delta * 22));
    }
    boolean key(char ch, int code) {
        if (page != null) return page.key(ch, code);
        if (editing == null) return false;
        if (code == 28) { flushText(); return true; }
        if (!editing.field.key(ch, code)) return false;
        ((Setting.Text)editing.setting).set(editing.field.text());
        return true;
    }
    private void flushText() {
        if (editing == null) return;
        editing.field.focus(false);
        editing = null;
        mc.getHanabi().config().save();
    }
    boolean back() {
        release();
        flushText();
        if (page != null) {
            transitionPage();
            page = null;
            return true;
        }
        return false;
    }
}
