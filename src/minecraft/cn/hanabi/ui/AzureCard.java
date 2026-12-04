package cn.hanabi.ui;

import cn.hanabi.module.ClientModule;
import cn.hanabi.module.ColorSetting;
import cn.hanabi.module.ItemSetting;
import cn.hanabi.module.ModuleSelection;
import cn.hanabi.module.Setting;
import cn.hanabi.module.KeybindSetting;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

/** A module owns its controls, disclosures and text focus. All geometry is local to the card. */
final class AzureCard {
    static final int HEADER = 34, PAD = 12;
    private static final int GROUP = 26, ROW = 30, SLIDER = 39, CHOICE = 21;
    private static final int INK = 0xffeef3f8, MUTED = 0xffbdcfdf;
    private static final ControlStyle STYLE = ControlStyle.AZURE;
    final ClientModule module;
    int x, width;
    float top, height;
    private final Minecraft mc;
    private final KeybindControl keybind;
    private final List<Line> lines = new ArrayList<>();
    private final Animation enable, disclosure;
    private boolean expanded;
    private Line detail, editing;
    private SettingsPage page;
    private Setting.Slider dragging;
    private int trackWidth;
    private boolean reveal, draggingThumb;
    private float thumbGrab;
    private GuiSpace space;
    private float screenY, innerScroll, drawnInner, innerLimit;
    private final Animation innerMotion = new Animation(0);

    private static final class Group {
        final String name;
        final List<Setting<?>> settings = new ArrayList<>();
        boolean open = true;
        Group(String name) { this.name = name; }
        boolean visible() {
            for (Setting<?> setting : settings) if (setting.visible()) return true;
            return false;
        }
    }
    private final class Line {
        final Group group;
        final Setting<?> setting;
        final Animation height, extra = new Animation(0), indicator, hover = new Animation(0);
        final EditField field;
        float y, shown, below;
        boolean active;
        Line(Group group, Setting<?> setting) {
            this.group = group;
            this.setting = setting;
            field = setting instanceof Setting.Text ?
                    new EditField(mc, ((Setting.Text)setting).get(), ((Setting.Text)setting).limit) : null;
            indicator = new Animation(setting == null ? 1 :
                    setting instanceof Setting.Option && ((Setting.Option)setting).get() ? 1 : 0);
            height = new Animation(visible() ? normalHeight() : 0);
        }
        boolean visible() {
            return expanded && (setting == null ? group.visible() : group.open && setting.visible());
        }
        int normalHeight() { return setting == null ? GROUP : setting instanceof Setting.Slider ? SLIDER : ROW; }
        int valueX() { return Math.max(PAD + 62, width / 2); }
    }

    AzureCard(Minecraft mc, ClientModule module, KeybindControl keybind) {
        this.mc = mc;
        this.module = module;
        this.keybind = keybind;
        expanded = mc.getHanabi().clickGui().inline.get();
        enable = new Animation(module.isEnabled() ? 1 : 0);
        disclosure = new Animation(expanded ? 1 : 0);
        Map<String, Group> groups = new LinkedHashMap<>();
        for (Setting<?> s : module.settings())
            groups.computeIfAbsent(s.group(), Group::new).settings.add(s);
        for (Group group : groups.values()) {
            if (groups.size() > 1 || !"general".equals(group.name)) lines.add(new Line(group, null));
            for (Setting<?> s : group.settings) lines.add(new Line(group, s));
        }
    }

    private int extraHeight() {
        if (detail == null) return 0;
        return page == null ? ((Setting.Mode)detail.setting).choices.size() * CHOICE + 4 : page.bodyHeight() + 10;
    }

