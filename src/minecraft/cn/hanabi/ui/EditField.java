package cn.hanabi.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.font.harfbuzz.HarfBuzzFontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;

/**
 * Vanilla keyboard editing and clipboard behavior, with the same vector metrics used for painting and hit testing.
 */
final class EditField {
    private final GuiTextField input;
    private final Minecraft mc;
    private float offset;

    EditField(Minecraft mc, String initial, int limit) {
        this.mc = mc;
        input = new GuiTextField(0, mc.fontRendererObj, 0, 0, 100, 14);
        input.setMaxStringLength(limit);
        input.setText(initial);
        input.setEnableBackgroundDrawing(false);
    }
    String text() {
        return input.getText();
    }
    boolean focused() {
        return input.isFocused();
    }
    void focus(boolean on) {
        input.setFocused(on);
    }
    boolean key(char ch, int key) {
        return input.textboxKeyTyped(ch, key);
    }
    void click(int mouseX, int left) {
        focus(true);
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        float local = mouseX - left + offset;
        int index = font.isAvailable()
                ? font.getTextIndexAt(text(), local, 10, true)
                : mc.fontRendererObj.trimStringToWidth(text(), Math.max(0, (int) local)).length();
        input.setCursorPosition(Math.max(0, index));
    }
    void draw(GuiSpace space, int x, int y, int width, String hint) {
        HarfBuzzFontRenderer font = mc.getHarfBuzzFontRenderer();
        String value = text();
        float caret = font.isAvailable()
                ? font.getCaretX(value, input.getCursorPosition(), 10)
                : mc.fontRendererObj.getStringWidth(value.substring(0, input.getCursorPosition()));
        offset = Math.max(0, Math.min(offset, Math.max(0, HanabiUi.width(mc, value, 10) - width + 2)));
        if (focused())
            offset = Math.max(0, Math.min(caret, Math.max(offset, caret - width + 2)));
        space.clip(x, y - 2, width, 17);
        try {
            int a = input.getCursorPosition(), b = input.getSelectionEnd();
            if (focused() && a != b && font.isAvailable()) {
                float[] spans = font.getSelectionSpans(value, Math.min(a, b), Math.max(a, b), 10);
                for (int i = 0; i + 1 < spans.length; i += 2)
                    Gui.drawRect(Math.round(x - offset + spans[i]), y, Math.round(x - offset + spans[i + 1]),
                            y + 12, 0xa44c7494);
            }
            if (value.isEmpty() && !focused())
                HanabiUi.text(mc, hint, x, y, 10, 0xffc4c4c4, false);
            else
                HanabiUi.text(mc, value, x - offset, y, 10, 0xffffffff, false);
            if (focused() && System.currentTimeMillis() % 1000 < 550) {
                int cx = Math.round(x - offset + caret);
                Gui.drawRect(cx, y, cx + 1, y + 11, 0xffeeeeee);
            }
        } finally {
            space.unclip();
        }
    }
}
