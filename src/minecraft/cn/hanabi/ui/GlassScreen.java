package cn.hanabi.ui;

import cn.hanabi.platform.Keyboard;
import cn.hanabi.platform.Mouse;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;

/** The screen that hosts a liquid glass menu page. */
public final class GlassScreen extends GuiScreen {
    private final GlassPage page;

    private GlassScreen(GlassPage page) {
        this.page = page;
        page.host = this;
    }

    /**
     * While the liquid glass interface is selected, the world and server lists are its own pages.
     * Everything that opens the vanilla screens comes through here, so they need no changes.
     */
    public static GuiScreen redirect(Minecraft mc, GuiScreen screen) {
        if (mc.getHanabi() == null || !mc.getHanabi().clickGui().glass()) return screen;
        if (screen != null && screen.getClass() == GuiSelectWorld.class)
            return new GlassScreen(new GlassWorlds(mc, ((GuiSelectWorld) screen).parent()));
        if (screen != null && screen.getClass() == GuiMultiplayer.class)
            return new GlassScreen(new GlassServers(mc, ((GuiMultiplayer) screen).parent()));
        return screen;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        page.opened();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        page.closed();
    }

    @Override
    public void updateScreen() {
        page.tick();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        page.frame();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        page.click(button);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        page.release(button);
    }

    @Override
    protected void keyTyped(char ch, int key) {
        page.key(ch, key);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        double wheel = -Mouse.getEventDWheel() / 120.0;
        if (wheel != 0) page.wheel(wheel);
    }
}
