package cn.hanabi.module;

import net.minecraft.client.platform.Keyboard;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class KeybindSetting extends Setting<Integer> {
    private static final int FIRST_MOUSE = -100;
    private static final int MOUSE_BUTTONS = 8;
    private static final List<String> KEY_NAMES;

    static {
        List<String> names = new ArrayList<>(Keyboard.keyNames());
        for (int i = 0; i < MOUSE_BUTTONS; i++) names.add(keyName(FIRST_MOUSE + i));
        KEY_NAMES = Collections.unmodifiableList(names);
    }

    public KeybindSetting(String id, int initial) {
        super(id, initial);
    }

    private static boolean isMouse(int key) {
        return key >= FIRST_MOUSE && key < FIRST_MOUSE + MOUSE_BUTTONS;
    }

    public static String keyName(int key) {
        return isMouse(key) ? "MOUSE" + (key - FIRST_MOUSE + 1) : Keyboard.getKeyName(key);
    }

    public static int keyByName(String name) {
        for (int i = 0; i < MOUSE_BUTTONS; i++) {
            int key = FIRST_MOUSE + i;
            if (keyName(key).equalsIgnoreCase(name)) return key;
        }
        return Keyboard.keyByName(name);
    }

    public static List<String> keyNames() { return KEY_NAMES; }

    public String keyName() { return keyName(get()); }

    public boolean matches(int key) {
        return key != Keyboard.KEY_NONE && key == get();
    }

    public void set(int key) {
        if (key == Keyboard.KEY_NONE || !"NONE".equals(keyName(key)))
            assign(key);
    }

    @Override
    protected void restore(JsonPrimitive data) {
        if (data.isString()) set(keyByName(data.getAsString()));
    }

    @Override
    protected JsonPrimitive json() {
        return new JsonPrimitive(keyName());
    }
}