    void measure(int width, int viewport) {
        this.width = width;
        if (detail != null && !detail.visible()) closeDetail();
        if (editing != null && !editing.visible()) blur();
        float bottom = HEADER;
        for (Line line : lines) {
            line.y = bottom;
            line.active = line.visible();
            line.shown = line.height.toward(mc, line.active ? line.normalHeight() : 0, 30);
            line.below = line.extra.toward(mc, line == detail ? extraHeight() : 0, 32);
            bottom += line.shown + line.below;
        }
        float naturalHeight = bottom + Math.min(8, bottom - HEADER);
        height = Math.min(naturalHeight, viewport);
        innerLimit = naturalHeight - height;
        if (reveal && detail != null) {
            float start = detail.y - HEADER;
            float end = detail.y + detail.normalHeight() + extraHeight() + 8;
            innerScroll = Math.min(start, Math.max(innerScroll, end - height));
        }
        innerScroll = Math.max(0, Math.min(innerLimit, innerScroll));
        drawnInner = Math.min(innerLimit, innerMotion.toward(mc, innerScroll, draggingThumb ? 0 : 32));
    }

    void draw(GuiSpace space, float screenY, int mx, int my) {
        this.space = space;
        this.screenY = screenY;
        space.translate(x, screenY);
        try {
            float opacity = mc.getHanabi().clickGui().cardOpacity.get().floatValue() / 100f;
            int cardHeight = Math.round(height);
            // The original texture is pure black with 60% alpha across the entire card.
            AzurePage.Skin.NAVIBAR_NO.draw(mc, 0, 0, width, cardHeight, Math.min(1f, opacity / .6f));
            if (opacity > .6f) {
                int extraAlpha = Math.round(255 * (opacity - .6f) / .4f);
                HanabiUi.rounded(0, 0, width, cardHeight, 0, extraAlpha << 24);
            }
            moduleIcon().draw(mc, PAD, 10, 14, 0xffadcce1);
            STYLE.fittedLabel(mc, ModulePanel.label(module), PAD + 21, HEADER * .5f, 12, width - 100, INK);
            if (module != mc.getHanabi().clickGui()) drawSwitch(space);
            float open = disclosure.toward(mc, expanded ? 1 : 0, 36);
            UiIcon.CHEVRON.draw(mc, width - PAD - 10, 12, 10, MUTED, 90 * open);
            space.clip(0, HEADER, width, height - HEADER);
            space.translate(0, -drawnInner);
            int bodyMouse = my < HEADER ? -1 : (int)Math.floor(my + drawnInner);
            try {
                for (Line line : lines) {
                    int y = (int)Math.floor(line.y);
                    if (y - drawnInner >= height || y + line.shown + line.below - drawnInner <= HEADER) continue;
                    if (line.shown > .5f) {
                        space.clip(0, line.y, width, line.shown);
                        try { drawLine(space, line, y, mx, bodyMouse); }
                        finally { space.unclip(); }
                    }
                    if (line == detail && line.below > .5f) {
                        int start = (int)Math.round(line.y + line.shown);
                        space.clip(PAD, start, width - 2 * PAD, line.below);
                        try { drawDetail(space, start, mx, bodyMouse); }
                        finally { space.unclip(); }
                    }
                }
            } finally { space.translate(0, drawnInner); space.unclip(); }
            if (innerLimit > 0) {
                HanabiUi.rounded(width - 3, thumbTop(), 2, thumbHeight(), 0, 0x997e9ab4);
            }
        } finally { space.translate(-x, -screenY); }
    }

    private float thumbHeight() {
        float body = height - HEADER;
        return Math.max(18, body * body / (body + innerLimit));
    }
    private float thumbTop() {
        return HEADER + drawnInner * (height - HEADER - thumbHeight()) / innerLimit;
    }

