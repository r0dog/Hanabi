package cn.hanabi.ui;

import cn.hanabi.platform.Mouse;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.GuiScreenDemo;
import net.minecraft.client.gui.GuiWinGame;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.achievement.GuiAchievements;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * The liquid glass look for the game's own screens. The screens keep their layout; what they are
 * built from changes: the background, buttons, sliders, text boxes, lists, tooltips and the font.
 * The game's widget classes ask here first and draw their old look only when on() is false.
 *
 * A screen is skinned between enter() and exit(), which wrap everything the game calls on it:
 * layout, input, ticking and drawing. Text measured in one of those is then drawn with the same
 * metrics in another. Screens built around a texture (inventories, the book, the sign, the
 * achievement map) and the chat line stay as they are.
 */
public final class GlassSkin {
    private GlassSkin() {}

    /** Text size, in GUI units, that stands in for the 9-unit bitmap font. */
    private static final float SIZE = 8.5f;
    private static final Map<Object, Animation> MOTION = new WeakHashMap<>(), VALUES = new WeakHashMap<>();
    private static final Map<Object, GlassTouch> TOUCH = new WeakHashMap<>();
    /** The glass of the button drawn last, for the label or icon that follows it. */
    private static GlassTouch onGlass;
    private static GuiScreen scope;
    private static boolean pending, inCard;
    private static float scale = 1, pointerX, pointerY;
    private static int framebufferHeight;

