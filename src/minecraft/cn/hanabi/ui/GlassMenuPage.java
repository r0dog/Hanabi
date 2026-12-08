package cn.hanabi.ui;

import net.minecraft.client.Minecraft;

/**
 * A menu that is one column of large actions down the left: the main menu and the pause menu.
 * The arrow keys pick an action and Enter runs it; the pointer takes over again as soon as it moves.
 */
abstract class GlassMenuPage extends GlassPage {
    static final float X = 72, WIDE = 270, TALL = 56, STEP = 66;
    private int focus = -1;
    private float pointerX = -1, pointerY = -1;

    GlassMenuPage(Minecraft mc) { super(mc); }

    abstract int count();
    abstract String label(int index);
    abstract int icon(int index);
    abstract void run(int index);

    /** Where the heading starts so that heading and actions sit a little above the middle. */
    final float top() {
        return Glass.H * .5f - .48f * (66.8f + count() * STEP - (STEP - TALL));
    }

    /** How far a part has come in: 0 not there yet, 1 in place. -1 is the heading, count() what follows the actions. */
    float appear(int part) { return 1; }

    /** Draws the actions with the first one's top at y. */
    final void column(float y) {
        if (Math.abs(Glass.mx - pointerX) + Math.abs(Glass.my - pointerY) > .5f) {
            if (pointerX >= 0) focus = -1;
            pointerX = Glass.mx;
            pointerY = Glass.my;
        }
        for (int i = 0; i < count(); i++) {
            float in = appear(i), iy = y + i * STEP, dy = iy + (1 - in) * 10;
            int index = i;
            boolean on = focus == i || (focus < 0 && hot(X, iy, WIDE, TALL));
            GlassTouch t = touch(i, X, dy, WIDE, TALL, on);
            // the keyboard's choice is lifted a little as well
            t.lens(TALL * .5f, in, ease("focus" + i, focus == i ? 1 : 0, 24), .3f);
            t.push();
            Glass.icon(mc, icon(i), X + 22, dy + 18, 20, Glass.alpha(ControlStyle.mix(Glass.MUTED, Glass.INK, ease("icon" + i, on ? 1 : 0, 24)), in));
            Glass.text(mc, label(i), X + 57, dy + TALL * .5f, 16, Glass.alpha(Glass.INK, in), Glass.REGULAR);
            t.pop();
            // clickable where it will rest, from the first frame
            tap(X, iy, WIDE, TALL, () -> run(index));
        }
    }

    @Override
    boolean key(char ch, int code) {
        int n = count();
        if (code == 208) focus = (focus + 1) % n;
        else if (code == 200) focus = (focus + n - 1) % n;
        else if ((code == 28 || code == 156) && focus >= 0 && focus < n) run(focus);
        else return false;
        return true;
    }
}