    private UiIcon moduleIcon() {
        switch (module.id) {
            case "fps": return UiIcon.GAUGE;
            case "animations": return UiIcon.ACTIVITY;
            case "click_gui": return UiIcon.PANELS;
            case "item_counter": return UiIcon.PACKAGE;
            default: return UiIcon.SLIDERS;
        }
    }
    private void drawSwitch(GuiSpace space) {
        float on = enable.toward(mc, module.isEnabled() ? 1 : 0, 30);
        int left = width - PAD - 44;
        AzurePage.Skin.MOD_DISABLE_BG.draw(mc, left, 12, 22, 11, 1 - on);
        AzurePage.Skin.MOD_ENABLE_BG.draw(mc, left, 12, 22, 11, on);
        space.translate(11 * on, 0);
        AzurePage.Skin.MOD_DISABLE_BUTTON.draw(mc, left, 12, 11, 11, 1 - on);
        AzurePage.Skin.MOD_ENABLE_BUTTON.draw(mc, left, 12, 11, 11, on);
        space.translate(-11 * on, 0);
    }

    private void drawLine(GuiSpace space, Line line, int y, int mx, int my) {
        Setting<?> s = line.setting;
        boolean over = mx >= PAD && mx < width - PAD && my >= y && my < y + line.shown;
        float hot = line.hover.toward(mc, over ? 1 : 0, 34);
        if (s == null) {
            String name = I18n.format("hanabi.group." + line.group.name);
            STYLE.fittedLabel(mc, name, PAD, y + 13.5f, 9, width - 2 * PAD - 18, MUTED);
            float open = line.indicator.toward(mc, line.group.open ? 1 : 0, 32);
            UiIcon.CHEVRON.draw(mc, width - PAD - 9, y + 9, 9, MUTED, 90 * open);
            return;
        }
        int valueX = line.valueX(), right = width - PAD, valueWidth = right - valueX;
        if (s instanceof KeybindSetting) {
            keybind.draw(mc, STYLE, (KeybindSetting)s, PAD, valueX, y + 4, valueWidth, hot);
            return;
        }
        String title = SettingsEditor.title(s);
        if (s instanceof Setting.Slider) {
            Setting.Slider slider = (Setting.Slider)s;
            String number = slider.formatted();
            float numberX = right - STYLE.width(mc, number, 10);
            STYLE.fittedLabel(mc, title, PAD, y + 11.5f, 10, (int)numberX - PAD - 8, INK);
            STYLE.label(mc, number, numberX, y + 11.5f, 10, MUTED, false);
            STYLE.track(PAD + 2, y + 27, width - 2 * PAD - 4, slider.fraction(), hot);
            return;
        }
        STYLE.fittedLabel(mc, title, PAD, y + 14.5f, 10, (s instanceof Setting.Option ? right - 18 : valueX - 7) - PAD, INK);
        if (s instanceof Setting.Option) {
            float on = line.indicator.toward(mc, ((Setting.Option)s).get() ? 1 : 0, 30);
            AzurePage.Skin.VALUE_BOOLEAN_FALSE.draw(mc, right - 12, y + 9, 12, 12);
            AzurePage.Skin.VALUE_BOOLEAN_TRUE.draw(mc, right - 12, y + 9, 12, 12, on);
        } else if (line.field != null) {
            if (line != editing) line.field.replace(((Setting.Text)s).get());
            line.field.draw(space, valueX, y + 4, valueWidth, 21, "", mx, my);
        } else {
            float open = line.indicator.toward(mc, line == detail ? 1 : 0, 34);
            AzurePage.Skin.VALUE_MENU.draw(mc, valueX, y + 4, valueWidth, 21, .82f);
            if (s instanceof ColorSetting) {
                UiIcon.PALETTE.draw(mc, valueX + 5, y + 9, 11, MUTED);
                STYLE.preview(valueX + 20, y + 10, valueWidth - 37, 9, ((ColorSetting)s).get(), hot);
            } else {
                int start = valueX + 6;
                String value;
                if (s instanceof ItemSetting || s instanceof ModuleSelection) {
                    UiIcon.PACKAGE.draw(mc, start, y + 9, 11, MUTED);
                    start += 16;
                    value = I18n.format("hanabi.pick", ((java.util.Set<?>)s.get()).size());
                } else value = SettingsEditor.choice((Setting.Mode)s, ((Setting.Mode)s).get());
                STYLE.fittedLabel(mc, value, start, y + 14.5f, 10, right - start - 16, INK);
            }
            UiIcon.CHEVRON.draw(mc, right - 13, y + 10, 9, MUTED, 90 * open);
        }
    }

