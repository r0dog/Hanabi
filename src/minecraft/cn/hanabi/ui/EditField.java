package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import cn.hanabi.font.harfbuzz.HarfBuzzFontRenderer;
import net.minecraft.client.gui.GuiTextField;

/** Text measurement, selection, scrolling and hit testing use the active theme's font. */
final class EditField {
    private static final int PAD = 7;
    private final GuiTextField input;
    private final Minecraft mc;
    private final boolean search;
    private final Animation focus = new Animation(0), hover = new Animation(0);
    private float offset;
    private long lastInput;

    EditField(Minecraft mc, String initial, int limit) {
        this(mc, initial, limit, false);
    }
    EditField(Minecraft mc, String initial, int limit, boolean search) {
        this.mc = mc;
        this.search = search;
        input = new GuiTextField(0, mc.fontRendererObj, 0, 0, 100, 14);
        input.setMaxStringLength(limit);
        input.setText(initial);
        input.setEnableBackgroundDrawing(false);
    }
    EditField(Minecraft mc, GuiTextField input) {
        this.mc = mc;
        this.input = input;
        this.search = false;
    }
    String text() { return input.getText(); }
    boolean focused() { return input.isFocused(); }
    void focus(boolean on) {
        input.setFocused(on);
        lastInput = System.nanoTime();
    }
    void replace(String value) {
        if (!value.equals(text())) input.setText(value);
    }
    boolean key(char ch, int key) {
        if (!input.textboxKeyTyped(ch, key)) return false;
        lastInput = System.nanoTime();
        return true;
    }
    private int inset() { return search ? 22 : PAD; }
    void click(int mouseX, int left) {
        clickText(mouseX, left + inset());
    }
    void clickText(int mouseX, int textLeft) {
        focus(true);
        HarfBuzzFontRenderer font = ControlStyle.of(mc).font(mc);
        float local = mouseX - textLeft + offset;
        int index = font.isAvailable() ? font.getTextIndexAt(text(), local, 10, true)
                : mc.fontRendererObj.trimStringToWidth(text(), Math.max(0, (int) local)).length();
        input.setCursorPosition(Math.max(0, index));
    }

    void draw(GuiSpace space, int x, int y, int width, int height, String hint, int mx, int my) {
        ControlStyle style = ControlStyle.of(mc);
        float hot = hover.toward(mc, mx >= x && mx < x + width && my >= y && my < y + height ? 1 : 0, 34);
        float active = focus.toward(mc, focused() ? 1 : 0, 38);
        style.field(mc, x, y, width, height, hot, active);
        if (search) UiIcon.SEARCH.draw(mc, x + 6, y + (height - 11) / 2f, 11, 0xffb9c8d6);
        int left = x + inset(), room = width - inset() - PAD;
        drawText(space, left, y, room, height, hint, "", false);
    }

    void drawText(GuiSpace space, int left, int y, int room, int height, String hint, String suggestion, boolean shadow) {
        drawText(space, left, y, room, height, hint, suggestion, shadow, 0xfff4f4f6, 0xffaaaeb3);
    }

    void drawText(GuiSpace space, int left, int y, int room, int height, String hint, String suggestion,
                  boolean shadow, int foreground, int placeholder) {
        ControlStyle style = ControlStyle.of(mc);
        float center = y + height / 2f;
        float top = center - 5.5f;
        HarfBuzzFontRenderer font = style.font(mc);
        String value = text();
        float caret = font.isAvailable() ? font.getCaretX(value, input.getCursorPosition(), 10)
                : mc.fontRendererObj.getStringWidth(value.substring(0, input.getCursorPosition()));
        float full = font.isAvailable() ? font.getStringWidth(value, 10) : mc.fontRendererObj.getStringWidth(value);
        offset = Math.max(0, Math.min(offset, full - room + 2));
        if (focused()) offset = Math.max(0, Math.min(caret, Math.max(offset, caret - room + 2)));
        space.clip(left, y + 1, room, height - 2);
        try {
            int a = input.getCursorPosition(), b = input.getSelectionEnd();
            if (focused() && a != b) {
                float[] spans = font.isAvailable() ? font.getSelectionSpans(value, Math.min(a, b), Math.max(a, b), 10)
                        : new float[]{mc.fontRendererObj.getStringWidth(value.substring(0, Math.min(a,b))),
                                mc.fontRendererObj.getStringWidth(value.substring(0, Math.max(a,b)))};
                for (int i = 0; i + 1 < spans.length; i += 2)
                    HanabiUi.rounded(left - offset + spans[i], top - .5f, spans[i+1] - spans[i], 12, 1, 0x684c88b3);
            }
            String displayed = value.isEmpty() ? hint : value;
            int ink = value.isEmpty() ? placeholder : foreground;
            if (font.isAvailable()) {
                float textY = center - font.getInkCenter("Ag", 10);
                font.drawString(displayed, left - offset, textY, 10, ink, shadow);
                if (!suggestion.isEmpty())
                    font.drawString(suggestion, left - offset + caret + 1, textY, 10, 0xffb1c8c3, shadow);
            } else {
                style.label(mc, displayed, left - offset, center, 10, ink, false, shadow);
                if (!suggestion.isEmpty())
                    style.label(mc, suggestion, left - offset + caret + 1, center, 10, 0xffb1c8c3, false, shadow);
            }
            if (focused()) {
                double seconds = Math.max(0, (System.nanoTime() - lastInput) / 1e9 - .35);
                float pulse = (float)(.58 + .42 * Math.cos(seconds * Math.PI * 2));
                HanabiUi.rounded(left - offset + caret, top, 1, 11, .5f,
                        Math.round(255 * pulse) << 24 | (style.accent & 0xffffff));
            }
        } finally { space.unclip(); }
    }
}
