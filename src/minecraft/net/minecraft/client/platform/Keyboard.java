package net.minecraft.client.platform;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.glfw.GLFW.*;

public final class Keyboard {
    public static final int KEY_NONE = 0;
    private static final int[] keyCodes = new int[GLFW_KEY_LAST + 1];
    private static final String[] names = new String[256];
    private static final Map<String, Integer> codesByName = new LinkedHashMap<>();
    private static final boolean[] down = new boolean[256];
    private static final Deque<KeyEvent> events = new ArrayDeque<>();
    private static KeyEvent current;
    private static KeyEvent pendingCharacter;
    private static boolean repeatedText;
    private static boolean repeatEvents;

    static {
        Arrays.fill(names, "NONE");
        codesByName.put("NONE", KEY_NONE);
        row(GLFW_KEY_1, 2, "123456789");
        bind(GLFW_KEY_0, 11, "0");
        // GLFW's letter codes follow the alphabet. LWJGL 2 saved physical keys by row.
        letters("QWERTYUIOP", 16);
        letters("ASDFGHJKL", 30);
        letters("ZXCVBNM", 44);
        for (int i = 0; i < 10; i++) bind(GLFW_KEY_F1 + i, 59 + i, "F" + (i + 1));
        for (int i = 0; i < 3; i++) bind(GLFW_KEY_F13 + i, 100 + i, "F" + (i + 13));
        bind(GLFW_KEY_F11, 87, "F11"); bind(GLFW_KEY_F12, 88, "F12");
        bind(GLFW_KEY_ESCAPE, 1, "ESCAPE"); bind(GLFW_KEY_MINUS, 12, "MINUS");
        bind(GLFW_KEY_EQUAL, 13, "EQUALS"); bind(GLFW_KEY_BACKSPACE, 14, "BACK");
        bind(GLFW_KEY_TAB, 15, "TAB"); bind(GLFW_KEY_LEFT_BRACKET, 26, "LBRACKET");
        bind(GLFW_KEY_RIGHT_BRACKET, 27, "RBRACKET"); bind(GLFW_KEY_ENTER, 28, "RETURN");
        bind(GLFW_KEY_LEFT_CONTROL, 29, "LCONTROL"); bind(GLFW_KEY_RIGHT_CONTROL, 157, "RCONTROL");
        bind(GLFW_KEY_SEMICOLON, 39, "SEMICOLON"); bind(GLFW_KEY_APOSTROPHE, 40, "APOSTROPHE");
        bind(GLFW_KEY_GRAVE_ACCENT, 41, "GRAVE"); bind(GLFW_KEY_LEFT_SHIFT, 42, "LSHIFT");
        bind(GLFW_KEY_BACKSLASH, 43, "BACKSLASH"); bind(GLFW_KEY_COMMA, 51, "COMMA");
        bind(GLFW_KEY_PERIOD, 52, "PERIOD"); bind(GLFW_KEY_SLASH, 53, "SLASH");
        bind(GLFW_KEY_RIGHT_SHIFT, 54, "RSHIFT"); bind(GLFW_KEY_LEFT_ALT, 56, "LMENU");
        bind(GLFW_KEY_RIGHT_ALT, 184, "RMENU"); bind(GLFW_KEY_SPACE, 57, "SPACE");
        bind(GLFW_KEY_CAPS_LOCK, 58, "CAPITAL"); bind(GLFW_KEY_NUM_LOCK, 69, "NUMLOCK");
        bind(GLFW_KEY_SCROLL_LOCK, 70, "SCROLL"); bind(GLFW_KEY_KP_MULTIPLY, 55, "MULTIPLY");
        bind(GLFW_KEY_KP_ADD, 78, "ADD"); bind(GLFW_KEY_KP_SUBTRACT, 74, "SUBTRACT");
        bind(GLFW_KEY_KP_DIVIDE, 181, "DIVIDE"); bind(GLFW_KEY_KP_DECIMAL, 83, "DECIMAL");
        bind(GLFW_KEY_KP_ENTER, 156, "NUMPADENTER"); bind(GLFW_KEY_KP_EQUAL, 141, "NUMPADEQUALS");
        int[] numpad = {82,79,80,81,75,76,77,71,72,73};
        for (int i = 0; i < numpad.length; i++) bind(GLFW_KEY_KP_0 + i, numpad[i], "NUMPAD" + i);
        bind(GLFW_KEY_HOME, 199, "HOME"); bind(GLFW_KEY_UP, 200, "UP");
        bind(GLFW_KEY_PAGE_UP, 201, "PRIOR"); bind(GLFW_KEY_LEFT, 203, "LEFT");
        bind(GLFW_KEY_RIGHT, 205, "RIGHT"); bind(GLFW_KEY_END, 207, "END");
        bind(GLFW_KEY_DOWN, 208, "DOWN"); bind(GLFW_KEY_PAGE_DOWN, 209, "NEXT");
        bind(GLFW_KEY_INSERT, 210, "INSERT"); bind(GLFW_KEY_DELETE, 211, "DELETE");
        bind(GLFW_KEY_LEFT_SUPER, 219, "LMETA"); bind(GLFW_KEY_RIGHT_SUPER, 220, "RMETA");
        bind(GLFW_KEY_MENU, 221, "APPS"); bind(GLFW_KEY_PAUSE, 197, "PAUSE");
        bind(GLFW_KEY_PRINT_SCREEN, 183, "SYSRQ"); bind(GLFW_KEY_WORLD_2, 86, "OEM_102");
    }

