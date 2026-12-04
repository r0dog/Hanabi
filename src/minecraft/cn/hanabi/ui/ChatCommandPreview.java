package cn.hanabi.ui;

import cn.hanabi.command.ClientCommands;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;

/** Plain chat input with local or server completions for the token under the caret. */
public final class ChatCommandPreview {
    private static final int LEFT = 6, TEXT = LEFT + 10, ROW = 12, INPUT = 16, MAX_ROWS = 4;
    private static final int INK = 0xfff0f5f4, MUTED = 0xffd1d9d7, MINT = 0xffabf4dd;
    private final ClientCommands commands;
    private final GuiTextField field;
    private final Minecraft mc;
    private final EditField edit;
    private GuiSpace space;
    private List<String> candidates = Collections.emptyList();
    private final Map<String, String> details = new HashMap<>();
    private String draft, context = "", hint = "";
    private int cursor, selection, start, end, selected, first, top, bottom, width;
    private boolean local, hidden, cycle;

    public ChatCommandPreview(ClientCommands commands, GuiTextField field, Minecraft mc) {
        this.commands = commands;
        this.field = field;
        this.mc = mc;
        this.edit = new EditField(mc, field);
    }

    private void refresh() {
        String text = field.getText();
        if (text.equals(draft) && cursor == field.getCursorPosition() && selection == field.getSelectionEnd()) return;
        draft = text;
        cursor = field.getCursorPosition();
        selection = field.getSelectionEnd();
        int leading = 0;
        while (leading < text.length() && text.charAt(leading) <= ' ') leading++;
        String command = text.substring(leading);
        local = commands.matches(command);
        candidates = Collections.emptyList();
        details.clear();
        hint = "";
        selected = first = 0;
        hidden = cycle = false;
        start = end = cursor;
        context = "";
        if (!local || cursor < leading || selection != cursor) return;
        while (start > leading && !Character.isWhitespace(text.charAt(start - 1))) start--;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        context = text.substring(leading, start);
        candidates = commands.complete(text.substring(leading, cursor));
        candidates.removeIf(word -> text.length() - (end - start) + word.length() > field.getMaxStringLength());
        if (candidates.isEmpty()) hint = commands.previewHint(text.substring(leading, cursor));
    }

    public boolean local() {
        refresh();
        return local;
    }

    public String suffix() {
        refresh();
        if (hidden || candidates.isEmpty() || cursor != draft.length()) return "";
        String word = candidates.get(selected);
        String typed = draft.substring(start, cursor);
        return word.regionMatches(true, 0, typed, 0, typed.length()) ? word.substring(typed.length()) : "";
    }

    private int rows() { return hidden ? 0 : Math.min(MAX_ROWS, candidates.size()); }

    private void move(int delta) {
        selected = Math.floorMod(selected + delta, candidates.size());
        first = Math.max(selected - rows() + 1, Math.min(first, selected));
    }

    private void accept(boolean keepAlternatives) {
        String word = candidates.get(selected);
        field.setCursorPosition(start);
        field.setSelectionPos(end);
        field.writeText(word);
        draft = field.getText();
        end = cursor = selection = field.getCursorPosition();
        cycle = keepAlternatives && candidates.size() > 1;
        hidden = !cycle;
    }

    public boolean key(int key, boolean shift) {
        refresh();
        if (!local && candidates.isEmpty()) return false;
        if (key == 15) {
            hidden = false;
            if (!candidates.isEmpty()) {
                if (cycle || shift) move(shift ? -1 : 1);
                accept(true);
            }
            return true;
        }
        if (rows() == 0) return false;
        if (key == 1) {
            hidden = true;
            cycle = false;
            return true;
        }
        if (key == 200 || key == 208) {
            move(key == 200 ? -1 : 1);
            cycle = false;
            return true;
        }
        return false;
    }

