package cn.hanabi.ui;

import cn.hanabi.module.*;
import cn.hanabi.platform.Keyboard;
import cn.hanabi.platform.Mouse;
import java.awt.Color;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * The liquid glass ClickGUI. One frosted column per category: clicking a module's name toggles it,
 * and the arrow at the end of its row (or a right click) opens its settings in a panel right beside
 * that row, so the pointer never has to cross the screen. The button next to the search box opens
 * the interface's own settings, including HUD layout editing. All sizes are design units (see Glass).
 */
public final class GlassClickGui extends GuiScreen {
    private static final float COLW = 190, GAP = 12, INSW = 292, BODY = INSW - 46, TOP = 92, ROW = 35, STEP = 37;
    /**
     * Per window material: column tint cover, frost radius, settings panel cover (darker, so it reads on top of a column).
     * Liquid is the reference's dark card as it is everywhere else: 62% tint over a 3 unit frost, so the world
     * stays recognisable through it and the rim's bend shows. Frosted is the heavily blurred one.
     */
    private static final float[][] MATERIAL = {{.62f, 3, .86f}, {.6f, 20, .76f}, {.97f, 0, .97f}};
    private static final int[] ICON = {Glass.SWORDS, Glass.BOLT, Glass.PERSON, Glass.EYE, Glass.GLOBE, Glass.GHOST};
    private static final int[] SWATCH = {0xffffffff, 0xff74dcff, 0xff9ac9ef, 0xffb79cff, 0xffff8fb1, 0xffffb86b, 0xff7fd6a0, 0xff000000};

    private static final class Column {
        final ClientModule.Category category;
        final List<ClientModule> modules;
        final List<ClientModule> shown = new ArrayList<>();
        final ScrollMotion scroll = new ScrollMotion();
        final Animation opacity = new Animation(1);
        float x, y, w, h, bodyY, bodyH;
        Column(ClientModule.Category category, List<ClientModule> modules) { this.category = category; this.modules = modules; }
    }

    private interface Painter { void draw(float x, float y, float w); }
    private static final class Entry {
        final float height; final Painter painter;
        Entry(float height, Painter painter) { this.height = height; this.painter = painter; }
    }

    private final GuiScreen parent;
    private final List<Column> columns = new ArrayList<>();
    private final GlassField search = new GlassField(40);
    private final Map<Object, Animation> motion = new HashMap<>();
    private final List<float[]> zones = new ArrayList<>(), contextZones = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>(), contextActions = new ArrayList<>();
    private final Animation fade = new Animation(0), panelFade = new Animation(0);
    private final ScrollMotion panelScroll = new ScrollMotion();
    private final KeybindControl pickerKeys = new KeybindControl();

    private ClientModule picked;
    private boolean home, arranging, closing;
    private KeybindSetting capture;
    private Setting.Mode openMode;
    private Setting.Text textSetting;
    private GlassField textInput;
    private Setting<?> dragging;
    private float dragX, dragW;
    private float[] clip;
    private float panelX, panelY, panelW, panelH;
    private Object arrangeWidget;
    private float arrangeDX, arrangeDY;
    private SettingsEditor picker;
    private GuiSpace pickerSpace;

    public GlassClickGui(Minecraft client, GuiScreen parent) {
        this.mc = client;
        this.parent = parent;
        ModuleManager modules = client.getHanabi().modules();
        for (ClientModule.Category category : ClientModule.Category.values()) {
            List<ClientModule> members = ModuleFamilies.category(modules, category, null);
            if (!members.isEmpty()) columns.add(new Column(category, members));
        }
        filter();
    }

    /** Opens straight into HUD layout editing. */
    public GlassClickGui arrange() {
        arranging = true;
        return this;
    }

    public boolean arrangingHud() { return arranging; }

    private ClickGuiModule module() { return mc.getHanabi().clickGui(); }
    private void save() { mc.getHanabi().config().save(); }
    private float[] material() { return MATERIAL[Math.max(0, module().material.choices.indexOf(module().material.get()))]; }

    private void filter() {
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        for (Column column : columns) {
            column.shown.clear();
            for (ClientModule entry : column.modules)
                if (query.isEmpty() || (Glass.moduleName(entry) + " " + entry.id).toLowerCase(Locale.ROOT).contains(query)) column.shown.add(entry);
            column.scroll.reset();
        }
    }

    private float ease(Object key, float target, float halfLife) {
        return motion.computeIfAbsent(key, k -> new Animation(target)).toward(mc, target, halfLife);
    }

    private final Map<Object, GlassTouch> touches = new HashMap<>();
    private final Map<Object, GlassKnob> knobs = new HashMap<>();
    private final Map<Object, GlassTouch.Glide> glides = new HashMap<>();

    /** The motion of a glass button that rests at x, y, w, h. */
    private GlassTouch touch(Object key, float x, float y, float w, float h) {
        return touches.computeIfAbsent(key, k -> new GlassTouch()).at(x, y, w, h, hot(x, y, w, h), true);
    }

    /** A marker sliding to the chosen cell: it arrives with one small overshoot (reference: omega 14, zeta 0.75). */
    private float slide(Object key, float target) {
        return glides.computeIfAbsent(key, k -> new GlassTouch.Glide(target)).to(mc, target, 14, .75f);
    }

    // ---------- hit areas ----------

    private void hit(float x, float y, float w, float h, Runnable action) { add(zones, actions, x, y, w, h, action); }
    private void context(float x, float y, float w, float h, Runnable action) { add(contextZones, contextActions, x, y, w, h, action); }

    private void add(List<float[]> areas, List<Runnable> runs, float x, float y, float w, float h, Runnable action) {
        float l = x, t = y, r = x + w, b = y + h;
        if (clip != null) { l = Math.max(l, clip[0]); t = Math.max(t, clip[1]); r = Math.min(r, clip[0] + clip[2]); b = Math.min(b, clip[1] + clip[3]); }
        if (r <= l || b <= t) return;
        areas.add(new float[]{l, t, r, b});
        runs.add(action);
    }

    private boolean hot(float x, float y, float w, float h) {
        if (dragging != null || picker != null) return false;
        if (clip != null && !Glass.over(clip[0], clip[1], clip[2], clip[3])) return false;
        return Glass.over(x, y, w, h);
    }

    /** Hover for things under the settings panel: the panel covers them. */
    private boolean hotBelow(float x, float y, float w, float h) {
        return hot(x, y, w, h) && !((picked != null || home) && Glass.over(panelX, panelY, panelW, panelH));
    }

