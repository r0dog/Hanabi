package cn.hanabi.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.network.Packet;

public final class GameEvents {
    public final EventChannel<Minecraft> screenOpening = new EventChannel<>();
    public final EventChannel<Minecraft> beforePositionCorrection = new EventChannel<>();
    public final EventChannel<ServerMessage> serverMessage = new EventChannel<>();
    public final EventChannel<Entity> entityHurt = new EventChannel<>();
    public final EventChannel<DeathScreenTick> deathScreenTick = new EventChannel<>();
    public final EventChannel<ReconnectDelay> reconnectDelay = new EventChannel<>();
    public final EventChannel<ChatSubmit> chatSubmit = new EventChannel<>();
    public final EventChannel<ModuleMenu> moduleMenuRequested = new EventChannel<>();
    /** An outgoing packet is about to be flushed to the server. */
    public final EventChannel<PacketOut> packetSend = new EventChannel<>();
    /** An incoming packet is about to be processed. */
    public final EventChannel<PacketIn> packetReceive = new EventChannel<>();

    public static final class PacketOut extends CancellableEvent {
        /** The packet to send; the identifier is honoured after dispatch. */
        public Packet<?> packet;

        public PacketOut(Packet<?> packet) {
            this.packet = packet;
        }
    }

    public static final class PacketIn extends CancellableEvent {
        /** The packet to process; the identifier is honoured after dispatch. */
        public Packet<?> packet;

        public PacketIn(Packet<?> packet) {
            this.packet = packet;
        }
    }

    public static final class ChatSubmit extends CancellableEvent {
        public final Minecraft client;
        public final String text;
        public final Runnable closeChat;

        public ChatSubmit(Minecraft client, String text, Runnable closeChat) {
            this.client = client;
            this.text = text;
            this.closeChat = closeChat;
        }
    }

    public static final class ModuleMenu {
        public final Minecraft client;
        public final GuiScreen parent;

        public ModuleMenu(Minecraft client, GuiScreen parent) {
            this.client = client;
            this.parent = parent;
        }
    }

    public static final class ServerMessage {
        public final Minecraft client;
        public final net.minecraft.util.IChatComponent component;
        public final byte type;

        public ServerMessage(Minecraft client, net.minecraft.util.IChatComponent component, byte type) {
            this.client = client;
            this.component = component;
            this.type = type;
        }
    }

    public static final class DeathScreenTick {
        public final Minecraft client;
        public final int elapsed;

        public DeathScreenTick(Minecraft client, int elapsed) {
            this.client = client;
            this.elapsed = elapsed;
        }
    }

    public static final class ReconnectDelay {
        /** Negative when automatic reconnect is disabled. */
        public int seconds = -1;
    }
}
