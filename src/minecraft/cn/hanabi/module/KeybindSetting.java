package cn.hanabi.module;

import net.minecraft.client.platform.Keyboard;
import com.google.gson.JsonPrimitive;

public final class KeybindSetting extends Setting<Integer> {
    KeybindSetting(int initial) {
        super("keybind", initial);
    }

    public boolean matches(int key) {
        return key != Keyboard.KEY_NONE && key == get();
    }

    public void set(int key) {
        if (key == Keyboard.KEY_NONE || !"NONE".equals(Keyboard.getKeyName(key)))
            assign(key);
    }

    @Override
    protected void restore(JsonPrimitive data) {
        if (data.isString()) set(Keyboard.keyByName(data.getAsString()));
    }

    @Override
    protected JsonPrimitive json() {
        return new JsonPrimitive(Keyboard.getKeyName(get()));
    }
}