    private Keyboard() {}

    private static void row(int firstGlfw, int firstLegacy, String labels) {
        for (int i = 0; i < labels.length(); i++) bind(firstGlfw + i, firstLegacy + i, String.valueOf(labels.charAt(i)));
    }

    private static void letters(String letters, int firstLegacy) {
        for (int i = 0; i < letters.length(); i++) {
            char key = letters.charAt(i);
            bind(GLFW_KEY_A + key - 'A', firstLegacy + i, String.valueOf(key));
        }
    }

    private static void bind(int glfw, int legacy, String name) {
        keyCodes[glfw] = legacy;
        names[legacy] = name;
        codesByName.put(name, legacy);
    }

    static void onKey(int key, int scancode, int action) {
        pendingCharacter = null;
        repeatedText = action == GLFW_REPEAT;
        int translated = key >= 0 && key < keyCodes.length ? keyCodes[key] : KEY_NONE;
        if (translated == KEY_NONE || (repeatedText && !repeatEvents)) {
            return;
        }
        KeyEvent event = new KeyEvent(translated, action != GLFW_RELEASE, repeatedText, '\0');
        events.add(event);
        if (event.down && (key == GLFW_KEY_SPACE || glfwGetKeyName(key, scancode) != null)) {
            pendingCharacter = event;
        }
    }

    static void onText(int codepoint) {
        if (repeatedText && !repeatEvents) {
            return;
        }
        if (pendingCharacter != null && codepoint >= 32 && codepoint < 127) {
            pendingCharacter.character = (char) codepoint;
            pendingCharacter = null;
            return;
        }
        for (char character : Character.toChars(codepoint)) {
            events.add(new KeyEvent(KEY_NONE, true, repeatedText, character));
        }
        pendingCharacter = null;
    }

    static void endPoll() {
        pendingCharacter = null;
        repeatedText = false;
    }

    static void reset() {
        events.clear();
        Arrays.fill(down, false);
        endPoll();
    }

    public static boolean next() {
        current = events.poll();
        if (current == null) {
            return false;
        }
        if (current.key != KEY_NONE) {
            down[current.key] = current.down;
        }
        return true;
    }

    public static void enableRepeatEvents(boolean enabled) { repeatEvents = enabled; }
    public static boolean isCreated() { return GameWindow.isCreated(); }
    public static boolean isKeyDown(int key) { return key > 0 && key < down.length && down[key]; }
    public static String getKeyName(int key) { return key >= 0 && key < names.length ? names[key] : "NONE"; }
    /** Returns -1 for an unknown name, keeping it distinct from an explicit unbind. */
    public static int keyByName(String name) {
        return codesByName.getOrDefault(name.toUpperCase(Locale.ROOT), -1);
    }

    public static Set<String> keyNames() {
        return Collections.unmodifiableSet(codesByName.keySet());
    }
    public static boolean isRepeatEvent() { return current != null && current.repeated; }
    public static int getEventKey() { return current == null ? KEY_NONE : current.key; }
    public static char getEventCharacter() { return current == null ? '\0' : current.character; }
    public static boolean getEventKeyState() { return current != null && current.down; }

    private static final class KeyEvent {
        private final int key;
        private final boolean down;
        private final boolean repeated;
        private char character;

        private KeyEvent(int key, boolean down, boolean repeated, char character) {
            this.key = key;
            this.down = down;
            this.repeated = repeated;
            this.character = character;
        }
    }
}
