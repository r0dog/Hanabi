package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import cn.hanabi.module.ClientModule;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.platform.Keyboard;
import net.minecraft.client.platform.Mouse;
import net.minecraft.client.resources.I18n;

public final class ClickGui extends GuiScreen {
    private final GuiScreen parent;
    private final List<ModulePanel> panels = new ArrayList<>();
    private final MenuBlur blur = new MenuBlur();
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
        finishDrag();
        space = new GuiSpace(mc, width, height, mc.getHanabi().config().azureGui());
        if (search == null)
            search = new EditField(mc, "", 80);
        azure = mc.getHanabi().config().azureGui() ? new AzurePage(mc, m -> editor = new SettingsEditor(mc, m))
                                                   : null;
        if (azure != null)
            azure.layout(space);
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
        float fx = space.x(Mouse.windowX()), fy = space.y(Mouse.windowY());
        int mx = (int) Math.floor(fx), my = (int) Math.floor(fy);
        if (dragging != null)
            position(dragging, fx - dragX, fy - dragY);
        if (editor != null)
            editor.move(mx, my);
        if (azure != null)
            azure.move(fx);
        if (azure == null && mc.theWorld == null)
            HanabiUi.lake(mc, width, height);
        boolean glass = azure == null && mc.getHanabi().animate() && mc.getHanabi().animations().blur.get()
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
            else
                azure.draw(space, mx, my);
            int left = azure == null ? 5 : space.w - 78;
            if (azure == null)
                drawRect(left, 0, left + 73, 20, 0x85000000);
            else
                AzurePage.Skin.NAVIBAR_NO.draw(mc, left, 0, 73, 20);
            HanabiUi.centered(mc, azure == null ? "AzureWare" : "Classic", left + 36, 4, 10, -1, false);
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
            } finally {
                space.end();
            }
        }
    }
    private void drawClassic(int mx, int my, boolean glass) {
        for (ModulePanel p : panels)
            p.draw(mc, editor == null ? mx : -1, my, glass);
        int middle = space.w / 2;
        drawRect(middle - 60, 0, middle + 60, 20, 0x90000000);
        search.draw(space, middle - 55, 4, 110, I18n.format("hanabi.search"));
        drawRect(middle + 80, 0, middle + 130, 20, 0x90000000);
        HanabiUi.centered(mc, I18n.format("hanabi.reset"), middle + 105, 4, 10, -1, false);
        HanabiUi.centered(mc, Hanabi.TITLE, space.w / 2f, space.h - 20, 15, -1, false);
    }
    private ModulePanel at(float x, float y) {
        for (int i = panels.size() - 1; i >= 0; i--)
            if (panels.get(i).contains(x, y))
                return panels.get(i);
        return null;
    }
    @Override
    protected void mouseClicked(int guiX, int guiY, int button) {
        float fx = space.x(Mouse.eventWindowX()), fy = space.y(Mouse.eventWindowY());
        int x = (int) Math.floor(fx), y = (int) Math.floor(fy);
        if (editor != null) {
            if (editor.contains(x, y))
                editor.click(x, y, button);
            else if (button == 0)
                closeEditor();
            return;
        }
        int left = azure == null ? 5 : space.w - 78;
        if (button == 0 && y >= 0 && y < 20 && x >= left && x < left + 73) {
            mc.getHanabi().config().setAzureGui(azure == null);
            search.focus(false);
            initGui();
            return;
        }
        if (azure != null) {
            azure.click(space, x, y, button);
            return;
        }
        int mid = space.w / 2;
        if (button == 0 && y < 20 && x >= mid - 60 && x < mid + 60) {
            search.click(x, mid - 55);
            return;
        }
        search.focus(false);
        if (button == 0 && y < 20 && x >= mid + 80 && x < mid + 130) {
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
        if ((button == 1 || (button == 0 && fx >= panel.x + 104)) && !module.settings().isEmpty())
            editor = new SettingsEditor(mc, module);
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
            azure.move(space.x(Mouse.eventWindowX()));
            azure.release(space);
        }
    }
    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = -Integer.signum(Mouse.getEventDWheel());
        if (delta == 0)
            return;
        float x = space.x(Mouse.eventWindowX()), y = space.y(Mouse.eventWindowY());
        if (editor != null) {
            if (editor.contains((int) x, (int) y))
                editor.scroll(delta);
        } else if (azure != null)
            azure.scroll(delta);
        else {
            ModulePanel p = at(x, y);
            if (p != null)
                p.scroll(delta);
        }
    }
    private void closeEditor() {
        editor.release();
        editor = null;
        mc.getHanabi().config().save();
        if (azure != null)
            azure.layout(space);
    }
    @Override
    protected void keyTyped(char ch, int key) {
        if (editor != null) {
            if (key == 1) {
                if (!editor.back())
                    closeEditor();
            } else
                editor.key(ch, key);
        } else if (key == 1 || (key == Hanabi.CLICK_GUI_KEY && !search.focused() && !Keyboard.isRepeatEvent()))
            mc.displayGuiScreen(parent);
        else if (azure == null && search.key(ch, key))
            filter();
    }
    @Override
    public void onGuiClosed() {
        finishDrag();
        mc.getHanabi().config().save();
        blur.close();
        Keyboard.enableRepeatEvents(false);
    }
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