    private void drawDetail(GuiSpace space, int start, int mx, int my) {
        if (page != null) {
            page.draw(space, PAD - 16, start + 4 - 39, width - PAD * 2, mx, my);
            return;
        }
        Setting.Mode mode = (Setting.Mode)detail.setting;
        int left = detail.valueX(), right = width - PAD;
        for (int i = 0; i < mode.choices.size(); i++) {
            String choice = mode.choices.get(i);
            int y = start + i * CHOICE;
            boolean selected = choice.equals(mode.get());
            AzurePage.Skin.VALUE_MENU.draw(mc, left, y, right - left, CHOICE - 1, selected ? .9f : .55f);
            STYLE.fittedLabel(mc, SettingsEditor.choice(mode, choice), left + 6, y + (CHOICE - 1) * .5f, 10, right - left - 24, INK);
            if (selected) UiIcon.CHECK.draw(mc, right - 15, y + 5, 11, 0xff63c2ff);
        }
    }

    private void fadeDetail() {
        if (space != null && detail != null) {
            int y = (int)(screenY + detail.y - drawnInner);
            int start = Math.max(Math.max(AzurePage.CONTENT_TOP, (int)screenY + HEADER), y);
            int end = Math.min(Math.min(space.h, (int)(screenY + height)), y + detail.normalHeight() + extraHeight());
            if (start < end) UiTransition.region(mc, space, x, start, width, end - start);
        }
    }

    private void closeDetail() {
        if (page != null) { page.blur(); page.release(); }
        page = null;
        detail = null;
        reveal = false;
    }

    private void toggleDetail(Line line) {
        boolean opening = line != detail;
        if (detail != null) fadeDetail();
        closeDetail();
        if (!opening) return;
        detail = line;
        if (line.setting instanceof ColorSetting)
            page = new ColorPicker(mc, (ColorSetting)line.setting, this::fadeDetail);
        else if (line.setting instanceof ItemSetting)
            page = new ItemPicker(mc, (ItemSetting)line.setting, this::fadeDetail, 4);
        else if (line.setting instanceof ModuleSelection)
            page = new ModulePicker(mc, (ModuleSelection)line.setting, 5);
        reveal = true;
    }

    /** Return a scroll target which reveals the disclosure while keeping its trigger in view. */
    float revealTarget(float current, int viewport) {
        if (!reveal || detail == null) return current;
        if (Math.abs(detail.below - extraHeight()) < 1) reveal = false;
        return Math.max(0, Math.min(top, Math.max(current, top + height - viewport)));
    }
    void cancelReveal() { reveal = false; }
    void blur() {
        if (editing != null) {
            editing.field.focus(false);
            mc.getHanabi().config().save();
        }
        editing = null;
        if (page != null) page.blur();
        release();
    }
    boolean changingWidth() { return dragging == mc.getHanabi().clickGui().cardWidth; }
    boolean focused() { return editing != null || (page != null && page.focused()); }

