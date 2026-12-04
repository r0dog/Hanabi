package cn.hanabi.ui;

import cn.hanabi.module.Setting;
import net.minecraft.client.Minecraft;

/** One popup per screen, drawn after the clipped settings panels. */
final class ModeCombo {
    private static final int ROW = 20, PAD = 2, GAP = 2, MAX_ROWS = 7;
    private final Animation reveal = new Animation(0);
    private Setting.Mode mode;
    private boolean open, anchored;
    private float progress, left, top, visibleTop, visibleBottom;
    private int width, rows, first, cursor;
    private boolean keyboardCursor, revealSelection;

    void reset() {
        mode = null;
        open = false;
        anchored = false;
        progress = reveal.update(0, 0, false);
    }

    void open(Setting.Mode setting) {
        if (mode != setting) reset();
        // Start timing at the click even if the previous frame was long ago.
        reveal.update(progress, 0, false);
        mode = setting;
        open = true;
        cursor = setting.choices.indexOf(setting.get());
        first = Math.max(0, cursor - MAX_ROWS + 1);
        keyboardCursor = false;
        revealSelection = true;
    }

    boolean isOpen() { return open; }
    private void close() { open = false; }

    void beginFrame(Minecraft mc) {
        anchored = false;
        if (mode == null) return;
        progress = reveal.toward(mc, open ? 1 : 0, 26);
        if (!open && progress == 0) reset();
    }

    void field(Minecraft mc, GuiSpace space, ControlStyle style, Setting.Mode setting,
               int x, int y, int w, int h, float hover) {
        boolean active = setting == mode;
        float amount = active ? progress : 0;
        style.field(mc, x, y, w, h, hover, amount);
        style.fittedLabel(mc, SettingsEditor.choice(setting, setting.get()), x + 7, y + h * .5f, 10, w - 25, -1);
        style.chevron(x + w - 10, y + h * .5f, 90 - 180 * amount);
        if (!active) return;
        anchored = true;
        left = space.screenX(x);
        width = w;
        float bottom = space.screenY(y + h) + GAP;
        float upperEdge = space.screenY(y) - GAP;
        int wanted = Math.min(MAX_ROWS, mode.choices.size());
        int belowRows = (int)((space.h - GAP - bottom - 2 * PAD) / ROW);
        int aboveRows = (int)((upperEdge - GAP - 2 * PAD) / ROW);
        boolean above = belowRows < wanted && aboveRows > belowRows;
        rows = Math.max(1, Math.min(wanted, above ? aboveRows : belowRows));
        first = Math.min(first, mode.choices.size() - rows);
        if (revealSelection) {
            first = Math.max(first, cursor - rows + 1);
            revealSelection = false;
        }
        int height = rows * ROW + 2 * PAD;
        top = above ? upperEdge - height : bottom;
        visibleTop = above ? upperEdge - height * amount : top;
        visibleBottom = above ? upperEdge : top + height * amount;
    }

    void draw(Minecraft mc, GuiSpace space, int mx, int my) {
        if (mode == null) return;
        if (!anchored) { reset(); return; }
        if (visibleTop >= visibleBottom) return;
        ControlStyle style = ControlStyle.of(mc);
        space.clip(left, visibleTop, width, visibleBottom - visibleTop);
        try {
            UiShape.box(left, top, width, rows * ROW + 2 * PAD, style.radius, style.well | 0xff000000, style.outline, 1);
            int hovered = indexAt(mx, my);
            for (int i = first; i < first + rows; i++) {
                float y = top + PAD + (i - first) * ROW;
                String id = mode.choices.get(i);
                boolean selected = id.equals(mode.get());
                boolean hot = open && (keyboardCursor ? i == cursor : i == hovered);
                if (hot || selected)
                    HanabiUi.rounded(left + PAD, y, width - 2 * PAD, ROW, Math.min(3, style.radius),
                            (hot ? 0x39000000 : 0x20000000) | (style.accent & 0xffffff));
                style.fittedLabel(mc, SettingsEditor.choice(mode, id), left + 7, y + ROW * .5f, 10, width - 25, -1);
                if (selected) UiIcon.CHECK.draw(mc, left + width - 15, y + 5, 10, style.accent);
            }
            if (rows < mode.choices.size()) {
                float step = rows * ROW / (float)mode.choices.size();
                HanabiUi.rounded(left + width - 3, top + PAD + first * step, 1.5f, rows * step, .75f, style.outline);
            }
        } finally { space.unclip(); }
    }

    private int indexAt(int x, int y) {
        float offset = y - top - PAD;
        if (!anchored || x < left + PAD || x >= left + width - PAD || y < visibleTop || y >= visibleBottom
                || offset < 0 || offset >= rows * ROW) return -1;
        return first + (int)(offset / ROW);
    }

    boolean click(Minecraft mc, int x, int y, int button) {
        if (!open) return anchored && x >= left && x < left + width && y >= visibleTop && y < visibleBottom;
        int index = indexAt(x, y);
        if (index >= 0 && button == 0) select(mc, index);
        else close();
        return true;
    }

    void scroll(int delta) {
        if (!anchored) return;
        first = Math.max(0, Math.min(mode.choices.size() - rows, first + delta));
        keyboardCursor = false;
    }

    void key(Minecraft mc, int code) {
        if (code == 1) close();
        else if (code == 28 || code == 156) select(mc, cursor);
        else if (code == 200 || code == 208) {
            cursor = Math.max(0, Math.min(mode.choices.size() - 1, cursor + (code == 200 ? -1 : 1)));
            first = Math.max(cursor - Math.max(1, rows) + 1, Math.min(first, cursor));
            keyboardCursor = true;
        }
    }

    private void select(Minecraft mc, int index) {
        String next = mode.choices.get(index);
        if (!next.equals(mode.get())) {
            if (mode == mc.getHanabi().clickGui().mode) UiTransition.screen(mc);
            mode.set(next);
            mc.getHanabi().config().save();
        }
        close();
    }
}
