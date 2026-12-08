package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * The layout shared by the world and server lists: a back button and title, one frosted card of rows,
 * and a row of buttons under it. One row is selected; the selected row offers rename and delete, and
 * delete asks once in place before it happens.
 */
abstract class GlassListPage extends GlassPage {
    static final float X = 72, PAGE = 540, ROW = 62, STEP = 64, SIDE = 440;
    final GuiScreen parent;
    int selected, editing = -1, asking = -1;
    private final GlassField first = new GlassField(32), second = new GlassField(128);
    private final ScrollMotion scroll = new ScrollMotion();
    private final Runnable focusFirst = () -> focus(true), focusSecond = () -> focus(false);
    private float viewport;
    /** Where the page's heading starts, as last drawn. */
    float top;
    private long lastClick;
    private int lastRow = -1;
    private boolean reveal;

    GlassListPage(Minecraft mc, GuiScreen parent) {
        super(mc);
        this.parent = parent;
    }

    abstract String title();
    abstract String emptyText();
    abstract int count();
    abstract String name(int index);
    abstract String meta(int index);
    /** The second editable line of a row, or null when only the name can be changed. */
    String detail(int index) { return null; }
    boolean editable(int index) { return true; }
    /** Draws what stands before the text and returns the width it took, gap included. */
    float lead(int index, float x, float y) { return 0; }
    /** Draws what stands at the right end and returns the width it took. */
    float tail(int index, float right, float y) { return 0; }
    abstract void rename(int index, String name, String detail);
    abstract void remove(int index);
    abstract void enter(int index);
    /** Draws the buttons under the list. */
    abstract void bar(float x, float y, float w);
    /** Keys for the button row; true when used. */
    boolean barKey(char ch, int code) { return false; }
    /** Called before any click acts, with what is about to run. */
    void beforeClick(Runnable action) {}

    void back() { mc.displayGuiScreen(parent); }

    final void select(int index) {
        selected = Math.max(0, Math.min(count() - 1, index));
        asking = -1;
        reveal = true;
    }

    // ---------- painting ----------

    @Override
    void paint() {
        int n = count();
        selected = Math.max(0, Math.min(n - 1, selected));
        if (editing >= n) editing = -1;
        if (asking >= n) asking = -1;
        float content = n == 0 ? ROW : n * STEP - 2;
        float listH = Math.max(ROW + 18, Math.min(Math.min(392, Glass.H - 174), content + 18));
        // The list and the card beside it are centred as one block. The block is as tall as that card
        // can get, so the page does not move when another row is selected.
        float sideX = X + PAGE + 20, sideW = Math.min(SIDE, Glass.W - sideX - 48);
        boolean beside = n > 0 && sideW >= 320;
        top = Math.max(20, (Glass.H - Math.max(134 + listH, beside ? 66 + sideRoom(sideW) : 0)) * .5f);

        round("back", X, top, Glass.BACK, this::back);
        Glass.text(mc, title(), X + 62, top + 23, 26, Glass.INK, Glass.BOLD);

        float listY = top + 66;
        LiquidGlass.card(X, listY, PAGE, listH, 28, 1, .62f, 3, .08f);
        float vx = X + 9, vy = listY + 9, vw = PAGE - 18;
        viewport = listH - 18;
        if (reveal && n > 0) {
            // keep the selected row in view after keyboard moves
            float rowTop = selected * STEP, now = scroll.offset(Math.round(content), Math.round(viewport));
            if (rowTop < now) scroll.seek(Math.round(rowTop));
            else if (rowTop + ROW > now + viewport) scroll.seek(Math.round(rowTop + ROW - viewport));
        }
        reveal = false;
        float offset = scroll.offset(Math.round(content), Math.round(viewport));
        if (n == 0) Glass.centered(mc, emptyText(), X + PAGE * .5f, listY + listH * .5f, 14, Glass.MUTED, Glass.REGULAR);
        beginClip(vx, vy, vw, viewport);
        for (int i = 0; i < n; i++) {
            float y = vy + i * STEP - offset;
            if (y + ROW > vy && y < vy + viewport) row(i, vx, y, vw);
        }
        endClip();
        if (content > viewport + 1) {
            float thumb = Math.max(30, viewport * viewport / content);
            Glass.fill(X + PAGE - 6, vy + (viewport - thumb) * offset / (content - viewport), 3, thumb, 1.5f, Glass.white(.2f));
        }
        bar(X, listY + listH + 18, PAGE);
        if (beside) side(selected, sideX, listY, sideW);
    }

