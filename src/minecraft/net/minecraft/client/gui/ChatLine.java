package net.minecraft.client.gui;

import net.minecraft.util.IChatComponent;

public class ChatLine
{
    /** GUI Update Counter value this Line was created at */
    private final int updateCounterCreated;
    private final IChatComponent lineString;

    /**
     * int value to refer to existing Chat Lines, can be 0 which means unreferrable
     */
    private final int chatLineID;

    final long receivedAtNanos;

    public ChatLine(int counter, IChatComponent text, int id)
    {
        this(counter, text, id, 0L);
    }

    ChatLine(int counter, IChatComponent text, int id, long receivedAtNanos)
    {
        this.lineString = text;
        this.updateCounterCreated = counter;
        this.chatLineID = id;
        this.receivedAtNanos = receivedAtNanos;
    }

    public IChatComponent getChatComponent()
    {
        return this.lineString;
    }

    public int getUpdatedCounter()
    {
        return this.updateCounterCreated;
    }

    public int getChatLineID()
    {
        return this.chatLineID;
    }
}