    void click(int mx, int my, int button) {
        if (button != 0 && button != 1) return;
        if (my < HEADER) {
            blur();
            if (button == 0 && module != mc.getHanabi().clickGui() &&
                    mx >= width - PAD - 47 && mx < width - PAD - 18) {
                mc.getHanabi().modules().setEnabled(module.id, !module.isEnabled());
            } else {
                if (detail != null) fadeDetail();
                closeDetail();
                expanded = !expanded;
            }
            return;
        }
        if (button != 0) return;
        if (innerLimit > 0 && mx >= width - 8) {
            blur();
            draggingThumb = true;
            thumbGrab = my >= thumbTop() && my < thumbTop() + thumbHeight() ? my - thumbTop() : thumbHeight() / 2;
            move(mx, my);
            return;
        }
        my = (int)Math.floor(my + drawnInner);
        for (Line line : lines) {
            if (!line.active || my < line.y) continue;
            float dy = my - line.y;
            if (line == detail && dy >= line.shown && dy < line.shown + line.below) {
                if (page != null) {
                    int previousHeight = page.bodyHeight();
                    page.click(mx, my, button);
                    reveal = page.bodyHeight() > previousHeight;
                } else if (mx >= line.valueX() && mx < width - PAD) {
                    Setting.Mode mode = (Setting.Mode)line.setting;
                    int index = (my - Math.round(line.y + line.shown)) / CHOICE;
                    if (index >= 0 && index < mode.choices.size()) {
                        String next = mode.choices.get(index);
                        if (mode == mc.getHanabi().clickGui().mode && !next.equals(mode.get())) UiTransition.screen(mc);
                        else fadeDetail();
                        mode.set(next);
                        closeDetail();
                        mc.getHanabi().config().save();
                    }
                }
                return;
            }
            if (dy >= line.shown) continue;
            blur();
            Setting<?> s = line.setting;
            if (s == null) {
                if (detail != null && detail.group == line.group) { fadeDetail(); closeDetail(); }
                line.group.open = !line.group.open;
            } else if (s instanceof KeybindSetting) {
                if (mx >= line.valueX() && mx < width - PAD) {
                    closeDetail();
                    keybind.listen((KeybindSetting)s);
                }
            } else if (s instanceof Setting.Option) {
                Setting.Option option = (Setting.Option)s;
                option.set(!option.get());
            } else if (s instanceof Setting.Slider) {
                if (dy >= 18) {
                    dragging = (Setting.Slider)s;
                    trackWidth = width - 2 * PAD - 4;
                    move(mx, my);
                }
            } else if (line.field != null) {
                if (mx >= line.valueX() && mx < width - PAD) {
                    editing = line;
                    line.field.click(mx, line.valueX());
                }
            } else toggleDetail(line);
            mc.getHanabi().config().save();
            return;
        }
        blur();
    }

    void move(int mx, int my) {
        if (draggingThumb) {
            innerScroll = Math.max(0, Math.min(innerLimit, (my - HEADER - thumbGrab) * innerLimit /
                    Math.max(1, height - HEADER - thumbHeight())));
            return;
        }
        if (dragging != null) dragging.set(dragging.min + (dragging.max - dragging.min)
                * (mx - PAD - 2) / trackWidth);
        if (page != null) page.move(mx, (int)Math.floor(my + drawnInner));
    }
    void release() {
        draggingThumb = false;
        if (page != null) page.release();
        if (dragging != null) mc.getHanabi().config().save();
        dragging = null;
    }
    boolean key(char ch, int key) {
        if (key == 1 && focused()) { blur(); return true; }
        if (editing != null) {
            if (key == 28) { blur(); return true; }
            if (editing.field.key(ch, key)) {
                ((Setting.Text)editing.setting).set(editing.field.text());
                return true;
            }
        }
        if (page != null && page.key(ch, key)) return true;
        if (!focused() && innerLimit > 0 && (key == 201 || key == 209 || key == 199 || key == 207)) {
            reveal = false;
            innerScroll = key == 199 ? 0 : key == 207 ? innerLimit :
                    Math.max(0, Math.min(innerLimit, innerScroll + (key == 201 ? -1 : 1) * (height - HEADER) * .85f));
            return true;
        }
        if (key == 1 && detail != null) { fadeDetail(); closeDetail(); return true; }
        return false;
    }
    boolean wheel(int mx, int my, int delta) {
        int bodyY = (int)Math.floor(my + drawnInner);
        if (my >= HEADER && page != null && detail != null && bodyY >= detail.y + detail.shown &&
                bodyY < detail.y + detail.shown + detail.below && page.wheel(mx, bodyY, delta)) return true;
        float previous = innerScroll;
        innerScroll = Math.max(0, Math.min(innerLimit, innerScroll + delta * 36));
        return previous != innerScroll;
    }
}
