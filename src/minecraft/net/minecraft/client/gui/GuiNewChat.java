package net.minecraft.client.gui;

import cn.hanabi.module.ChatSettings;
import com.google.common.collect.Lists;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class GuiNewChat extends Gui
{
    private static final Logger logger = LogManager.getLogger();
    private final Minecraft mc;
    private final List<String> sentMessages = Lists.<String>newArrayList();
    private final List<ChatLine> chatLines = Lists.<ChatLine>newArrayList();
    private final List<ChatLine> drawnChatLines = Lists.<ChatLine>newArrayList();
    private static final int STYLED_LEFT = 6;
    private static final int STYLED_ROW = 11;
    private int scrollPos;
    private boolean isScrolled;

    public GuiNewChat(Minecraft mcIn)
    {
        this.mc = mcIn;
    }

    public void drawChat(int updateCounter)
    {
        if (mc.gameSettings.chatVisibility == EntityPlayer.EnumChatVisibility.HIDDEN || drawnChatLines.isEmpty()) return;
        ChatSettings chat = mc.getHanabi().chat;
        boolean styled = chat.isEnabled();
        boolean open = getChatOpen();
        boolean animate = styled && chat.animation.get() && scrollPos == 0;
        float backdrop = styled && chat.backdrop.get() ? chat.opacity.get().floatValue() / 100f : 0;
        long colorTime = System.currentTimeMillis();
        int rowHeight = styled ? STYLED_ROW : 9;
        int visible = Math.min(getLineCount(), drawnChatLines.size() - scrollPos);
        float opacity = mc.gameSettings.chatOpacity * .9f + .1f;
        float scale = getChatScale();
        int width = MathHelper.ceiling_float_int(getChatWidth() / scale);
        long now = System.nanoTime();

        GlStateManager.pushMatrix();
        // GuiIngame already translated to 48 units above the bottom of the screen.
        GlStateManager.translate(styled ? STYLED_LEFT : 2, styled ? 48 - styledBottomInset() : 20, 0);
        GlStateManager.scale(scale, scale, 1);
        for (int row = 0; row < visible; row++) {
            ChatLine line = drawnChatLines.get(scrollPos + row);
            int age = updateCounter - line.getUpdatedCounter();
            if (!open && age >= 200) continue;
            double fade = open ? 1 : MathHelper.clamp_double((200 - age) / 20.0, 0, 1);
            float entering = 0;
            if (animate && line.receivedAtNanos != 0) {
                float remaining = MathHelper.clamp_float(1 - (now - line.receivedAtNanos) / 180_000_000f, 0, 1);
                entering = remaining * remaining;
            }
            int alpha = (int)(255 * fade * fade * opacity * (1 - .65f * entering));
            if (alpha <= 3) continue;

            int bottom = -row * rowHeight;
            String text = line.getChatComponent().getFormattedText();
            if (styled) text = GuiUtilRenderComponents.func_178909_a(text, false);
            float x = open ? 0 : 3 * entering;
            if (!styled) {
                drawRect(0, bottom - 9, width + 4, bottom, (alpha / 2) << 24);
            } else if (backdrop > 0) {
                int tint = chat.background.get().sample(row / (float)Math.max(1, visible - 1), colorTime);
                int a = Math.round(alpha * backdrop * ((tint >>> 24) / 255f));
                drawRect(-2, bottom - rowHeight, width + 2, bottom, (a << 24) | (tint & 0xffffff));
            }
            GlStateManager.enableBlend();
            mc.fontRendererObj.drawStringWithShadow(text, x, bottom - (styled ? 9 : 8), 0xffffff | alpha << 24);
            GlStateManager.disableAlpha();
            GlStateManager.disableBlend();
        }

        if (open && visible > 0 && (styled ? scrollPos > 0 : drawnChatLines.size() > visible)) {
            int count = drawnChatLines.size();
            int height = visible * (styled ? rowHeight : mc.fontRendererObj.FONT_HEIGHT + 1);
            int offset = scrollPos * height / count;
            int thumb = Math.max(1, height * visible / count);
            if (styled) {
                drawRect(-4, -offset, -3, -offset - thumb, 0x90ffffff);
            } else {
                int alpha = offset > 0 ? 170 : 96;
                int color = isScrolled ? 13382451 : 3355562;
                drawRect(-3, -offset, -1, -offset - thumb, color | alpha << 24);
                drawRect(-1, -offset, -2, -offset - thumb, 13421772 | alpha << 24);
            }
        }
        GlStateManager.popMatrix();
    }

    private int styledBottomInset() {
        return getChatOpen() ? ((GuiChat)mc.currentScreen).historyBottomInset() : 43;
    }

    /**
     * Clears the chat.
     */
    public void clearChatMessages()
    {
        this.resetScroll();
        this.drawnChatLines.clear();
        this.chatLines.clear();
        this.sentMessages.clear();
    }

    public void printChatMessage(IChatComponent chatComponent)
    {
        this.printChatMessageWithOptionalDeletion(chatComponent, 0);
    }

    /**
     * prints the ChatComponent to Chat. If the ID is not 0, deletes an existing Chat Line of that ID from the GUI
     */
    public void printChatMessageWithOptionalDeletion(IChatComponent chatComponent, int chatLineId)
    {
        this.setChatLine(chatComponent, chatLineId, this.mc.ingameGUI.getUpdateCounter(), false);
        logger.info("[CHAT] " + chatComponent.getUnformattedText());
    }

    private void setChatLine(IChatComponent chatComponent, int chatLineId, int updateCounter, boolean displayOnly)
    {
        if (chatLineId != 0 && !displayOnly)
        {
            this.deleteChatLine(chatLineId);
        }

        int i = MathHelper.floor_float((float)this.getChatWidth() / this.getChatScale());
        List<IChatComponent> list = GuiUtilRenderComponents.splitText(chatComponent, i, this.mc.fontRendererObj, false, false);
        boolean flag = this.getChatOpen();

        long receivedAt = displayOnly ? 0L : System.nanoTime();
        for (IChatComponent ichatcomponent : list)
        {
            this.drawnChatLines.add(0, new ChatLine(updateCounter, ichatcomponent, chatLineId, receivedAt));
            if (flag && this.scrollPos > 0)
            {
                this.isScrolled = true;
                this.scroll(1);
            }

        }

        while (this.drawnChatLines.size() > 100)
        {
            this.drawnChatLines.remove(this.drawnChatLines.size() - 1);
        }

        if (!displayOnly)
        {
            this.chatLines.add(0, new ChatLine(updateCounter, chatComponent, chatLineId));

            while (this.chatLines.size() > 100)
            {
                this.chatLines.remove(this.chatLines.size() - 1);
            }
        }
    }

    public void refreshChat()
    {
        this.drawnChatLines.clear();
        this.resetScroll();

        for (int i = this.chatLines.size() - 1; i >= 0; --i)
        {
            ChatLine chatline = (ChatLine)this.chatLines.get(i);
            this.setChatLine(chatline.getChatComponent(), chatline.getChatLineID(), chatline.getUpdatedCounter(), true);
        }
    }

    public List<String> getSentMessages()
    {
        return this.sentMessages;
    }

    /**
     * Adds this string to the list of sent messages, for recall using the up/down arrow keys
     *  
     * @param message The message to add in the sendMessage List
     */
    public void addToSentMessages(String message)
    {
        if (this.sentMessages.isEmpty() || !((String)this.sentMessages.get(this.sentMessages.size() - 1)).equals(message))
        {
            this.sentMessages.add(message);
        }
    }

    /**
     * Resets the chat scroll (executed when the GUI is closed, among others)
     */
    public void resetScroll()
    {
        this.scrollPos = 0;
        this.isScrolled = false;
    }

    /**
     * Scrolls the chat by the given number of lines.
     *  
     * @param amount The amount to scroll
     */
    public void scroll(int amount)
    {
        this.scrollPos += amount;
        int i = this.drawnChatLines.size();

        if (this.scrollPos > i - this.getLineCount())
        {
            this.scrollPos = i - this.getLineCount();
        }

        if (this.scrollPos <= 0)
        {
            this.scrollPos = 0;
            this.isScrolled = false;
        }
    }

    /**
     * Gets the chat component under the mouse
     *  
     * @param mouseX The x position of the mouse
     * @param mouseY The y position of the mouse
     */
    public IChatComponent getChatComponent(int mouseX, int mouseY)
    {
        if (!getChatOpen()) return null;
        ScaledResolution resolution = new ScaledResolution(mc);
        float scale = getChatScale();
        boolean styled = mc.getHanabi().chat.isEnabled();
        int x, fromBottom, rowHeight;
        if (styled) {
            double guiX = (double)mouseX * resolution.getScaledWidth_double() / mc.displayWidth;
            double guiY = (mc.displayHeight - 1 - mouseY) * resolution.getScaledHeight_double() / mc.displayHeight;
            double bottom = resolution.getScaledHeight() - styledBottomInset();
            x = MathHelper.floor_double((guiX - STYLED_LEFT) / scale);
            fromBottom = MathHelper.ceiling_double_int((bottom - guiY) / scale) - 1;
            rowHeight = STYLED_ROW;
        } else {
            int factor = resolution.getScaleFactor();
            x = MathHelper.floor_float((mouseX / factor - 3) / scale);
            fromBottom = MathHelper.floor_float((mouseY / factor - 27) / scale);
            rowHeight = mc.fontRendererObj.FONT_HEIGHT;
        }
        if (x < 0 || fromBottom < 0 || x > getChatWidth() / scale) return null;
        int row = fromBottom / rowHeight;
        if (row >= getLineCount() || row + scrollPos >= drawnChatLines.size()) return null;
        int end = 0;
        for (IChatComponent part : drawnChatLines.get(row + scrollPos).getChatComponent()) {
            if (part instanceof ChatComponentText) {
                String text = ((ChatComponentText)part).getChatComponentText_TextValue();
                end += mc.fontRendererObj.getStringWidth(GuiUtilRenderComponents.func_178909_a(text, false));
                if (x < end) return part;
            }
        }
        return null;
    }

    /**
     * Returns true if the chat GUI is open
     */
    public boolean getChatOpen()
    {
        return this.mc.currentScreen instanceof GuiChat;
    }

    /**
     * finds and deletes a Chat line by ID
     *  
     * @param id The ChatLine's id to delete
     */
    public void deleteChatLine(int id)
    {
        Iterator<ChatLine> iterator = this.drawnChatLines.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline = (ChatLine)iterator.next();

            if (chatline.getChatLineID() == id)
            {
                iterator.remove();
            }
        }

        iterator = this.chatLines.iterator();

        while (iterator.hasNext())
        {
            ChatLine chatline1 = (ChatLine)iterator.next();

            if (chatline1.getChatLineID() == id)
            {
                iterator.remove();
                break;
            }
        }
    }

    public int getChatWidth()
    {
        return calculateChatboxWidth(this.mc.gameSettings.chatWidth);
    }

    public int getChatHeight()
    {
        return calculateChatboxHeight(this.getChatOpen() ? this.mc.gameSettings.chatHeightFocused : this.mc.gameSettings.chatHeightUnfocused);
    }

    /**
     * Returns the chatscale from mc.gameSettings.chatScale
     */
    public float getChatScale()
    {
        return this.mc.gameSettings.chatScale;
    }

    public static int calculateChatboxWidth(float scale)
    {
        int i = 320;
        int j = 40;
        return MathHelper.floor_float(scale * (float)(i - j) + (float)j);
    }

    public static int calculateChatboxHeight(float scale)
    {
        int i = 180;
        int j = 20;
        return MathHelper.floor_float(scale * (float)(i - j) + (float)j);
    }

    public int getLineCount()
    {
        if (!mc.getHanabi().chat.isEnabled()) return getChatHeight() / 9;
        int lines = Math.max(1, getChatHeight() / STYLED_ROW);
        if (getChatOpen()) {
            int room = mc.currentScreen.height - styledBottomInset() - 3;
            lines = Math.min(lines, Math.max(1, (int)(room / (getChatScale() * STYLED_ROW))));
        }
        return lines;
    }
}