    // ---------- the card beside the list ----------

    /** Draws what is known about the selected row in a card of its own, with (x, y) its top left. */
    void side(int index, float x, float y, float w) {}

    /** The tallest that card gets at this width; 0 when the page has none. */
    float sideRoom(float w) { return 0; }

    /** A small label over its value. */
    final void fact(float x, float y, float w, String label, String value, int color) {
        Glass.text(mc, label, x, y + 7, 12, Glass.MUTED, Glass.REGULAR);
        Glass.text(mc, Glass.fit(mc, value, 14.5f, Glass.REGULAR, w), x, y + 27, 14.5f, color, Glass.REGULAR);
    }

    /** A flat button 32 high for the inside of a card: an icon and a word. Returns its width. */
    final float chip(Object key, float x, float y, int icon, String label, Runnable action) {
        float w = 13 + 15 + 8 + Glass.width(mc, label, 13, Glass.REGULAR) + 15;
        boolean over = hot(x, y, w, 32);
        float lit = ease(key, over ? 1 : 0, 24);
        Glass.fill(x, y, w, 32, 16, Glass.white(.085f + .07f * lit));
        Glass.icon(mc, icon, x + 13, y + 8.5f, 15, ControlStyle.mix(Glass.MUTED, Glass.INK, lit));
        Glass.text(mc, label, x + 36, y + 16, 13, Glass.INK, Glass.REGULAR);
        hit(x, y, w, 32, action);
        return w;
    }

    private void row(int i, float x, float y, float w) {
        boolean current = i == selected;
        // the highlight fades between rows instead of jumping
        float chosen = ease("chosen " + i, current ? 1 : 0, 22), pointed = ease("pointed " + i, !current && hot(x, y, w, ROW) ? 1 : 0, 22);
        Glass.fill(x, y, w, ROW, 19, Glass.white(.11f * chosen + .055f * pointed * (1 - chosen)));
        hit(x, y, w, ROW, () -> rowClicked(i));

        float left = x + 18, right = x + w - 10;
        left += lead(i, left, y);
        float used = tail(i, right, y);
        if (used > 0) right -= used + 14;

        if (current && editing != i) {
            if (asking == i) {
                float dw = Glass.width(mc, "Delete", 13.5f, Glass.REGULAR) + 28, cw = Glass.width(mc, "Cancel", 13.5f, Glass.REGULAR) + 28;
                word(right - dw, y + 13, dw, "Delete", 0xffff9a9a, () -> { asking = -1; remove(i); });
                word(right - dw - 2 - cw, y + 13, cw, "Cancel", Glass.INK, () -> asking = -1);
                right -= dw + cw + 16;
            } else if (editable(i)) {
                symbol(right - 38, y + 12, Glass.TRASH, () -> asking = i);
                symbol(right - 78, y + 12, Glass.PENCIL, () -> edit(i));
                right -= 92;
            }
        }
        float room = right - left;
        if (editing == i) {
            boolean two = detail(i) != null;
            float nameY = two ? y + 5 : y + 6, nameH = two ? 25 : 29;
            Glass.fill(left - 9, nameY, room + 9, nameH, 8, first.focused() ? 0x66000000 : 0x40000000);
            first.draw(mc, left, nameY + nameH * .5f, room - 9, 16, null, Glass.INK, Glass.FAINT);
            hit(left - 9, nameY, room + 9, nameH, focusFirst);
            if (two) {
                Glass.fill(left - 9, y + 33, room + 9, 24, 8, second.focused() ? 0x66000000 : 0x40000000);
                second.draw(mc, left, y + 45, room - 9, 12.5f, null, Glass.INK, Glass.FAINT);
                hit(left - 9, y + 33, room + 9, 24, focusSecond);
            } else Glass.text(mc, Glass.fit(mc, meta(i), 12.5f, Glass.REGULAR, room), left, y + 46, 12.5f, Glass.MUTED, Glass.REGULAR);
            return;
        }
        Glass.text(mc, Glass.fit(mc, name(i), 16, Glass.REGULAR, room), left, y + 20.5f, 16, Glass.INK, Glass.REGULAR);
        Glass.text(mc, Glass.fit(mc, meta(i), 12.5f, Glass.REGULAR, room), left, y + 43.5f, 12.5f, Glass.MUTED, Glass.REGULAR);
    }

