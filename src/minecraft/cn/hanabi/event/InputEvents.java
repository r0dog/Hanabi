package cn.hanabi.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovementInput;
import net.minecraft.util.Vec3;

public final class InputEvents {
    public final EventChannel<KeyPress> keyPress = new EventChannel<>();
    public final EventChannel<MainMenuKey> mainMenuKey = new EventChannel<>();
    public final EventChannel<Interaction> interaction = new EventChannel<>();
    public final EventChannel<Swing> swing = new EventChannel<>();
    public final EventChannel<Move> move = new EventChannel<>();
    public final EventChannel<MovementCheck> movementCheck = new EventChannel<>();
    public final EventChannel<Turn> turn = new EventChannel<>();
    public final EventChannel<Targeting> targeting = new EventChannel<>();

    public static final class MainMenuKey extends CancellableEvent {
        public final Minecraft client;
        public final GuiScreen screen;
        public final int key;
        public final boolean initialPress;

        public MainMenuKey(Minecraft client, GuiScreen screen, int key, boolean initialPress) {
            this.client = client;
            this.screen = screen;
            this.key = key;
            this.initialPress = initialPress;
        }
    }

    public static final class KeyPress extends CancellableEvent {
        public final Minecraft client;
        public final int key;

        public KeyPress(Minecraft client, int key) {
            this.client = client;
            this.key = key;
        }
    }

    public static final class Interaction extends CancellableEvent {
        public enum Action { ATTACK, USE, PICK, CONTINUE_BREAKING, RESET_BREAKING, RELEASE_USE }

        public final Minecraft client;
        public final Action action;

        public Interaction(Minecraft client, Action action) {
            this.client = client;
            this.action = action;
        }
    }

    public static final class Swing {
        public final Minecraft client;
        public final Entity target;

        public Swing(Minecraft client, Entity target) {
            this.client = client;
            this.target = target;
        }
    }

    public static final class Move {
        public final Minecraft client;
        public final MovementInput input;
        public float sprintForward;

        public Move(Minecraft client, MovementInput input) {
            this.client = client;
            this.input = input;
            this.sprintForward = input.moveForward;
        }
    }

    /** Lets listeners opt in to a movement behavior at the point where vanilla checks it. */
    public static final class MovementCheck {
        public enum Kind { SPRINT, EDGE_GUARD, UPDATE_AS_VIEW_PLAYER }

        public final Minecraft client;
        public final EntityPlayer player;
        public final Kind kind;
        public boolean enabled;

        public MovementCheck(Minecraft client, EntityPlayer player, Kind kind) {
            this.client = client;
            this.player = player;
            this.kind = kind;
        }
    }

    public static final class Targeting {
        public final Minecraft client;
        public final Entity camera;
        /** Setting a direction uses it for both block and entity targeting. */
        public Vec3 direction;

        public Targeting(Minecraft client, Entity camera) {
            this.client = client;
            this.camera = camera;
        }
    }

    public static final class Turn extends CancellableEvent {
        public final Entity player;
        public final float yawDelta;
        public final float pitchDelta;

        public Turn(Entity player, float yawDelta, float pitchDelta) {
            this.player = player;
            this.yawDelta = yawDelta;
            this.pitchDelta = pitchDelta;
        }
    }
}