    /** Keep the server's replacement separate from local command parsing. */
    public void serverSuggestions(List<String> words) {
        refresh();
        if (local || selection != cursor) return;
        start = field.func_146197_a(-1, cursor, false);
        end = cursor;
        while (end < draft.length() && !Character.isWhitespace(draft.charAt(end))) end++;
        candidates = new ArrayList<>(words);
        candidates.removeIf(word -> draft.length() - (end - start) + word.length() > field.getMaxStringLength());
        first = selected = 0;
        hidden = cycle = false;
        if (candidates.size() == 1) {
            accept(false);
            candidates = Collections.emptyList();
        }
    }

    private void layout(int screenWidth) {
        refresh();
        width = Math.max(20, Math.min(screenWidth - LEFT * 2,
                Math.max(210, mc.ingameGUI.getChatGUI().getChatWidth())));
        bottom = field.yPosition + 12 - 43;
        int hintRows = !hidden && !hint.isEmpty() ? 1 : 0;
        top = bottom - INPUT - (rows() + hintRows) * ROW;
    }

    public int historyBottomInset(int screenWidth) {
        layout(screenWidth);
        return field.yPosition + 12 - top + 3;
    }

    private boolean contains(int x, int y) {
        return x >= LEFT && x < LEFT + width && y >= top && y < bottom;
    }

    public boolean click(int x, int y, int screenWidth) {
        layout(screenWidth);
        if (!contains(x, y)) return false;
        if (y >= bottom - INPUT) {
            edit.clickText(x, TEXT);
        } else {
            int row = (y - top) / ROW;
            if (row < rows()) {
                selected = first + row;
                accept(false);
            }
        }
        return true;
    }

    public boolean scroll(int x, int y, int screenWidth, int direction) {
        layout(screenWidth);
        if (rows() == 0 || !contains(x, y) || y >= bottom - INPUT) return false;
        move(direction);
        cycle = false;
        return true;
    }

    public boolean draw(int screenWidth, int mouseX, int mouseY) {
        layout(screenWidth);
        if (space == null) space = new GuiSpace(mc, screenWidth, field.yPosition + 12, 1f);
        ControlStyle style = ControlStyle.of(mc);
        int inputY = bottom - INPUT;
        float opacity = mc.getHanabi().chat.inputOpacity.get().floatValue() / 100f;
        if (top < inputY)
            HanabiUi.rounded(LEFT - 3, top - 1, width + 5, inputY - top + 1, 3, HanabiUi.alpha(0xff151920, opacity));
        HanabiUi.rounded(LEFT - 3, inputY, width + 5, INPUT + 1, 3, HanabiUi.alpha(0xff10141a, opacity));
        for (int i = 0; i < rows(); i++) {
            int index = first + i, y = top + i * ROW;
            boolean active = index == selected;
            boolean hover = contains(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW;
            String word = candidates.get(index);
            float center = y + ROW / 2f;
            if (active || hover) HanabiUi.rounded(LEFT - 2, y, width + 3, ROW, 2,
                    HanabiUi.alpha(active ? 0x586db59e : 0x3affffff, opacity));
            if (active) style.label(mc, "›", LEFT, center, 10, MINT, false, true);
            style.fittedLabel(mc, word, TEXT, center, 9.5f, width - 12, active || hover ? MINT : INK, true);
            if (active && local) {
                String detail = details.computeIfAbsent(word, candidate -> commands.suggestionDetail(context, candidate));
                int x = TEXT + (int)Math.ceil(style.width(mc, word, 9.5f)) + 9;
                if (!detail.isEmpty() && x + 24 < LEFT + width)
                    style.fittedLabel(mc, detail, x, center, 8.5f, LEFT + width - x, MUTED, true);
            }
        }
        if (!hidden && !hint.isEmpty())
            style.fittedLabel(mc, hint, TEXT, top + ROW / 2f, 9, width - 12, MUTED, true);
        style.label(mc, "›", LEFT, inputY + INPUT / 2f, 11, MINT, false, true);
        edit.drawText(space, TEXT, inputY, width - 12, INPUT,
                field.getText().isEmpty() ? I18n.format("hanabi.chat.placeholder") : "", suffix(), true);
        return contains(mouseX, mouseY);
    }
}