    private void symbol(float x, float y, int icon, Runnable action) {
        boolean over = hot(x, y, 38, 38);
        if (over) Glass.fill(x, y, 38, 38, 12, Glass.white(.12f));
        Glass.icon(mc, icon, x + 10, y + 10, 18, over ? Glass.INK : Glass.MUTED);
        hit(x, y, 38, 38, action);
    }

    private void word(float x, float y, float w, String label, int color, Runnable action) {
        if (hot(x, y, w, 36)) Glass.fill(x, y, w, 36, 12, Glass.white(.12f));
        Glass.centered(mc, label, x + w * .5f, y + 18, 13.5f, color, Glass.REGULAR);
        hit(x, y, w, 36, action);
    }

    // ---------- input ----------

    private void rowClicked(int i) {
        long now = System.currentTimeMillis();
        boolean twice = i == selected && i == lastRow && now - lastClick < 350 && asking < 0;
        lastClick = now;
        lastRow = i;
        if (twice) enter(i);
        else if (i != selected || asking >= 0) { selected = i; asking = -1; }
    }

    private void edit(int i) {
        selected = i;
        asking = -1;
        editing = i;
        first.set(name(i));
        String other = detail(i);
        second.set(other == null ? "" : other);
        focus(true);
    }

    private void focus(boolean name) {
        first.focus(name, name && !second.focused() && !first.focused());
        second.focus(!name, false);
    }

    final void finishEdit(boolean keep) {
        if (editing < 0) return;
        int i = editing;
        editing = -1;
        first.focus(false, false);
        second.focus(false, false);
        String name = first.text().trim(), other = second.text().trim();
        if (!keep || name.isEmpty() || i >= count()) return;
        String before = detail(i);
        if (before != null && other.isEmpty()) other = before;
        if (!name.equals(name(i)) || (before != null && !other.equals(before))) rename(i, name, other);
    }

    @Override
    void pressed(Runnable action) {
        // clicking anywhere else finishes a rename, the way leaving a text box does
        if (editing >= 0 && action != focusFirst && action != focusSecond) finishEdit(true);
        beforeClick(action);
        super.pressed(action);
    }

    @Override
    void wheel(double steps) {
        scroll.wheel(steps, 74);
    }

    @Override
    boolean key(char ch, int code) {
        if (editing >= 0) {
            if (code == 28 || code == 156) finishEdit(true);
            else if (code == 1) finishEdit(false);
            else if (code == 15 && detail(editing) != null) focus(!first.focused());
            else if (first.focused()) first.key(ch, code);
            else second.key(ch, code);
            return true;
        }
        if (barKey(ch, code)) return true;
        if (code == 208) select(selected + 1);
        else if (code == 200) select(selected - 1);
        else if ((code == 28 || code == 156) && count() > 0) {
            if (asking >= 0) asking = -1; else enter(selected);
        } else if (code == 211 && count() > 0 && editable(selected)) asking = selected;
        else if (code == 1) {
            if (asking >= 0) asking = -1; else back();
        } else return false;
        return true;
    }

    @Override
    void closed() {
        finishEdit(false);
    }
}
