package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import cn.hanabi.module.ClientModule;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiScreen;
import cn.hanabi.platform.Keyboard;
import cn.hanabi.platform.Mouse;
import net.minecraft.client.resources.I18n;

public final class ClickGui extends GuiScreen {
    private final GuiScreen parent;
    private final List<ModulePanel> panels = new ArrayList<>();
    private final MenuBlur blur = new MenuBlur();
    private final KeybindControl keybind = new KeybindControl();
    private final ModeCombo combo = new ModeCombo();
    private GuiSpace space;
    private EditField search;
    private AzurePage azure;
    private SettingsEditor editor;
    private ModulePanel dragging;
    private float dragX, dragY;

    public ClickGui(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        combo.reset();
        keybind.cancel();
        finishDrag();
        space = new GuiSpace(mc, width, height, mc.getHanabi().clickGui().azure());
        if (search == null)
            search = new EditField(mc, "", 80, true);
        if (mc.getHanabi().clickGui().azure()) {
            if (editor != null) {
                editor.release();
                editor = null;
            }
            if (azure == null) azure = new AzurePage(mc, keybind, combo);
            azure.layout(space);
        } else {
            azure = null;
        }
        layoutPanels();
        Keyboard.enableRepeatEvents(true);
    }
    private void layoutPanels() {
        panels.clear();
        for (ClientModule.Category category : ClientModule.Category.values()) {
            ModulePanel panel = new ModulePanel(category, mc.getHanabi().modules());
            Point2D.Float p = mc.getHanabi().config().panelPosition(category.name());
            position(panel, p == null ? 10 + 150 * category.ordinal() : p.x, p == null ? 50 : p.y);
            panels.add(panel);
        }
        filter();
    }
    private void filter() {
        String query = search.text().trim().toLowerCase(Locale.ROOT);
        for (ModulePanel p : panels)
            p.filter(query);
    }
    private void position(ModulePanel p, float x, float y) {
        p.x = Math.max(1, Math.min(x, space.w - ModulePanel.WIDTH - 1));
        p.y = Math.max(22, Math.min(y, space.h - ModulePanel.HEIGHT - 23));
    }
    private void finishDrag() {
        if (dragging != null) {
            mc.getHanabi().config().setPanelPosition(dragging.category.name(), dragging.x, dragging.y);
            dragging = null;
        }
    }

    @Override
    public void drawScreen(int ignoredX, int ignoredY, float ticks) {
        if (mc.getHanabi().clickGui().modern()) { mc.getHanabi().clickGui().interfaceScreen(mc).open(parent); return; }
        if ((azure != null) != mc.getHanabi().clickGui().azure()) initGui();
        combo.beginFrame(mc);
        float fx = space.x(Mouse.windowX()), fy = space.y(Mouse.windowY());
        int mx = (int) Math.floor(fx), my = (int) Math.floor(fy);
        if (dragging != null)
            position(dragging, fx - dragX, fy - dragY);
        if (editor != null)
            editor.move(mx, my);
        if (azure != null)
            azure.move(fx, fy);
        if (mc.theWorld == null) {
            if (azure == null) HanabiUi.lake(mc, width, height);
            else drawRect(0, 0, width, height, 0xff101923);
        }
        boolean glass = azure == null && mc.getHanabi().clickGui().blur.get()
                && blur.prepare(mc);
        if (azure == null) {
            drawRect(0, 0, width, height, 0x1effffff);
            for (ModulePanel p : panels)
                p.update(mc);
            if (glass) {
                space.begin();
                for (ModulePanel p : panels)
                    p.shadow();
                space.end();
                if (editor == null)
                    blur.apply(mc, ticks);
            }
        }
        space.begin();
        try {
            if (azure == null)
                drawClassic(mx, my, glass);
            else {
                azure.draw(space, mx, my);
                combo.draw(mc, space, mx, my);
            }
        } finally {
            space.end();
        }
        if (editor != null) {
            // Blur the completed backdrop once, before compositing the translucent sheet and sharp controls.
            if (glass)
                blur.apply(mc, ticks);
            space.begin();
            try {
                drawRect(0, 0, space.w, space.h, 0x28000000);
                editor.draw(space, mx, my);
                combo.draw(mc, space, mx, my);
            } finally {
                space.end();
            }
        }
        if (editor == null && !combo.isOpen()) {
            String label = ModernClickGui.tr("edit");
            int w = hudEditorWidth();
            UiShape.box(4, height-18, w, 14, 3, 0xd3222429, 0, 0);
            ControlStyle.CLASSIC.label(mc, label, 9, height-11, 8, 0xffedf4ff, false);
        }
        mc.getHanabi().notifications.drawFeedback(mc, width, height);
    }
    private void drawClassic(int mx, int my, boolean glass) {
        for (ModulePanel p : panels)
            p.draw(mc, editor == null ? mx : -1, my, glass);
        int middle = space.w / 2;
        if (mc.getHanabi().clickGui().searchBar.get())
            search.draw(space, middle - 60, 2, 120, 19, I18n.format("hanabi.search"), mx, my);
        String reset = I18n.format("hanabi.reset");
        int left = middle + 70, top = 2, height = 19;
        float centerY = top + height * .5f;
        UiShape.box(left, top, resetWidth(reset), height, 5, 0xa827282a, 0x88555557, .8f);
        UiIcon.RESET.draw(mc, left + 6, centerY - 5.5f, 11, 0xffebebed);
        ControlStyle.CLASSIC.label(mc, reset, left + 22, centerY, 10, -1, false);
        HanabiUi.centered(mc, Hanabi.TITLE, space.w / 2f, space.h - 20, 15, -1, false);
    }
    private int hudEditorWidth() {
        return (int)Math.ceil(ControlStyle.CLASSIC.width(mc, ModernClickGui.tr("edit"), 8)) + 10;
    }