    private void beginClip(float x, float y, float w, float h) {
        clip = new float[]{x, y, w, h};
        Glass.clip(x, y, w, h);
    }

    private void endClip() {
        Glass.unclip();
        clip = null;
    }

    // ---------- drawing ----------

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (!module().glass() && !arranging) { mc.displayGuiScreen(parent); module().open(mc, parent); return; }
        if (mc.theWorld == null) GlassBackground.draw(mc, width, height);
        zones.clear(); actions.clear(); contextZones.clear(); contextActions.clear();
        LiquidGlass.capture();
        Glass.begin(mc);
        try {
            if (arranging) {
                drawArrange();
                return;
            }
            float a = fade.toward(mc, closing ? 0 : 1, 34);
            if (closing && a < .02f) { mc.displayGuiScreen(parent); return; }
            if (dragging != null && Mouse.isButtonDown(0)) drag();
            float left = (Glass.W - columns.size() * COLW - (columns.size() - 1) * GAP) * .5f;
            drawBar(left, a);
            boolean panel = picked != null || home;
            Column owner = null;
            float anchor = TOP;
            for (int i = 0; i < columns.size(); i++) {
                Column column = columns.get(i);
                column.x = left + i * (COLW + GAP);
                boolean own = picked != null && column.modules.contains(picked);
                float dim = column.opacity.toward(mc, (column.shown.isEmpty() ? .4f : 1) * (panel && !own ? .72f : 1), 30);
                float row = drawColumn(column, a * dim);
                if (own) { owner = column; anchor = row; }
            }
            if (panel) drawPanel(owner, anchor, left, a);
            else panelFade.update(0, 0, false);
            GlassHud.toasts(mc);
        } finally {
            Glass.end();
        }
        if (picker != null) {
            pickerSpace.begin();
            try { picker.draw(pickerSpace, pixel(mouseX), pixel(mouseY)); } finally { pickerSpace.end(); }
        }
    }

    private int pixel(int value) { return (int) Math.floor(value / pickerSpace.scale); }

    private void drawBar(float left, float a) {
        boolean focus = search.focused();
        LiquidGlass.lens(left, 28, 300, 46, 23, a, ease("search", focus ? .7f : 0, 26), .5f);
        Glass.icon(mc, Glass.SEARCH, left + 19, 41, 20, Glass.alpha(Glass.MUTED, a));
        search.draw(mc, left + 50, 51, 230, 15, "Search modules", Glass.alpha(Glass.INK, a), Glass.alpha(Glass.MUTED, a));
        hit(left, 28, 300, 46, () -> { commitText(); search.focus(true, false); });
        float gx = left + 312;
        GlassTouch gear = touch("gear", gx, 28, 46, 46);
        gear.lens(23, a, ease("gear", home ? 1 : 0, 26), .5f);
        gear.push();
        Glass.icon(mc, Glass.SLIDERS, gx + 13, 41, 20, Glass.alpha(Glass.INK, a));
        gear.pop();
        hit(gx, 28, 46, 46, () -> { boolean next = !home; pick(null); home = next; });
    }

    /** Returns the top of the picked module's row, clamped to the visible part of the column. */
    private float drawColumn(Column column, float a) {
        float[] look = material();
        float content = column.shown.size() * STEP - (column.shown.isEmpty() ? 0 : STEP - ROW);
        float maxBody = Math.min(620, Glass.H - TOP - 20) - 14 - 44;
        column.w = COLW;
        column.y = TOP;
        column.bodyY = TOP + 7 + 44;
        column.bodyH = Math.max(0, Math.min(content, maxBody));
        column.h = 14 + 44 + column.bodyH;
        LiquidGlass.card(column.x, column.y, column.w, column.h, 22, a, look[0], look[1], .08f);
        float x = column.x + 7, w = COLW - 14;
        Glass.icon(mc, ICON[column.category.ordinal()], x + 11, TOP + 7 + 13, 18, Glass.alpha(Glass.MUTED, a));
        Glass.text(mc, Glass.en(column.category.translationKey), x + 38, TOP + 7 + 22, 15, Glass.alpha(Glass.INK, a), Glass.BOLD);
        int enabled = 0;
        for (ClientModule entry : column.modules) if (entry.isEnabled() && !(entry instanceof ClickGuiModule)) enabled++;
        String count = Integer.toString(enabled);
        float cw = Math.max(26, Glass.width(mc, count, 12, Glass.MEDIUM) + 14);
        Glass.fill(x + w - 9 - cw, TOP + 7 + 11, cw, 22, 11, Glass.white(.09f * a));
        Glass.centered(mc, count, x + w - 9 - cw * .5f, TOP + 7 + 22, 12, Glass.alpha(Glass.MUTED, a), Glass.MEDIUM);
        hit(column.x, column.y, column.w, column.h, () -> { if (picked != null || home) pick(null); else commitText(); });

        float scroll = column.scroll.offset(Math.round(content), Math.round(column.bodyH));
        boolean more = content - scroll - column.bodyH > 2;
        float anchor = column.bodyY;
        beginClip(x, column.bodyY, w, column.bodyH);
        try {
            for (int i = 0; i < column.shown.size(); i++) {
                ClientModule entry = column.shown.get(i);
                float y = column.bodyY + i * STEP - scroll;
                if (entry == picked) anchor = Math.max(column.bodyY, Math.min(column.bodyY + column.bodyH - ROW, y));
                if (y + ROW <= column.bodyY || y >= column.bodyY + column.bodyH) continue;
                // rows fade out toward the bottom edge while more of the list is below
                float ra = a * (more ? Math.max(0, Math.min(1, (column.bodyY + column.bodyH - y - ROW * .35f) / 40)) : 1);
                drawRow(entry, x, y, w, ra);
            }
        } finally {
            endClip();
        }
        return anchor;
    }

    private void drawRow(ClientModule entry, float x, float y, float w, float a) {
        boolean launcher = entry instanceof ClickGuiModule;
        boolean on = entry.isEnabled() && !launcher, selected = entry == picked;
        boolean over = hotBelow(x, y, w, ROW), overGo = hotBelow(x + w - 28, y, 28, ROW);
        float lit = ease(entry, on ? 1 : 0, 24), hover = ease("h" + entry.id, over ? 1 : 0, 20);
        Glass.fill(x, y, w, ROW, 12, Glass.alpha(0xff9ac9ef, (.24f + .07f * hover) * lit * a));
        Glass.fill(x, y, w, ROW, 12, Glass.white(.08f * hover * (1 - lit) * a));
        if (selected) Glass.ring(x, y, w, ROW, 12, Glass.white(.55f * a), 1.5f);
        int ink = Glass.alpha(ControlStyle.mix(Glass.MUTED, Glass.INK, Math.max(lit, selected ? 1 : 0)), a);
        float right = x + w - 28;
        if (entry.keybind.get() != Keyboard.KEY_NONE) {
            String key = entry.keybind.keyName();
            float kw = Math.max(20, Glass.width(mc, key, 11, Glass.MEDIUM) + 10);
            right -= kw + 3;
            Glass.fill(right, y + 7.5f, kw, 20, 5.5f, Glass.white(.13f * a));
            Glass.centered(mc, key, right + kw * .5f, y + ROW * .5f, 11, Glass.alpha(Glass.INK, a), Glass.MEDIUM);
        }
        Glass.text(mc, Glass.fit(mc, Glass.moduleName(entry), 13.5f, Glass.REGULAR, right - x - 15), x + 12, y + ROW * .5f, 13.5f, ink, Glass.REGULAR);
        float go = ease("g" + entry.id, overGo ? 1 : 0, 20);
        Glass.fill(x + w - 28, y, 28, ROW, 10, Glass.white(.14f * go * a));
        Glass.icon(mc, Glass.CHEVRON, x + w - 21.5f, y + 10, 15, Glass.alpha(ink | 0xff000000, (selected ? 1 : .5f + .5f * go) * a), -90);
        if (launcher) hit(x, y, w, ROW, () -> pick(picked == entry ? null : entry));
        else {
            hit(x, y, w - 28, ROW, () -> { commitText(); mc.getHanabi().modules().setEnabled(entry.id, !entry.isEnabled()); });
            hit(x + w - 28, y, 28, ROW, () -> pick(picked == entry ? null : entry));
        }
        context(x, y, w, ROW, () -> pick(entry));
    }

    // ---------- settings panel ----------

    private void drawPanel(Column owner, float rowTop, float left, float a) {
        List<Entry> entries = new ArrayList<>();
        if (picked != null) moduleEntries(picked, entries); else interfaceEntries(entries);
        float body = entries.isEmpty() ? 0 : -5;
        for (Entry entry : entries) body += entry.height + 5;
        float maxHeight = Glass.H - TOP - 20;
        float chrome = 9 + 58 + 13 + 9;
        float viewport = Math.max(0, Math.min(body, maxHeight - chrome));
        float w = INSW, h = chrome + viewport, x, y = TOP;
        if (owner != null) {
            // beside the column the module is in: to its right, or to its left when there is no room
            x = owner.x + owner.w + 8;
            if (x + w > Glass.W - 15) x = owner.x - 8 - w;
            y = rowTop - 20.5f;   // lines the panel's title up with the row
        } else x = left + 312;
        y = Math.max(TOP, Math.min(y, Math.max(TOP, Glass.H - 20 - h)));
        panelX = x; panelY = y; panelW = w; panelH = h;
        float pa = a * panelFade.toward(mc, 1, 28);
        float[] look = material();
        LiquidGlass.card(x, y, w, h, 24, pa, look[2], look[1], .2f);
        hit(x, y, w, h, this::commitText);

        float hx = x + 9, hy = y + 9, hw = w - 18;
        if (picked != null) {
            boolean launcher = picked instanceof ClickGuiModule;
            float room = hw - 14 - (launcher ? 11 : 86);
            Glass.text(mc, Glass.fit(mc, Glass.moduleName(picked), 18, Glass.BOLD, room), hx + 14, hy + 20, 18, Glass.alpha(Glass.INK, pa), Glass.BOLD);
            Glass.text(mc, Glass.en(picked.category.translationKey), hx + 14, hy + 41, 12, Glass.alpha(Glass.MUTED, pa), Glass.REGULAR);
            if (!launcher) {
                ClientModule target = picked;
                toggle("big" + target.id, hx + hw - 11 - GlassKnob.switchWidth(28), hy + 15, target.isEnabled(), true, pa);
                hit(hx + hw - 11 - 68, hy + 9, 72, 40, () -> mc.getHanabi().modules().setEnabled(target.id, !target.isEnabled()));
            }
        } else Glass.text(mc, "Interface", hx + 14, hy + 29, 18, Glass.alpha(Glass.INK, pa), Glass.BOLD);

        float bx = hx + 14, bw = hw - 28, by = hy + 58;
        float scroll = panelScroll.offset(Math.round(body), Math.round(viewport));
        beginClip(hx, by, hw, viewport);
        try {
            float cy = by - scroll;
            panelAlpha = pa;
            for (Entry entry : entries) {
                if (cy + entry.height > by && cy < by + viewport) entry.painter.draw(bx, cy, bw);
                cy += entry.height + 5;
            }
        } finally {
            endClip();
        }
        if (body > viewport + 1) {
            float thumb = Math.max(28, viewport * viewport / body), travel = viewport - thumb;
            Glass.fill(x + w - 7, by + travel * scroll / (body - viewport), 3, thumb, 1.5f, Glass.white(.22f * pa));
        }
    }

    private float panelAlpha = 1;
    private int ink(float opacity) { return Glass.alpha(Glass.INK, opacity * panelAlpha); }
    private int muted() { return Glass.alpha(Glass.MUTED, panelAlpha); }
    private int white(float opacity) { return Glass.white(opacity * panelAlpha); }

    private void interfaceEntries(List<Entry> out) {
        ClickGuiModule gui = module();
        out.add(modeEntry(gui.material, "Window Material"));
        out.add(keyEntry("Open ClickGUI", gui.keybind));
        out.add(new Entry(32, (x, y, w) -> {
            Glass.text(mc, "HUD Layout", x, y + 16, 13.5f, muted(), Glass.REGULAR);
            button(x + w - 54, y + 1.5f, 54, "Edit", false, () -> { pick(null); arranging = true; });
        }));
    }

    private void moduleEntries(ClientModule target, List<Entry> out) {
        out.add(keyEntry("Keybind", target.keybind));
        Set<String> groups = new LinkedHashSet<>();
        for (Setting<?> s : target.settings()) if (s != target.keybind && s.visible()) groups.add(s.group());
        // A module registers its settings in any order; the panel shows each group once.
        for (String group : groups) {
            if (groups.size() > 1) {
                String title = Glass.en("hanabi.group." + group).toUpperCase(Locale.ROOT);
                boolean first = out.size() == 1;
                out.add(new Entry(first ? 24 : 29, (x, y, w) -> {
                    float cy = y + (first ? 13 : 18);
                    float end = spaced(title, x, cy, 11, muted());
                    Glass.fill(end + 8, cy - .5f, Math.max(0, x + w - end - 8), 1, 0, white(.12f));
                }));
            }
            for (Setting<?> s : target.settings())
                if (s != target.keybind && s.visible() && s.group().equals(group)) out.add(entry(target, s));
        }
    }

    /** Letter-spaced small caps for group titles. Returns the right edge. */
    private float spaced(String text, float x, float cy, float size, int color) {
        for (int i = 0; i < text.length(); i++)
            x = Glass.text(mc, text.substring(i, i + 1), x, cy, size, color, Glass.BOLD) + size * .07f;
        return x;
    }

    private Entry entry(ClientModule owner, Setting<?> s) {
        String label = Glass.en("hanabi.setting." + s.id);
        if (s instanceof Setting.Option) {
            Setting.Option option = (Setting.Option) s;
            String[] lines = Glass.wrap(mc, label, 13.5f, Glass.REGULAR, BODY - 50);
            float rowHeight = lines.length > 1 ? 46 : 32;
            return new Entry(rowHeight, (x, y, w) -> {
                float mid = y + rowHeight * .5f;
                if (lines.length > 1) {
                    Glass.text(mc, lines[0], x, mid - 8.5f, 13.5f, muted(), Glass.REGULAR);
                    Glass.text(mc, lines[1], x, mid + 8.5f, 13.5f, muted(), Glass.REGULAR);
                } else Glass.text(mc, lines[0], x, mid, 13.5f, muted(), Glass.REGULAR);
                toggle(owner.id + "." + s.id, x + w - GlassKnob.switchWidth(22), mid - 11, option.get(), false, panelAlpha);
                hit(x, y, w, rowHeight, () -> { option.set(!option.get()); save(); });
            });
        }
        if (s instanceof Setting.Slider) {
            Setting.Slider number = (Setting.Slider) s;
            return new Entry(54, (x, y, w) -> {
                String value = number.formatted();
                float vw = Glass.width(mc, value, 13.5f, Glass.MEDIUM);
                Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, w - vw - 10), x, y + 13, 13.5f, muted(), Glass.REGULAR);
                Glass.text(mc, value, x + w - vw, y + 13, 13.5f, ink(1), Glass.MEDIUM);
                track(number, x, y + 26, w, number.fraction(), false, dragging == number);
                hit(x - 7, y + 26, w + 14, 28, () -> { dragging = number; dragX = x; dragW = w; drag(); });
            });
        }
        if (s instanceof Setting.Mode) return modeEntry((Setting.Mode) s, label);
        if (s instanceof KeybindSetting) return keyEntry(label, (KeybindSetting) s);
        if (s instanceof ColorSetting) return colorEntry((ColorSetting) s, label);
        if (s instanceof Setting.Text) {
            Setting.Text value = (Setting.Text) s;
            return new Entry(32, (x, y, w) -> {
                float lw = Math.min(w * .45f, Glass.width(mc, label, 13.5f, Glass.REGULAR));
                Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, lw + 1), x, y + 16, 13.5f, muted(), Glass.REGULAR);
                float fx = x + lw + 12, fw = w - lw - 12;
                boolean active = textSetting == value;
                Glass.fill(fx, y + 1.5f, fw, 29, 9, active ? Glass.alpha(Glass.ACCENT, .26f * panelAlpha) : white(hot(fx, y + 1.5f, fw, 29) ? .17f : .1f));
                if (active) textInput.draw(mc, fx + 10, y + 16, fw - 20, 13.5f, null, ink(1), muted());
                else Glass.text(mc, Glass.fit(mc, value.get(), 13.5f, Glass.REGULAR, fw - 20), fx + 10, y + 16, 13.5f, ink(1), Glass.REGULAR);
                hit(fx, y + 1.5f, fw, 29, () -> {
                    commitText();
                    textSetting = value;
                    textInput = new GlassField(value.limit);
                    textInput.set(value.get());
                    textInput.focus(true, true);
                });
            });
        }
        // Item and module lists keep the existing picker.
        String count = "Choose (" + (s.get() instanceof Collection ? ((Collection<?>) s.get()).size() : 0) + ")";
        return new Entry(32, (x, y, w) -> {
            float bw = Glass.width(mc, count, 13.5f, Glass.REGULAR) + 22;
            Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, w - bw - 10), x, y + 16, 13.5f, muted(), Glass.REGULAR);
            button(x + w - bw, y + 1.5f, bw, count, false, () -> openPicker(owner, s));
        });
    }

    /** Opens the item or module chooser for a list setting. */
    void openPicker(ClientModule owner, Setting<?> s) {
        commitText();
        picker = new SettingsEditor(mc, owner, pickerKeys, new ModeCombo());
        picker.openPage(s);
        pickerSpace = new GuiSpace(mc, width, height, Math.min(1f, Math.min(width / (SettingsEditor.W + 4f), height / (SettingsEditor.H + 4f))));
    }

    private Entry keyEntry(String label, KeybindSetting key) {
        return new Entry(32, (x, y, w) -> {
            boolean waiting = capture == key;
            String value = waiting ? "Press a key" : Glass.keyName(key);
            float bw = Math.max(34, Glass.width(mc, value, 13.5f, Glass.MEDIUM) + 20);
            Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, w - bw - 10), x, y + 16, 13.5f, muted(), Glass.REGULAR);
            boolean over = hot(x + w - bw, y + 1.5f, bw, 29);
            Glass.fill(x + w - bw, y + 1.5f, bw, 29, 9, waiting ? Glass.alpha(Glass.ACCENT, .3f * panelAlpha) : white(over ? .17f : .1f));
            Glass.centered(mc, value, x + w - bw * .5f, y + 16, 13.5f, ink(1), Glass.MEDIUM);
            hit(x, y, w, 32, () -> { commitText(); capture = waiting ? null : key; });
        });
    }

    private Entry modeEntry(Setting.Mode mode, String label) {
        List<String> names = new ArrayList<>();
        int chars = 0;
        for (String id : mode.choices) { String name = Glass.choice(mode, id); names.add(name); chars += name.length(); }
        int count = names.size();
        if (count <= 3 && chars <= 24) {
            // few short choices sit side by side
            return new Entry(66, (x, y, w) -> {
                Glass.text(mc, label, x, y + 13, 13.5f, muted(), Glass.REGULAR);
                Glass.fill(x, y + 28, w, 35, 11, Glass.alpha(0xff000000, .26f * panelAlpha));
                float cell = (w - 6 - (count - 1) * 2) / count;
                // the marker slides to the chosen cell
                float marker = slide(java.util.Arrays.asList(mode, "marker"), Math.max(0, mode.choices.indexOf(mode.get())));
                Glass.fill(x + 3 + marker * (cell + 2), y + 31, cell, 29, 8, white(.17f));
                for (int i = 0; i < count; i++) {
                    String id = mode.choices.get(i);
                    float cx = x + 3 + i * (cell + 2);
                    boolean current = id.equals(mode.get());
                    Glass.centered(mc, Glass.fit(mc, names.get(i), 13.5f, Glass.REGULAR, cell - 6), cx + cell * .5f, y + 45.5f, 13.5f,
                            current || hot(cx, y + 31, cell, 29) ? ink(1) : muted(), Glass.REGULAR);
                    hit(cx, y + 31, cell, 29, () -> { commitText(); mode.set(id); save(); });
                }
            });
        }
        boolean open = openMode == mode;
        // the list unfolds and folds; while it moves the rows below move with it
        float unfolded = ease(java.util.Arrays.asList(mode, "list"), open ? 1 : 0, 24);
        float list = unfolded * (5 + 8 + count * 30 - 1);
        float widest = 0;
        for (String name : names) widest = Math.max(widest, Glass.width(mc, name, 13.5f, Glass.REGULAR));
        // sized for its longest choice so it does not jump; under the label when the two do not fit side by side
        boolean stacked = Glass.width(mc, label, 13.5f, Glass.REGULAR) + 12 + widest + 37 > BODY;
        float head = stacked ? 58 : 32;
        float buttonWidth = stacked ? BODY : widest + 37;
        return new Entry(head + list, (x, y, w) -> {
            String value = Glass.choice(mode, mode.get());
            float bw = Math.min(w, buttonWidth), top = y + head - 30.5f;
            Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, stacked ? w : w - bw - 10), x, stacked ? y + 13 : y + 16, 13.5f, muted(), Glass.REGULAR);
            Glass.fill(x + w - bw, top, bw, 29, 9, white(.1f + .07f * ease(java.util.Arrays.asList(mode, "head"), hot(x, y, w, head) ? 1 : 0, 24)));
            Glass.text(mc, Glass.fit(mc, value, 13.5f, Glass.REGULAR, bw - 35), x + w - bw + 11, top + 14.5f, 13.5f, ink(1), Glass.REGULAR);
            Glass.icon(mc, Glass.CHEVRON, x + w - 20, top + 7, 15, ink(.7f), 180 * ease(mode, open ? 1 : 0, 24));
            hit(x, y, w, head, () -> { commitText(); openMode = open ? null : mode; });
            if (unfolded < .02f) return;
            float ly = y + head + 5, shown = Math.max(0, list - 5);
            Glass.clip(x, ly, w, shown);
            try {
                Glass.fill(x, ly, w, shown, 11, Glass.alpha(0xff000000, .26f * panelAlpha));
                for (int i = 0; i < count; i++) {
                    String id = mode.choices.get(i);
                    float oy = ly + 4 + i * 30;
                    boolean current = id.equals(mode.get()), over = open && hot(x + 4, oy, w - 8, 29);
                    if (current) Glass.fill(x + 4, oy, w - 8, 29, 8, Glass.alpha(Glass.ACCENT, .22f * panelAlpha * unfolded));
                    else if (over) Glass.fill(x + 4, oy, w - 8, 29, 8, white(.1f));
                    Glass.text(mc, Glass.fit(mc, names.get(i), 13.5f, Glass.REGULAR, w - 26), x + 13, oy + 14.5f, 13.5f,
                            Glass.alpha(current ? ink(1) : muted(), unfolded), Glass.REGULAR);
                    if (open) hit(x + 4, oy, w - 8, 29, () -> { mode.set(id); openMode = null; save(); });
                }
            } finally {
                Glass.unclip();
            }
        });
    }

    // ---------- colours ----------

    private static final int SV = 1, HUE = 2, ALPHA = 3, PERIOD = 4;
    private ColorSetting openColor, hsvOwner, hexColor;
    private GlassField hexInput;
    private boolean editSecond, hsvSecond;
    private int hsvRgb, dragPart;
    private float dragY, dragH;
    private final float[] hsv = new float[3];

    /** Whether the gradient's end colour is the one being edited. */
    private boolean second(ColorSetting.Paint p) { return editSecond && p.mode == ColorSetting.Mode.GRADIENT; }
    private int active(ColorSetting.Paint p) { return second(p) ? p.second : p.first; }

    private void recolor(ColorSetting color, int argb) {
        ColorSetting.Paint p = color.get();
        if (second(p)) color.set(p.mode, p.first, argb, p.glow, p.periodMs);
        else color.set(p.mode, argb, p.second, p.glow, p.periodMs);
    }

    /**
     * Hue, saturation and brightness of the colour being edited. A grey has no hue and black has
     * neither hue nor saturation, so those are kept from before instead of snapping back to red.
     */
    private float[] hsv(ColorSetting color) {
        ColorSetting.Paint p = color.get();
        int rgb = active(p) & 0xffffff;
        boolean same = hsvOwner == color && hsvSecond == second(p);
        if (!same || rgb != hsvRgb) {
            float[] next = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
            if (same && (next[1] == 0 || next[2] == 0)) next[0] = hsv[0];
            if (same && next[2] == 0) next[1] = hsv[1];
            System.arraycopy(next, 0, hsv, 0, 3);
            hsvOwner = color;
            hsvSecond = second(p);
            hsvRgb = rgb;
        }
        return hsv;
    }

    private void applyHsv(ColorSetting color) {
        hsvRgb = Color.HSBtoRGB(hsv[0], hsv[1], hsv[2]) & 0xffffff;
        recolor(color, active(color.get()) & 0xff000000 | hsvRgb);
    }

    private static String hex(int argb) {
        return (argb >>> 24 == 255 ? String.format(Locale.ROOT, "%06X", argb & 0xffffff) : String.format(Locale.ROOT, "%08X", argb));
    }

    private void closeHex() {
        hexColor = null;
        hexInput = null;
    }

    /**
     * A colour: one row with its preview, which unfolds into the editor under it. The editor has the
     * paint mode, a saturation and brightness field, hue, opacity, the value as hex, a few ready
     * colours, and glow; a gradient edits its two ends in turn and a rainbow has its cycle time.
     */
    private Entry colorEntry(ColorSetting color, String label) {
        ColorSetting.Paint paint = color.get();
        boolean gradient = paint.mode == ColorSetting.Mode.GRADIENT, rainbow = paint.mode == ColorSetting.Mode.RAINBOW;
        boolean open = openColor == color;
        float unfolded = ease(java.util.Arrays.asList(color, "editor"), open ? 1 : 0, 24);
        float full = 6 + 41 + (gradient ? 41 : 0) + (rainbow ? 0 : 128 + 30) + 54 + (rainbow ? 54 : 37 + 32) + 32;
        return new Entry(32 + unfolded * full, (x, y, w) -> {
            long now = System.currentTimeMillis();
            Glass.text(mc, Glass.fit(mc, label, 13.5f, Glass.REGULAR, w - 84), x, y + 16, 13.5f, muted(), Glass.REGULAR);
            if (paint.mode == ColorSetting.Mode.SOLID) dot(x + w - 46, y + 6, paint.first);
            else UiShape.draw(x + w - 70, y + 6, 44, 20, 10, Glass.alpha(paint.sample(0, now) | 0xff000000, panelAlpha),
                    Glass.alpha(paint.sample(1, now) | 0xff000000, panelAlpha), white(.3f), 1, UiShape.GRADIENT);
            Glass.icon(mc, Glass.CHEVRON, x + w - 20, y + 8.5f, 15, ink(.7f), 180 * unfolded);
            hit(x, y, w, 32, () -> { commitText(); openColor = open ? null : color; editSecond = false; });
            if (unfolded < .02f) return;
            Glass.clip(x - 9, y + 32, w + 18, unfolded * full);
            try {
                float cy = y + 38;
                // paint mode
                String[] names = {Glass.en("hanabi.color.solid"), Glass.en("hanabi.color.gradient"), Glass.en("hanabi.color.rainbow")};
                Glass.fill(x, cy, w, 35, 11, Glass.alpha(0xff000000, .26f * panelAlpha));
                float cell = (w - 6 - 4) / 3;
                float marker = slide(java.util.Arrays.asList(color, "mode"), paint.mode.ordinal());
                Glass.fill(x + 3 + marker * (cell + 2), cy + 3, cell, 29, 8, white(.17f));
                for (int i = 0; i < 3; i++) {
                    ColorSetting.Mode value = ColorSetting.Mode.values()[i];
                    float cx = x + 3 + i * (cell + 2);
                    Glass.centered(mc, names[i], cx + cell * .5f, cy + 17.5f, 13.5f, paint.mode == value || hot(cx, cy + 3, cell, 29) ? ink(1) : muted(), Glass.REGULAR);
                    if (open) hit(cx, cy + 3, cell, 29, () -> { commitText(); color.set(value, paint.first, paint.second, paint.glow, paint.periodMs); save(); });
                }
                cy += 41;
                if (gradient) {
                    // which end of the gradient the controls below edit
                    Glass.fill(x, cy, w, 35, 11, Glass.alpha(0xff000000, .26f * panelAlpha));
                    float half = (w - 6 - 2) / 2;
                    Glass.fill(x + 3 + ease(java.util.Arrays.asList(color, "end"), editSecond ? 1 : 0, 26) * (half + 2), cy + 3, half, 29, 8, white(.17f));
                    for (int i = 0; i < 2; i++) {
                        boolean end = i == 1;
                        float cx = x + 3 + i * (half + 2);
                        String name = end ? "End" : "Start";
                        float nw = Glass.width(mc, name, 13.5f, Glass.REGULAR), left = cx + (half - nw - 20) * .5f;
                        UiShape.box(left, cy + 10.5f, 14, 14, 7, Glass.alpha((end ? paint.second : paint.first) | 0xff000000, panelAlpha), white(.3f), 1);
                        Glass.text(mc, name, left + 20, cy + 17.5f, 13.5f, editSecond == end || hot(cx, cy + 3, half, 29) ? ink(1) : muted(), Glass.REGULAR);
                        if (open) hit(cx, cy + 3, half, 29, () -> { commitText(); editSecond = end; });
                    }
                    cy += 41;
                }
                int value = active(paint);
                if (!rainbow) {
                    float[] at = hsv(color);
                    // saturation across, brightness down
                    float fy = cy, fh = 120;
                    UiShape.draw(x, fy, w, fh, 10, Glass.alpha(Color.HSBtoRGB(at[0], 1, 1) | 0xff000000, panelAlpha), 0, white(.14f), 1, UiShape.SATURATION);
                    float kx = x + Math.max(7, Math.min(w - 7, w * at[1])), ky = fy + Math.max(7, Math.min(fh - 7, fh * (1 - at[2])));
                    float grip = 7 + 1.5f * ease(java.util.Arrays.asList(color, "grip"), dragging == color && dragPart == SV ? 1 : 0, 30);
                    Glass.fill(kx - grip - 1, ky - grip - 1, 2 * grip + 2, 2 * grip + 2, grip + 1, Glass.alpha(0xff000000, .3f * panelAlpha));
                    Glass.fill(kx - grip, ky - grip, 2 * grip, 2 * grip, grip, white(1));
                    Glass.fill(kx - grip + 2.5f, ky - grip + 2.5f, 2 * grip - 5, 2 * grip - 5, grip - 2.5f, Glass.alpha(value | 0xff000000, panelAlpha));
                    if (open) hit(x, fy, w, fh, () -> { commitText(); dragging = color; dragPart = SV; dragX = x; dragW = w; dragY = fy; dragH = fh; drag(); });
                    cy += 128;
                    float hy = cy;
                    track(java.util.Arrays.asList(color, "hue"), x, hy, w, at[0], true, dragging == color && dragPart == HUE);
                    if (open) hit(x - 7, hy, w + 14, 28, () -> { commitText(); dragging = color; dragPart = HUE; dragX = x; dragW = w; drag(); });
                    cy += 30;
                }
                // opacity
                String percent = Math.round((value >>> 24) / 2.55f) + "%";
                Glass.text(mc, Glass.en("hanabi.opacity"), x, cy + 13, 13.5f, muted(), Glass.REGULAR);
                Glass.right(mc, percent, x + w, cy + 13, 13.5f, ink(1), Glass.MEDIUM);
                float oy = cy + 26;
                track(java.util.Arrays.asList(color, "opacity"), x, oy, w, (value >>> 24) / 255f, false, dragging == color && dragPart == ALPHA);
                if (open) hit(x - 7, oy, w + 14, 28, () -> { commitText(); dragging = color; dragPart = ALPHA; dragX = x; dragW = w; drag(); });
                cy += 54;
                if (rainbow) {
                    Glass.text(mc, "Cycle", x, cy + 13, 13.5f, muted(), Glass.REGULAR);
                    Glass.right(mc, String.format(Locale.ROOT, "%.1f s", paint.periodMs / 1000f), x + w, cy + 13, 13.5f, ink(1), Glass.MEDIUM);
                    float py = cy + 26;
                    track(java.util.Arrays.asList(color, "cycle"), x, py, w, (paint.periodMs - 500) / 9500f, false, dragging == color && dragPart == PERIOD);
                    if (open) hit(x - 7, py, w + 14, 28, () -> { commitText(); dragging = color; dragPart = PERIOD; dragX = x; dragW = w; drag(); });
                    cy += 54;
                } else {
                    // the value as hex
                    float lw = Glass.width(mc, "Hex", 13.5f, Glass.REGULAR), fx = x + lw + 12, fw = w - lw - 12;
                    boolean typing = hexColor == color;
                    Glass.text(mc, "Hex", x, cy + 16, 13.5f, muted(), Glass.REGULAR);
                    Glass.fill(fx, cy + 1.5f, fw, 29, 9, typing ? Glass.alpha(Glass.ACCENT, .26f * panelAlpha) : white(hot(fx, cy + 1.5f, fw, 29) ? .17f : .1f));
                    Glass.text(mc, "#", fx + 10, cy + 16, 13.5f, muted(), Glass.REGULAR);
                    if (typing) hexInput.draw(mc, fx + 21, cy + 16, fw - 31, 13.5f, null, ink(1), muted());
                    else Glass.text(mc, hex(value), fx + 21, cy + 16, 13.5f, ink(1), Glass.REGULAR);
                    float fy = cy;
                    if (open) hit(fx, fy + 1.5f, fw, 29, () -> {
                        commitText();
                        hexColor = color;
                        hexInput = new GlassField(8);
                        hexInput.set(hex(active(color.get())));
                        hexInput.focus(true, true);
                    });
                    cy += 37;
                    // ready colours, black and white among them
                    float step = (w - 20) / (SWATCH.length - 1);
                    for (int i = 0; i < SWATCH.length; i++) {
                        int ready = SWATCH[i];
                        float sx = x + i * step, sy = cy;
                        if ((value & 0xffffff) == (ready & 0xffffff)) Glass.ring(sx - 3.5f, sy - .5f, 27, 27, 13.5f, white(1), 1.5f);
                        dot(sx, sy + 3, ready);
                        if (open) hit(sx - 3, sy, 26, 26, () -> { commitText(); recolor(color, active(color.get()) & 0xff000000 | ready & 0xffffff); save(); });
                    }
                    cy += 32;
                }
                // glow
                Glass.text(mc, Glass.en("hanabi.glow"), x, cy + 16, 13.5f, muted(), Glass.REGULAR);
                toggle(java.util.Arrays.asList(color, "glow"), x + w - GlassKnob.switchWidth(22), cy + 5, paint.glow, false, panelAlpha);
                float gy = cy;
                if (open) hit(x, gy, w, 32, () -> { commitText(); ColorSetting.Paint p = color.get(); color.set(p.mode, p.first, p.second, !p.glow, p.periodMs); save(); });
            } finally {
                Glass.unclip();
            }
        });
    }

    private void dot(float x, float y, int rgb) {
        UiShape.box(x, y, 20, 20, 10, Glass.alpha(rgb | 0xff000000, panelAlpha), white(.3f), 1);
    }

    private static float hue(int rgb) {
        return Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null)[0];
    }

    /** The pure colour of a hue, as the hue bar shows it. */
    private static int pure(float hue) {
        return Color.HSBtoRGB(hue, 1, 1) | 0xff000000;
    }

    /**
     * A slider. The thumb glides to a new value instead of jumping; held, it clears into a lens that bends
     * the track under it.
     */
    private void track(Object key, float x, float y, float w, float fraction, boolean hueBar, boolean held) {
        GlassKnob knob = knobs.computeIfAbsent(key, k -> new GlassKnob());
        fraction = knob.glide(mc, Math.max(0, Math.min(1, fraction)), w, 6, held);
        if (hueBar) {
            int end = Glass.alpha(pure(0), panelAlpha);
            Glass.fill(x, y + 10, 8, 8, 4, end);
            Glass.fill(x + w - 8, y + 10, 8, 8, 4, end);
            float seg = (w - 8) / 6;
            for (int i = 0; i < 6; i++)
                UiShape.draw(x + 4 + i * seg, y + 10, seg + .25f, 8, 0, Glass.alpha(pure(i / 6f), panelAlpha), Glass.alpha(pure((i + 1) / 6f), panelAlpha), 0, 0, UiShape.GRADIENT);
        } else {
            Glass.fill(x, y + 11, w, 6, 3, white(.18f));
            Glass.fill(x, y + 11, Math.max(6, w * fraction), 6, 3, Glass.alpha(Glass.ACCENT, panelAlpha));
        }
        knob.thumb(x, y + 14, w, 6, panelAlpha);
    }

    /** A switch: 28 tall when big, 22 otherwise, and GlassKnob.switchWidth of that wide. */
    private void toggle(Object key, float x, float y, boolean on, boolean big, float a) {
        knobs.computeIfAbsent(key, k -> new GlassKnob()).toggle(mc, x, y, big ? 28 : 22, on, Glass.white(.18f * a), Glass.alpha(Glass.ACCENT, a), a);
    }

    private void button(float x, float y, float w, String label, boolean accent, Runnable action) {
        float over = ease("button " + label, hot(x, y, w, 29) ? 1 : 0, 24);
        Glass.fill(x, y, w, 29, 9, accent ? Glass.alpha(Glass.ACCENT, (.3f + .08f * over) * panelAlpha) : white(.1f + .07f * over));
        Glass.centered(mc, label, x + w * .5f, y + 14.5f, 13.5f, ink(1), Glass.REGULAR);
        hit(x, y, w, 29, action);
    }

    private void drag() {
        float f = Math.max(0, Math.min(1, (Glass.mx - dragX) / dragW));
        if (dragging instanceof Setting.Slider) {
            Setting.Slider number = (Setting.Slider) dragging;
            number.set(number.min + (number.max - number.min) * f);
        } else if (dragging instanceof ColorSetting) {
            ColorSetting color = (ColorSetting) dragging;
            ColorSetting.Paint p = color.get();
            if (dragPart == SV) {
                hsv(color);
                hsv[1] = f;
                hsv[2] = 1 - Math.max(0, Math.min(1, (Glass.my - dragY) / dragH));
                applyHsv(color);
            } else if (dragPart == HUE) {
                hsv(color);
                hsv[0] = Math.min(f, .9999f);
                applyHsv(color);
            } else if (dragPart == ALPHA) {
                recolor(color, Math.round(f * 255) << 24 | active(p) & 0xffffff);
            } else if (dragPart == PERIOD) {
                color.set(p.mode, p.first, p.second, p.glow, 500 + Math.round(f * 95) * 100);
            }
        }
    }

    // ---------- HUD layout editing ----------

    private void drawArrange() {
        if (arrangeWidget != null && Mouse.isButtonDown(0)) GlassHud.move(mc, arrangeWidget, Glass.mx - arrangeDX, Glass.my - arrangeDY);
        GlassHud.draw(mc, true, 0);
        float x = Glass.W * .5f - 106;
        GlassTouch reset = touch("reset", x, 20, 96, 44);
        reset.lens(22, 1, 0, .5f);
        reset.push();
        Glass.centered(mc, "Reset", x + 48, 42, 14, Glass.INK, Glass.REGULAR);
        reset.pop();
        hit(x, 20, 96, 44, () -> GlassHud.reset(mc));
        GlassTouch done = touch("done", x + 106, 20, 106, 44);
        done.lightLens(22, 1);
        done.push();
        Glass.centered(mc, "Done", x + 159, 42, 14, Glass.DARK, Glass.MEDIUM);
        done.pop();
        hit(x + 106, 20, 106, 44, this::finishArrange);
    }

    private void finishArrange() {
        arranging = false;
        arrangeWidget = null;
        if (!module().glass()) { mc.displayGuiScreen(parent); return; }
        home = true;
        picked = null;
    }

    // ---------- input ----------

    private void pick(ClientModule next) {
        commitText();
        picked = next;
        home = false;
        capture = null;
        openMode = null;
        panelScroll.reset();
        panelFade.update(0, 0, false);
    }

    private void commitText() {
        search.focus(false, false);
        closeHex();
        if (textSetting == null) return;
        textSetting.set(textInput.text());
        textSetting = null;
        textInput = null;
        save();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        Glass.event(mc);
        if (picker != null) {
            int px = pixel(mouseX), py = pixel(mouseY);
            if (pickerKeys.listening()) pickerKeys.mouse(button, mc);
            else if (!picker.contains(px, py)) closePicker();
            else picker.click(px, py, button);
            return;
        }
        if (capture != null) {
            // middle and side buttons can be bound; the main buttons only leave capture
            if (button >= 2) { capture.set(button - 100); save(); }
            capture = null;
            return;
        }
        if (arranging) {
            if (button != 0) return;
            if (run(zones, actions)) return;
            arrangeWidget = GlassHud.pick(Glass.mx, Glass.my);
            if (arrangeWidget != null) {
                float[] at = GlassHud.bounds(arrangeWidget);
                arrangeDX = Glass.mx - at[0];
                arrangeDY = Glass.my - at[1];
            }
            return;
        }
        if (button == 1) {
            boolean panel = (picked != null || home) && Glass.over(panelX, panelY, panelW, panelH);
            if (!panel) run(contextZones, contextActions);
            return;
        }
        if (button != 0) return;
        if (run(zones, actions)) return;
        // empty space closes the settings panel
        if (picked != null || home) pick(null); else commitText();
    }

    private boolean run(List<float[]> areas, List<Runnable> runs) {
        for (int i = areas.size() - 1; i >= 0; i--) {
            float[] z = areas.get(i);
            if (Glass.mx >= z[0] && Glass.mx < z[2] && Glass.my >= z[1] && Glass.my < z[3]) {
                Runnable action = runs.get(i);
                // the action may rebuild the layout, so stale areas must not fire again this frame
                zones.clear(); actions.clear(); contextZones.clear(); contextActions.clear();
                action.run();
                return true;
            }
        }
        return false;
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long time) {
        if (picker != null && button == 0) picker.move(pixel(mouseX), pixel(mouseY));
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        if (button != 0) return;
        if (picker != null) picker.release();
        if (dragging != null) { dragging = null; save(); }
        if (arrangeWidget != null) { arrangeWidget = null; GlassHud.store(mc); }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        double wheel = -Mouse.getEventDWheel() / 120.0;
        if (wheel == 0 || arranging) return;
        if (picker != null) { picker.smoothScroll(wheel); return; }
        Glass.event(mc);
        if ((picked != null || home) && Glass.over(panelX, panelY, panelW, panelH)) { panelScroll.wheel(wheel, 44); return; }
        for (Column column : columns)
            if (Glass.over(column.x, column.y, column.w, column.h)) { column.scroll.wheel(wheel, 74); return; }
    }

    @Override
    protected void keyTyped(char ch, int key) {
        if (picker != null) {
            if (pickerKeys.listening()) pickerKeys.key(key, mc);
            else if (key == 1) closePicker();
            else picker.key(ch, key);
            return;
        }
        if (capture != null) {
            if (Keyboard.isRepeatEvent() || "NONE".equals(Keyboard.getKeyName(key))) return;
            if (key != 1) { capture.set(key == 14 || key == 211 ? Keyboard.KEY_NONE : key); save(); }
            capture = null;
            return;
        }
        if (arranging) {
            if (key == 1 || module().keybind.matches(key)) finishArrange();
            return;
        }
        if (hexColor != null) {
            if (key == 1 || key == 28 || key == 156) { closeHex(); save(); return; }
            // applied as soon as it reads as RRGGBB or AARRGGBB
            if (hexInput.key(ch, key)) {
                String text = hexInput.text();
                if (text.matches("[0-9a-fA-F]{6}")) recolor(hexColor, active(hexColor.get()) & 0xff000000 | Integer.parseInt(text, 16));
                else if (text.matches("[0-9a-fA-F]{8}")) recolor(hexColor, (int) Long.parseLong(text, 16));
            }
            return;
        }
        if (textSetting != null) {
            if (key == 1) { textSetting = null; textInput = null; }
            else if (key == 28 || key == 156) commitText();
            else textInput.key(ch, key);
            return;
        }
        if (search.focused()) {
            if (key == 1) {
                if (search.text().isEmpty()) search.focus(false, false);
                else { search.set(""); filter(); }
            } else if (key == 28 || key == 156) search.focus(false, false);
            else if (search.key(ch, key)) filter();
            return;
        }
        if (key == 33 && isCtrlKeyDown()) { pick(null); search.focus(true, true); return; }
        if (key == 1) {
            if (openMode != null) openMode = null;
            else if (picked != null || home) pick(null);
            else closing = true;
        } else if (module().keybind.matches(key)) closing = true;
    }

    private void closePicker() {
        picker.release();
        pickerKeys.cancel();
        picker = null;
        save();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        commitText();
        if (dragging != null) dragging = null;
        GlassHud.store(mc);
        save();
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
