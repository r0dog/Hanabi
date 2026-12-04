package cn.hanabi.platform;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import static org.lwjgl.glfw.GLFW.*;

public final class Mouse {
    private static final Deque<MouseEvent> events = new ArrayDeque<>();
    private static final boolean[] down = new boolean[GLFW_MOUSE_BUTTON_LAST + 1];
    private static MouseEvent current;
    private static boolean grabbed;
    private static boolean inside;
    private static boolean previousPositionValid;
    private static double x;
    private static double y;
    private static double dx;
    private static double dy;
    private static double wheelFraction;
    private static int wheel;

    private Mouse() {}

    static void onPosition(double nextX, double nextY) {
        if (grabbed && previousPositionValid) {
            dx += nextX - x;
            dy += y - nextY;
        }
        x = nextX;
        y = nextY;
        previousPositionValid = true;
        if (!grabbed) {
            if (!events.isEmpty() && events.peekLast().motion) {
                events.removeLast();
            }
            events.add(new MouseEvent(-1, false, 0, true));
        }
    }

    static void onEnter(boolean entered) { inside = entered; }

    static void onButton(int button, int action) {
        if (button >= 0 && button < down.length) {
            events.add(new MouseEvent(button, action == GLFW_PRESS, 0, false));
        }
    }

    static void onScroll(double steps) {
        wheelFraction += steps * 120;
        int delta = (int) wheelFraction;
        wheelFraction -= delta;
        if (delta != 0) {
            wheel += delta;
            events.add(new MouseEvent(-1, false, delta, false));
        }
    }

    static void reset() {
        events.clear();
        Arrays.fill(down, false);
        previousPositionValid = false;
        dx = 0;
        dy = 0;
        wheel = 0;
        wheelFraction = 0;
    }

    public static void setGrabbed(boolean value) {
        if (grabbed != value && isCreated()) {
            grabbed = value;
            glfwSetInputMode(GameWindow.handle(), GLFW_CURSOR, value ? GLFW_CURSOR_DISABLED : GLFW_CURSOR_NORMAL);
            reset();
        }
    }

    public static void setCursorPosition(int pixelX, int pixelY) {
        if (isCreated()) {
            glfwSetCursorPos(GameWindow.handle(),
                (double) pixelX * GameWindow.getWidth() / GameWindow.getFramebufferWidth(),
                GameWindow.getHeight() - (double) pixelY * GameWindow.getHeight() / GameWindow.getFramebufferHeight());
        }
    }

    public static boolean isCreated() { return GameWindow.isCreated(); }
    public static boolean isInsideWindow() { return grabbed || inside; }
    public static double windowX() { return x; }
    public static double windowY() { return y; }
    public static double eventWindowX() { return current == null ? x : current.windowX; }
    public static double eventWindowY() { return current == null ? y : current.windowY; }
    public static boolean isButtonDown(int button) { return button >= 0 && button < down.length && down[button]; }
    /** A frame can be drawn after GLFW reports a release but before the next input tick consumes it. */
    public static boolean hasPendingRelease(int button) {
        for (MouseEvent event : events) {
            if (event.button == button && !event.down) return true;
        }
        return false;
    }
    public static int getX() { return (int) (x * GameWindow.getFramebufferWidth() / GameWindow.getWidth()); }
    public static int getY() { return GameWindow.getFramebufferHeight() - 1 - (int) (y * GameWindow.getFramebufferHeight() / GameWindow.getHeight()); }
    public static int getDX() { int delta = (int) dx; dx -= delta; return delta; }
    public static int getDY() { int delta = (int) dy; dy -= delta; return delta; }
    public static int getDWheel() { int delta = wheel; wheel = 0; return delta; }
    public static int getEventButton() { return current == null ? -1 : current.button; }
    public static boolean getEventButtonState() { return current != null && current.down; }
    public static int getEventDWheel() { return current == null ? 0 : current.scroll; }
    public static int getEventX() { return current == null ? getX() : current.x; }
    public static int getEventY() { return current == null ? getY() : current.y; }

    public static boolean next() {
        current = events.poll();
        if (current == null) {
            return false;
        }
        if (current.button >= 0) {
            down[current.button] = current.down;
        }
        return true;
    }

    private static final class MouseEvent {
        private final int button;
        private final boolean down;
        private final int scroll;
        private final boolean motion;
        private final double windowX = Mouse.x;
        private final double windowY = Mouse.y;
        private final int x = getX();
        private final int y = getY();

        private MouseEvent(int button, boolean down, int scroll, boolean motion) {
            this.button = button;
            this.down = down;
            this.scroll = scroll;
            this.motion = motion;
        }
    }
}
