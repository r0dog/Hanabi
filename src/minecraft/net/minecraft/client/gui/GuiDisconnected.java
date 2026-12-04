package net.minecraft.client.gui;

import cn.hanabi.event.GameEvents;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.IChatComponent;

public class GuiDisconnected extends GuiScreen
{
    private String reason;
    private IChatComponent message;
    private List<String> multilineMessage;
    private final GuiScreen parentScreen;
    private int field_175353_i;
    private final net.minecraft.client.multiplayer.ServerData previousServer;
    private int elapsed;

    public GuiDisconnected(GuiScreen screen, String reasonLocalizationKey, IChatComponent chatComp)
    {
        this(screen, reasonLocalizationKey, chatComp, null);
    }

    public GuiDisconnected(GuiScreen screen, String reasonLocalizationKey, IChatComponent chatComp, net.minecraft.client.multiplayer.ServerData previousServer)
    {
        this.previousServer = previousServer;
        this.parentScreen = screen;
        this.reason = I18n.format(reasonLocalizationKey, new Object[0]);
        this.message = chatComp;
    }

    /**
     * Fired when a key is typed (except F11 which toggles full screen). This is the equivalent of
     * KeyListener.keyTyped(KeyEvent e). Args : character (character on the key), keyCode (lwjgl Keyboard key code)
     */
    protected void keyTyped(char typedChar, int keyCode) throws IOException
    {
    }

    /**
     * Adds the buttons (and other controls) to the screen in question. Called when the GUI is displayed and when the
     * window resizes, the buttonList is cleared beforehand.
     */
    public void updateScreen()
    {
        if (previousServer == null) return;
        int delay = this.reconnectDelay();
        if (delay >= 0 && ++elapsed >= delay * 20)
            mc.displayGuiScreen(new net.minecraft.client.multiplayer.GuiConnecting(parentScreen, mc, previousServer));
    }

    private int reconnectDelay()
    {
        return this.mc.getHanabi().events().game.reconnectDelay.post(new GameEvents.ReconnectDelay()).seconds;
    }

    public void initGui()
    {
        this.buttonList.clear();
        this.multilineMessage = this.fontRendererObj.listFormattedStringToWidth(this.message.getFormattedText(), this.width - 50);
        this.field_175353_i = this.multilineMessage.size() * this.fontRendererObj.FONT_HEIGHT;
        this.buttonList.add(new GuiButton(0, this.width / 2 - 100, this.height / 2 + this.field_175353_i / 2 + this.fontRendererObj.FONT_HEIGHT, I18n.format("gui.toMenu", new Object[0])));
    }

    /**
     * Called by the controls from the buttonList when activated. (Mouse pressed for buttons)
     */
    protected void actionPerformed(GuiButton button) throws IOException
    {
        if (button.id == 0)
        {
            this.mc.displayGuiScreen(this.parentScreen);
        }
    }

    /**
     * Draws the screen and all the components in it. Args : mouseX, mouseY, renderPartialTicks
     */
    public void drawScreen(int mouseX, int mouseY, float partialTicks)
    {
        this.drawDefaultBackground();
        this.drawCenteredString(this.fontRendererObj, this.reason, this.width / 2, this.height / 2 - this.field_175353_i / 2 - this.fontRendererObj.FONT_HEIGHT * 2, 11184810);
        int i = this.height / 2 - this.field_175353_i / 2;

        if (this.multilineMessage != null)
        {
            for (String s : this.multilineMessage)
            {
                this.drawCenteredString(this.fontRendererObj, s, this.width / 2, i, 16777215);
                i += this.fontRendererObj.FONT_HEIGHT;
            }
        }

        int delay = previousServer == null ? -1 : this.reconnectDelay();
        if (delay >= 0) {
            int seconds = Math.max(0, delay - elapsed / 20);
            drawCenteredString(fontRendererObj, I18n.format("hanabi.reconnect", seconds), width / 2, height / 2 + field_175353_i / 2 + 36, 0xffc8d8e0);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
