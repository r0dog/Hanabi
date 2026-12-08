package cn.hanabi.ui;

import cn.hanabi.Hanabi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;

/**
 * The main menu: four actions down the left and the signed-in account at the top right. The first time
 * it is shown after launch it opens from the startup screen: the black lifts off the lake while the
 * mark fades, one firework goes up, and the heading, the actions and the account come in one after another.
 */
public final class GlassMainMenu extends GlassMenuPage {
    private static final String[] LABELS = {"Singleplayer", "Multiplayer", "Options", "Quit"};
    private static final String[] DEMO = {"Play Demo World", "Reset Demo World", "Options", "Quit"};
    private static final int[] ICONS = {Glass.PERSON, Glass.GLOBE, Glass.SLIDERS, Glass.POWER};
    private final GuiMainMenu menu;

    public GlassMainMenu(Minecraft mc, GuiMainMenu menu) {
        super(mc);
        this.menu = menu;
        host = menu;
    }

    public static boolean active(Minecraft mc) {
        return mc.getHanabi() != null && mc.getHanabi().clickGui().glass();
    }

    /** Seconds into the opening; negative once it has played. */
    private static float intro;
    private static long introClock;
    private static boolean introShell;
    private static final float HOLD = .25f, LIFT = 1, ENTER = .55f, STAGGER = .07f, RISE = .45f, END = 1.6f;

    public void draw() {
        if (intro >= 0) {
            long now = System.nanoTime();
            // a slow frame right after loading must not swallow the opening
            if (introClock != 0) intro += Math.min(1 / 30f, (now - introClock) * 1e-9f);
            introClock = now;
            if (intro > END) intro = -1;
            else if (intro > .3f && !introShell) {
                introShell = true;
                LakeScene.poke(.66f, .3f);
            }
        }
        frame();
        if (intro >= 0) veil();
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    @Override
    float appear(int part) {
        if (intro < 0) return 1;
        float t = Math.max(0, Math.min(1, (intro - ENTER - (part + 1) * STAGGER) / RISE));
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    /** What is left of the startup screen: its black, lifting, and its mark, fading as it grows a little. */
    private void veil() {
        float lift = smooth((intro - HOLD) / LIFT), fade = smooth((intro - HOLD) / (LIFT * .5f));
        if (lift >= 1) return;
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        float pixel = 1f / new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
        net.minecraft.client.renderer.GlStateManager.scale(pixel, pixel, 1);
        net.minecraft.client.gui.Gui.drawRect(0, 0, mc.displayWidth, mc.displayHeight, Math.round(255 * (1 - lift)) << 24);
        StartupScreen.mark(mc, mc.displayWidth, mc.displayHeight, 1 - fade, 1 + .06f * fade);
        net.minecraft.client.renderer.GlStateManager.popMatrix();
    }
    public void mouse(int button) { click(button); }
    public void letGo(int button) { release(button); }
    public void typed(char ch, int code) { key(ch, code); }

    @Override int count() { return LABELS.length; }
    @Override String label(int index) { return (mc.isDemo() ? DEMO : LABELS)[index]; }
    @Override int icon(int index) { return ICONS[index]; }

    @Override
    void run(int index) {
        boolean demo = mc.isDemo();
        menu.run(new int[]{demo ? 11 : 1, demo ? 12 : 2, 0, 4}[index]);
    }

    @Override
    void paint() {
        float top = top(), head = appear(-1), rise = (1 - head) * 10;
        float end = Glass.text(mc, Hanabi.NAME, X + 22, top + 20.4f + rise, 34, Glass.alpha(Glass.INK, head), Glass.BOLD);
        Glass.text(mc, Hanabi.VERSION, end + 10, top + 28.1f + rise, 13, Glass.alpha(Glass.MUTED, head), Glass.REGULAR);
        column(top + 66.8f);
        String name = mc.getSession().getUsername();
        float w = 9 + 26 + 10 + Glass.width(mc, name, 14, Glass.REGULAR) + 19, ax = Glass.W - 36 - w, in = appear(count());
        GlassTouch account = touch("account", ax, 32, w, 44, hot(ax, 32, w, 44));
        account.lens(22, in, 0, .3f);
        account.push();
        GlassFace.draw(mc, ax + 9, 32 + 9, 26, 8, in);
        Glass.text(mc, name, ax + 45, 54, 14, Glass.alpha(Glass.INK, in), Glass.REGULAR);
        account.pop();
        tap(ax, 32, w, 44, () -> menu.run(HanabiMainMenu.ACCOUNTS));
    }
}
