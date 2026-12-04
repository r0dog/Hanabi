package cn.hanabi.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;

/** Client lifecycle and render hooks published synchronously by the game. */
public final class ClientEvents {
    public final InputEvents input = new InputEvents();
    public final RenderEvents render = new RenderEvents();
    public final GameEvents game = new GameEvents();
    /** After input handling, before the world updates its entities. */
    public final EventChannel<Minecraft> afterInput = new EventChannel<>();
    /** After player physics, immediately before the walking update. */
    public final EventChannel<EntityPlayerSP> beforeWalkingUpdate = new EventChannel<>();
    /** Immediately after the walking update returns. */
    public final EventChannel<EntityPlayerSP> afterWalkingUpdate = new EventChannel<>();
    /** The world reference changed and the loadWorld transition has finished. */
    public final EventChannel<WorldChange> worldChanged = new EventChannel<>();
    /** World overlay stage before hand rendering, outside the shader shadow pass. */
    public final EventChannel<WorldRender> worldRender = new EventChannel<>();
    /** The normal HUD overlay stage when the debug overlay is hidden. */
    public final EventChannel<Minecraft> hudRender = new EventChannel<>();

    public static final class WorldChange {
        public final Minecraft client;
        public final WorldClient previousWorld;
        public final WorldClient world;

        public WorldChange(Minecraft client, WorldClient previousWorld, WorldClient world) {
            this.client = client;
            this.previousWorld = previousWorld;
            this.world = world;
        }
    }

    public static final class WorldRender {
        public final Minecraft client;
        public final float partialTicks;
        public final int pass;

        public WorldRender(Minecraft client, float partialTicks, int pass) {
            this.client = client;
            this.partialTicks = partialTicks;
            this.pass = pass;
        }
    }
}
