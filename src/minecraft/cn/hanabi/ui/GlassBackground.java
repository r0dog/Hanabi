package cn.hanabi.ui;

import cn.hanabi.platform.Mouse;
import net.minecraft.client.Minecraft;

/** What the liquid glass screens stand on when no world is loaded: the live lake, or its still image. */
final class GlassBackground {
    private GlassBackground() {}

    static void draw(Minecraft mc, int width, int height) {
        LakeScene.pointer(Mouse.getX() / (float) mc.displayWidth, 1 - (Mouse.getY() + 1) / (float) mc.displayHeight);
        if (!LakeScene.draw()) HanabiUi.lake(mc, width, height);
    }

    /** A click that landed on no control, at the pointer of the current input event. */
    static void poke(Minecraft mc) {
        LakeScene.poke(Mouse.getEventX() / (float) mc.displayWidth, 1 - (Mouse.getEventY() + 1) / (float) mc.displayHeight);
    }
}