    private int resetWidth(String label) {
        return 29 + (int)Math.ceil(ControlStyle.CLASSIC.width(mc, label, 10));
    }

    private ModulePanel at(float x, float y) {
        for (int i = panels.size() - 1; i >= 0; i--)
            if (panels.get(i).contains(x, y))
                return panels.get(i);
        return null;
    }
    @Override
    protected void mouseClicked(int guiX, int guiY, int button) {
        if (keybind.listening()) {
            keybind.mouse(button, mc);
            return;
        }
        if (button == 0 && editor == null && !combo.isOpen() && guiX >= 4 && guiX < 4+hudEditorWidth()
                && guiY >= height-18 && guiY < height-4) {
            mc.getHanabi().clickGui().interfaceScreen(mc).openEditor(this);
            return;
        }
        float fx = space.x(Mouse.eventWindowX()), fy = space.y(Mouse.eventWindowY());
        int x = (int) Math.floor(fx), y = (int) Math.floor(fy);
        if (combo.click(mc, x, y, button)) return;
        if (editor != null) {
            if (editor.contains(x, y))
                editor.click(x, y, button);
            else if (button == 0)
                closeEditor();
            return;
        }
        if (azure != null) {
            azure.click(x, y, button);
            return;
        }
        int mid = space.w / 2;
        if (mc.getHanabi().clickGui().searchBar.get() && button == 0 && y >= 2 && y < 21 && x >= mid - 60 && x < mid + 60) {
            search.click(x, mid - 60);
            return;
        }
        search.focus(false);
        if (button == 0 && y >= 2 && y < 21 && x >= mid + 70 && x < mid + 70 + resetWidth(I18n.format("hanabi.reset"))) {
            UiTransition.screen(mc);
            mc.getHanabi().config().resetPanels();
            layoutPanels();
            return;
        }
        ModulePanel panel = at(fx, fy);
        if (panel == null)
            return;
        panels.remove(panel);
        panels.add(panel);
        if (panel.header(fy) && button == 0) {
            panel.grab();
            dragging = panel;
            dragX = fx - panel.x;
            dragY = fy - panel.y;
            return;
        }
        ClientModule module = panel.row(fy);
        if (module == null)
            return;
        if ((button == 1 || (button == 0 && (fx >= panel.x + 104 || module == mc.getHanabi().clickGui()))) && !module.settings().isEmpty())
            openEditor(module);
        else if (button == 0)
            mc.getHanabi().modules().setEnabled(module.id, !module.isEnabled());
    }
    @Override
    protected void mouseReleased(int rawX, int rawY, int button) {
        if (button != 0)
            return;
        if (dragging != null)
            position(dragging, space.x(Mouse.eventWindowX()) - dragX, space.y(Mouse.eventWindowY()) - dragY);
        finishDrag();
        int x = (int) space.x(Mouse.eventWindowX()), y = (int) space.y(Mouse.eventWindowY());
        if (editor != null) {
            editor.move(x, y);
            editor.release();
        }
        if (azure != null) {
            azure.move(space.x(Mouse.eventWindowX()), space.y(Mouse.eventWindowY()));
            azure.release();
        }
    }
    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = -Integer.signum(Mouse.getEventDWheel());
        if (delta == 0)
            return;
        if (combo.isOpen()) {
            combo.scroll(delta);
            return;
        }
        keybind.cancel();
        float x = space.x(Mouse.eventWindowX()), y = space.y(Mouse.eventWindowY());
        if (editor != null) {
            if (editor.contains((int) x, (int) y))
                editor.scroll(delta);
        } else if (azure != null)
            azure.scroll((int)x, (int)y, delta);
        else {
            ModulePanel p = at(x, y);
            if (p != null)
                p.scroll(delta);
        }
    }
    private void openEditor(ClientModule module) {
        UiTransition.screen(mc);
        editor = new SettingsEditor(mc, module, keybind, combo);
    }
    private void closeEditor() {
        UiTransition.screen(mc);
        editor.release();
        editor = null;
        if (!mc.getHanabi().clickGui().searchBar.get()) {
            search.focus(false);
            search.replace("");
            filter();
        }
        mc.getHanabi().config().save();
    }
    @Override
    public void handleKeyboardInput() throws IOException {
        if (combo.isOpen()) {
            if (Keyboard.getEventKeyState()) combo.key(mc, Keyboard.getEventKey());
            return;
        }
        if (keybind.listening()) {
            if (Keyboard.getEventKeyState()) keybind.key(Keyboard.getEventKey(), mc);
            return;
        }
        if (editor == null && mc.getHanabi().clickGui().keybind.matches(Keyboard.getEventKey())
                && (azure == null ? !search.focused() : !azure.editing())) {
            if (Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent()) mc.displayGuiScreen(parent);
            return;
        }
        super.handleKeyboardInput();
    }
    @Override
    protected void keyTyped(char ch, int key) {
        if (editor != null) {
            if (key == 1) {
                if (!editor.back())
                    closeEditor();
            } else
                editor.key(ch, key);
        } else if (azure != null && azure.key(ch, key)) {
            return;
        } else if (key == 1) {
            mc.displayGuiScreen(parent);
        } else if (azure == null && mc.getHanabi().clickGui().searchBar.get() && search.focused()) {
            String before = search.text();
            if (search.key(ch, key) && !before.equals(search.text())) {
                UiTransition.region(mc, space, 0, 23, space.w, space.h - 45);
                filter();
            }
        }
    }
    @Override
    public void onGuiClosed() {
        finishDrag();
        mc.getHanabi().config().save();
        blur.close();
        UiShape.close();
        Keyboard.enableRepeatEvents(false);
    }
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
