package cn.hanabi.ui;

import cn.hanabi.command.ClientCommands;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;

/** Local suggestions for the token under the caret. Navigation never changes the draft. */
public final class ChatCommandPreview {
    private static final int LEFT = 8, PAD = 4, ROW = 15, INPUT = 21, MAX_ROWS = 4;
    private static final int INK = 0xfff0f5f4, MUTED = 0xffa4b6b3, MINT = 0xffa2e7d4;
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
        if (!local) return false;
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

    private String layout(int screenWidth) {
        refresh();
        int screenHeight = field.yPosition + 12;
        int besideHotbar = screenWidth / 2 - 91 - LEFT * 2;
        boolean fitsBeside = besideHotbar >= 168;
        width = Math.min(screenWidth - LEFT * 2, fitsBeside ? Math.min(204, besideHotbar) : 178);
        bottom = screenHeight - (fitsBeside ? 8 : 45);
        String usage = hidden ? "" : hint;
        int listHeight = rows() != 0 ? rows() * ROW + PAD * 2 : usage.isEmpty() ? 0 : ROW + PAD;
        top = bottom - INPUT - listHeight;
        return usage;
    }

    private boolean contains(int x, int y) {
        return local && x >= LEFT && x < LEFT + width && y >= top && y < bottom;
    }

    public boolean click(int x, int y, int screenWidth) {
        layout(screenWidth);
        if (!contains(x, y)) return false;
        if (y >= bottom - INPUT) {
            if (rows() > 0 && x >= LEFT + width - 30) accept(false);
            else edit.clickText(x, LEFT + 23);
            return true;
        }
        int row = (y - top - PAD) / ROW;
        if (y >= top + PAD && row < rows()) {
            selected = first + row;
            accept(false);
        }
        return true;
    }

    public boolean scroll(int x, int y, int screenWidth, int direction) {
        layout(screenWidth);
        if (rows() == 0 || !contains(x, y)) return false;
        move(direction);
        cycle = false;
        return true;
    }

    /** Returns whether the pane covers a chat component under the mouse. */
    public boolean draw(int screenWidth, int mouseX, int mouseY) {
        String usage = layout(screenWidth);
        if (!local) return false;
        if (space == null) space = new GuiSpace(mc, screenWidth, field.yPosition + 12, 1f);
        ControlStyle style = ControlStyle.of(mc);
        int right = LEFT + width, inputY = bottom - INPUT;
        UiShape.box(LEFT - .5f, top + 1.5f, width + 1, bottom - top, 7, 0x30070d10, 0, 0);
        UiShape.box(LEFT, top, width, bottom - top, 7, 0xf31a2226, 0x84718182, .65f);
        for (int i = 0; i < rows(); i++) {
            int index = first + i, y = top + PAD + i * ROW;
            boolean active = index == selected;
            if (active || (contains(mouseX, mouseY) && mouseY >= y && mouseY < y + ROW))
                UiShape.box(LEFT + PAD, y, width - PAD * 2, ROW - 1, 4,
                        active ? 0xff324643 : 0xff283337, 0, 0);
            String word = candidates.get(index);
            String detail = details.computeIfAbsent(word, candidate -> commands.suggestionDetail(context, candidate));
            int labelX = LEFT + 10;
            int detailX = LEFT + Math.max(65, Math.min(width / 2, (int)style.width(mc, word, 9.5f) + 20));
            style.fittedLabel(mc, word, labelX, y + 7, 9.5f, (detail.isEmpty() ? right - 8 : detailX - 5) - labelX,
                    active ? MINT : INK);
            if (!detail.isEmpty()) {
                style.fittedLabel(mc, detail, detailX, y + 7, 8.5f, right - detailX - 9, MUTED);
            }
        }
        if (rows() > 0 && candidates.size() > rows()) {
            float track = rows() * ROW - 4, thumb = Math.max(7, track * rows() / candidates.size());
            float y = top + PAD + 2 + (track - thumb) * first / (candidates.size() - rows());
            UiShape.box(right - 3, y, 1.5f, thumb, .75f, 0x99afc2bc, 0, 0);
        }
        if (!usage.isEmpty()) {
            style.fittedLabel(mc, usage, LEFT + 12, (top + inputY) * .5f, 9, width - 24, MUTED);
        }
        if (top < inputY) UiShape.box(LEFT + 9, inputY, width - 18, .6f, 0, 0x555e716e, 0, 0);
        UiIcon.CHEVRON.draw(mc, LEFT + 8, inputY + 6.5f, 8, MINT);
        boolean showTab = rows() > 0;
        edit.drawText(space, LEFT + 23, inputY, width - 23 - (showTab ? 34 : 10), INPUT, "", suffix());
        if (showTab) {
            UiShape.box(right - 29, inputY + 4.5f, 22, 12, 3, 0xff283235, 0x99647071, .6f);
            style.label(mc, "Tab", right - 18, inputY + 10.5f, 8, MUTED, true);
        }
        return contains(mouseX, mouseY);
    }
}