    public static boolean active() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.getHanabi() != null && mc.getHanabi().clickGui().glass();
    }

    private static boolean skins(GuiScreen screen) {
        if (screen == null || !active()) return false;
        if (screen instanceof GuiContainer || screen instanceof GuiChat || screen instanceof GuiAchievements
                || screen instanceof GuiScreenBook || screen instanceof GuiEditSign || screen instanceof GuiWinGame
                || screen instanceof GuiScreenDemo || screen instanceof GuiMainMenu || screen instanceof GuiIngameMenu) return false;
        // The client's own screens draw themselves.
        return !screen.getClass().getName().startsWith("cn.hanabi.");
    }

    /** Starts a call into a screen. Returns what to hand back to exit(). */
    public static GuiScreen enter(GuiScreen screen) {
        GuiScreen before = scope;
        scope = skins(screen) ? screen : null;
        return before;
    }

    /** Starts drawing a screen's frame. Returns what to hand back to exit(). */
    public static GuiScreen enterFrame(GuiScreen screen) {
        GuiScreen before = enter(screen);
        if (scope != null) measure(Minecraft.getMinecraft());
        return before;
    }

    public static void exit(GuiScreen before) {
        scope = before;
        inCard = false;
    }

    public static boolean on() {
        return scope != null;
    }

    private static void measure(Minecraft mc) {
        scale = new ScaledResolution(mc).getScaleFactor();
        pointerX = Mouse.getX() / scale;
        pointerY = (mc.displayHeight - 1 - Mouse.getY()) / scale;
        framebufferHeight = mc.displayHeight;
        pending = true;
    }

    /** The snapshot behind the glass is taken when the first panel of a frame needs it. */
    private static void ready() {
        if (pending) {
            pending = false;
            LiquidGlass.capture();
        }
        LiquidGlass.space(scale, pointerX, pointerY);
    }

    private static float ease(Object key, float target) {
        Minecraft mc = Minecraft.getMinecraft();
        return MOTION.computeIfAbsent(key, k -> new Animation(target)).toward(mc, target, 24);
    }

    /**
     * For the client's own screens that lay out a single sheet: the menu background and one frosted card
     * on it. The screen is width x height in the caller's units, whatever transform it has set up.
     */
    static void sheet(Minecraft mc, int width, int height, int x, int y, int w, int h) {
        if (mc.theWorld == null) GlassBackground.draw(mc, width, height);
        else Gui.drawRect(0, 0, width, height, 0x59090b10);
        scale = mc.displayWidth / (float) width;
        pointerX = Mouse.getX() / scale;
        pointerY = (mc.displayHeight - 1 - Mouse.getY()) / scale;
        pending = true;
        ready();
        LiquidGlass.card(x, y, w, h, 20, 1, .62f, 3.5f / scale, .08f);
    }

    // ---------- background ----------

    /** Draws what lies behind a screen. False when the screen is not skinned. */
    public static boolean backdrop(GuiScreen screen) {
        if (scope == null) return false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null) Gui.drawRect(0, 0, screen.width, screen.height, 0x80090b10);
        else GlassBackground.draw(mc, screen.width, screen.height);
        GlStateManager.enableBlend();
        GlStateManager.color(1, 1, 1, 1);
        pending = true;
        return true;
    }

    /** The world loading screen, which the game draws outside any screen. */
    public static boolean loading(Minecraft mc, int width, int height, String title, String message, int progress) {
        if (!active() || !Glass.ready(mc)) return false;
        GlassBackground.draw(mc, width, height);
        float cx = width * .5f, cy = height * .5f;
        Glass.centered(mc, title, cx, cy - 14, 11, Glass.INK, Glass.MEDIUM);
        Glass.centered(mc, message, cx, cy + 2, SIZE, Glass.MUTED, Glass.REGULAR);
        if (progress >= 0) {
            Glass.fill(cx - 60, cy + 17, 120, 2, 1, Glass.white(.16f));
            Glass.fill(cx - 60, cy + 17, 120 * Math.min(100, progress) / 100f, 2, 1, Glass.INK);
        }
        return true;
    }

    // ---------- controls ----------

    /**
     * A button's body. Standing alone it is a clear lens; inside a list card it is a flat fill.
     * A track is the body of a slider: it does not light up, its filled part shows the value.
     */
    public static void button(Object key, int x, int y, int w, int h, boolean hovered, boolean enabled, boolean track) {
        boolean lit = hovered && enabled;
        float radius = Math.min(h, 20) * .5f;
        onGlass = null;
        if (inCard) {
            float glow = ease(key, lit ? (track ? .45f : 1) : 0);
            Glass.fill(x, y, w, h, radius, Glass.white((enabled ? .085f : .04f) + .07f * glow));
        } else {
            ready();
            // a button swells under the pointer and grows when pressed; a slider's body holds still under its handle
            GlassTouch touch = TOUCH.computeIfAbsent(key, k -> new GlassTouch()).at(x, y, w, h, lit && !track, !track);
            touch.lens(radius, enabled ? 1 : .45f, 0, track ? .4f : .3f);
            if (!track) onGlass = touch;
        }
    }

    public static void label(String text, int x, int y, int w, int h, boolean enabled) {
        Minecraft mc = Minecraft.getMinecraft();
        GlassTouch touch = onGlass;
        onGlass = null;
        if (text == null || text.isEmpty()) return;
        text = Glass.fit(mc, text, SIZE, Glass.REGULAR, w - 6);
        // the label rides on the glass
        if (touch != null) touch.push();
        Glass.centered(mc, text, x + w * .5f, y + h * .5f, SIZE, enabled ? Glass.INK : Glass.FAINT, Glass.REGULAR);
        if (touch != null) touch.pop();
    }

    /** The filled part of a slider, from the left end to the value (0..1). */
    public static void sliderFill(Object key, int x, int y, int w, int h, float value) {
        float target = Math.max(0, Math.min(1, value));
        // the fill glides to a new value instead of jumping
        value = VALUES.computeIfAbsent(key, k -> new Animation(target)).toward(Minecraft.getMinecraft(), target, 26);
        Glass.fill(x + 1, y + 1, h - 2 + (w - h) * value, h - 2, (h - 2) * .5f, Glass.white(.17f));
    }

    /** A square button that carries one of Glass's icons. */
    public static void iconButton(Object key, int x, int y, int w, int h, boolean hovered, boolean enabled, int icon) {
        button(key, x, y, w, h, hovered, enabled, false);
        GlassTouch touch = onGlass;
        onGlass = null;
        float size = Math.min(w, h) * .56f;
        if (touch != null) touch.push();
        Glass.icon(Minecraft.getMinecraft(), icon, x + (w - size) * .5f, y + (h - size) * .5f, size,
                enabled ? ControlStyle.mix(Glass.MUTED, Glass.INK, ease(key, hovered ? 1 : 0)) : Glass.FAINT);
        if (touch != null) touch.pop();
    }

    public static int lockIcon(boolean locked) {
        return locked ? Glass.LOCK : Glass.UNLOCK;
    }

    public static int globeIcon() {
        return Glass.GLOBE;
    }

    public static void field(Object key, int x, int y, int w, int h, boolean focused) {
        float focus = VALUES.computeIfAbsent(key, k -> new Animation(focused ? 1 : 0)).toward(Minecraft.getMinecraft(), focused ? 1 : 0, 30);
        UiShape.box(x, y, w, h, Math.min(6, h * .3f), 0x6b000000, Glass.white(.15f + .3f * focus), hairline());
    }

    public static void tooltip(int x, int y, int w, int h) {
        UiShape.box(x, y, w, h, 4, 0xf215171c, Glass.white(.13f), hairline());
    }

    private static float hairline() {
        return Math.max(.5f, 1.2f / scale);
    }

    // ---------- lists ----------

    /** The frosted card behind a scrolling list. Rows drawn until endCard() are clipped to it. */
    public static void beginCard(int x, int y, int w, int h, int clipLeft, int clipRight) {
        ready();
        LiquidGlass.card(x, y, w, h, 10, 1, .62f, 3.5f / scale, .08f);
        int l = (int) Math.floor(clipLeft * scale), r = (int) Math.ceil(clipRight * scale);
        int t = framebufferHeight - (int) Math.floor((y + 2) * scale), b = framebufferHeight - (int) Math.ceil((y + h - 2) * scale);
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(l, b, Math.max(0, r - l), Math.max(0, t - b));
        inCard = true;
    }

    public static void endCard() {
        GL11.glPopAttrib();
        inCard = false;
    }

    public static void selected(int x, int y, int w, int h) {
        Glass.fill(x, y, w, h, 6, Glass.white(.12f));
    }

    public static void thumb(int x, int y, int h) {
        Glass.fill(x + 1.5f, y + 2, 3, h - 4, 1.5f, Glass.white(.22f));
    }

    // ---------- text ----------

    /**
     * True when the given renderer draws and measures this text in the interface font right now.
     * Text in a script the interface font lacks keeps the game's own font, metrics included.
     */
    public static boolean text(FontRenderer renderer, String text) {
        if (scope == null) return false;
        Minecraft mc = Minecraft.getMinecraft();
        return renderer == mc.fontRendererObj && Glass.ready(mc) && (text == null || Glass.covers(mc, text));
    }

    /** A screen's heading: text centred near the top edge. True when drawn here. */
    public static boolean title(FontRenderer renderer, String text, int x, int y, int color) {
        if (y > 22 || (color & 0xffffff) != 0xffffff || text == null || text.indexOf('\u00a7') >= 0 || !text(renderer, text)) return false;
        Glass.centered(Minecraft.getMinecraft(), text, x, y + 3.5f, 11.5f, Glass.INK, Glass.MEDIUM);
        return true;
    }

    /**
     * The English text for a translation key while a skinned screen is being laid out or drawn, so that
     * labels the game builds from chat components match the rest of the interface. Null otherwise.
     */
    private static boolean speaking;

    /** Looks game text up in English outside a skinned screen, for the HUD's own pieces. */
    public static String inEnglish(java.util.function.Supplier<String> lookup) {
        boolean before = speaking;
        speaking = true;
        try {
            return lookup.get();
        } finally {
            speaking = before;
        }
    }

    public static String english(String key) {
        if ((scope == null && !speaking) || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return null;
        Object value = net.minecraft.client.resources.I18n.getEnglishProperties().get(key);
        return value instanceof String ? (String) value : null;
    }

    /** Draws at the bitmap font's position (y is the top of the capitals) and returns the right edge. */
    public static int draw(String text, float x, float y, int color) {
        if (text == null || text.isEmpty()) return (int) x;
        if ((color & 0xfc000000) == 0) color |= 0xff000000;
        return (int) Math.ceil(Glass.text(Minecraft.getMinecraft(), text, x, y + 3.5f, SIZE, color, Glass.REGULAR));
    }

    public static int width(String text) {
        if (text == null || text.isEmpty()) return 0;
        return (int) Math.ceil(Glass.width(Minecraft.getMinecraft(), text, SIZE, Glass.REGULAR));
    }

    public static String trim(String text, int width, boolean fromEnd) {
        if (text == null || text.isEmpty() || width <= 0) return "";
        return Glass.trim(Minecraft.getMinecraft(), text, SIZE, width, fromEnd);
    }

    public static String wrap(String text, int width) {
        if (text == null || text.isEmpty()) return "";
        return Glass.lines(Minecraft.getMinecraft(), text, SIZE, Math.max(1, width));
    }
}
