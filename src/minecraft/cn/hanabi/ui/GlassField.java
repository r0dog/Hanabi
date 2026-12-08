package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatAllowedCharacters;

/** A one-line text input for the liquid glass screens. The caret stays at the end of the text. */
final class GlassField {
    private final int limit;
    private String text = "";
    private boolean focused, fresh;
    private long blink;

    GlassField(int limit) { this.limit = limit; }

    String text() { return text; }
    boolean focused() { return focused; }

    void set(String value) {
        text = value.length() > limit ? value.substring(0, limit) : value;
    }

    /** selectAll makes the next typed character replace the current text. */
    void focus(boolean on, boolean selectAll) {
        focused = on;
        fresh = on && selectAll && !text.isEmpty();
        blink = System.currentTimeMillis();
    }

    /** Returns true when the text changed. Enter and Escape are left to the caller. */
    boolean key(char ch, int code) {
        if (!focused) return false;
        String before = text;
        blink = System.currentTimeMillis();
        if (GuiScreen.isKeyComboCtrlA(code)) { fresh = !text.isEmpty(); return false; }
        if (GuiScreen.isKeyComboCtrlV(code)) insert(GuiScreen.getClipboardString());
        else if (GuiScreen.isKeyComboCtrlC(code)) GuiScreen.setClipboardString(text);
        else if (code == 14 || code == 211) {
            if (fresh) text = "";
            else if (!text.isEmpty()) text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
            fresh = false;
        } else if (ChatAllowedCharacters.isAllowedCharacter(ch)) insert(String.valueOf(ch));
        else if (code == 203 || code == 205 || code == 199 || code == 207) fresh = false;
        return !before.equals(text);
    }

    private void insert(String value) {
        if (value == null) return;
        value = ChatAllowedCharacters.filterAllowedCharacters(value);
        if (fresh) text = "";
        fresh = false;
        int room = limit - text.length();
        if (room <= 0) return;
        text += value.length() > room ? value.substring(0, room) : value;
    }

    /** Draws the text left-aligned in the box, keeping the caret in view. */
    void draw(Minecraft mc, float x, float cy, float w, float size, String placeholder, int ink, int faint) {
        if (text.isEmpty()) {
            if (!focused || placeholder != null) Glass.text(mc, Glass.fit(mc, placeholder == null ? "" : placeholder, size, Glass.REGULAR, w), x, cy, size, faint, Glass.REGULAR);
            if (focused && caret()) Glass.fill(x - 1, cy - size * .62f, 1.2f, size * 1.24f, 0, ink);
            return;
        }
        float tw = Glass.width(mc, text, size, Glass.REGULAR);
        float shift = Math.max(0, tw + 3 - w);
        Glass.clip(x - 2, cy - size, w + 4, size * 2);
        try {
            if (fresh && focused) Glass.fill(x - 2 - shift, cy - size * .72f, tw + 4, size * 1.44f, 3, Glass.alpha(Glass.ACCENT, .38f));
            float end = Glass.text(mc, text, x - shift, cy, size, ink, Glass.REGULAR);
            if (focused && !fresh && caret()) Glass.fill(end + 1, cy - size * .62f, 1.2f, size * 1.24f, 0, ink);
        } finally {
            Glass.unclip();
        }
    }

    private boolean caret() { return (System.currentTimeMillis() - blink) % 1000 < 560; }
}
