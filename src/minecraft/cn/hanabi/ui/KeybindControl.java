package cn.hanabi.ui;

import cn.hanabi.module.KeybindSetting;
import net.minecraft.client.platform.Keyboard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

/** A screen has one capture target, shared by its module controls. */
final class KeybindControl {
    private KeybindSetting target;

    void listen(KeybindSetting setting) { target = setting; }
    void cancel() { target = null; }
    boolean listening() { return target != null; }

    void key(int key, Minecraft mc) {
        if (Keyboard.isRepeatEvent() || "NONE".equals(Keyboard.getKeyName(key))) return;
        if (key == 1) cancel();
        else assign(key == 14 || key == 211 ? Keyboard.KEY_NONE : key, mc);
    }

    void mouse(int button, Minecraft mc) { assign(button - 100, mc); }

    private void assign(int key, Minecraft mc) {
        target.set(key);
        mc.getHanabi().config().save();
        cancel();
    }

    void draw(Minecraft mc, ControlStyle style, KeybindSetting setting, int left, int fieldX,
              int y, int width, float hover) {
        boolean active = setting == target;
        String title = I18n.format(active ? "hanabi.keybind.hint" : "hanabi.setting." + setting.id);
        String value = active ? I18n.format("hanabi.keybind.listen") :
                setting.get() == Keyboard.KEY_NONE ? I18n.format("hanabi.keybind.none") : setting.keyName();
        style.fittedLabel(mc, title, left, y + 10, 10, fieldX - left - 4, -1);
        style.field(mc, fieldX, y, width, 20, hover, active ? 1 : 0);
        style.fittedLabel(mc, value, fieldX + 6, y + 10, 10, width - 12, -1);
    }
}
