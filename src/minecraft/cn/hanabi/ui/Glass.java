package cn.hanabi.ui;

import cn.hanabi.font.harfbuzz.HarfBuzzFontRenderer;
import cn.hanabi.platform.Mouse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Drawing kit shared by the liquid glass screens. Every screen lays out in the same design space:
 * a 1280 x 760 unit area always fits the window, so one unit is {@link #k} framebuffer pixels and
 * text sizes are in units. Text is English throughout; names that come from the game (worlds,
 * servers, players) are shown as they are.
 */
final class Glass {
    private Glass() {}

    static final int INK = 0xfff4f5f7, MUTED = 0xadf4f5f7, FAINT = 0x6bf4f5f7, ACCENT = 0xff9ac9ef, DARK = 0xff15171c;
    static final int GOOD = 0xff7fd6a0, WARN = 0xffe9c46a, BAD = 0xffff8f8f;
    static final int REGULAR = 0, MEDIUM = 1, BOLD = 2;
    static final int PERSON = 0, GLOBE = 1, SLIDERS = 2, POWER = 3, BACK = 4, PENCIL = 5, TRASH = 6, REFRESH = 7,
            SEARCH = 8, CHEVRON = 9, SWORDS = 10, BOLT = 11, EYE = 12, GHOST = 13, CHECK = 14, PLUS = 15,
            PLAY = 16, LOCK = 17, UNLOCK = 18, FOLDER = 19, COPY = 20, CHART = 21, TROPHY = 22, CLOSE = 23;
    private static final ResourceLocation ICONS = new ResourceLocation("hanabi:textures/ui/glass-icons.png");
    private static final int CELL = 96, CELLS = 24;
    private static final String[] FONT_FILES = {"glass", "glass-medium", "glass-bold"};
    private static HarfBuzzFontRenderer[] fonts;

    /** Framebuffer pixels per unit, the window in units, and the pointer in units. */
    static float k = 1, W = 1280, H = 760, mx, my;
    private static int framebufferHeight;

    static float scaleFor(Minecraft mc) {
        return Math.max(.7f, Math.min(2.6f, Math.min(mc.displayWidth / 1280f, mc.displayHeight / 760f)));
    }

    /** Enters design space on top of the GUI transform. Pair with end(). */
    static void begin(Minecraft mc) {
        measure(mc);
        mx = Mouse.getX() / k;
        my = (mc.displayHeight - 1 - Mouse.getY()) / k;
        float gui = k / new ScaledResolution(mc).getScaleFactor();
        GlStateManager.pushMatrix();
        GlStateManager.scale(gui, gui, 1);
        LiquidGlass.space(k, mx, my);
    }

    static void end() {
        GlStateManager.popMatrix();
    }

    /** Refreshes the window size and takes the pointer from the input event being handled. */
    static void event(Minecraft mc) {
        measure(mc);
        mx = Mouse.getEventX() / k;
        my = (mc.displayHeight - 1 - Mouse.getEventY()) / k;
    }

    private static void measure(Minecraft mc) {
        k = scaleFor(mc);
        W = mc.displayWidth / k;
        H = mc.displayHeight / k;
        framebufferHeight = mc.displayHeight;
    }

    static boolean over(float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------- text ----------

    private static HarfBuzzFontRenderer font(Minecraft mc, int weight, String text) {
        if (fonts == null) {
            fonts = new HarfBuzzFontRenderer[FONT_FILES.length];
            for (int i = 0; i < fonts.length; i++) {
                fonts[i] = new HarfBuzzFontRenderer(mc, new ResourceLocation("hanabi:font/" + FONT_FILES[i] + ".properties"));
                ((IReloadableResourceManager) mc.getResourceManager()).registerReloadListener(fonts[i]);
            }
        }
        // Only the regular weight carries the fallback faces for other scripts.
        if (weight != REGULAR && fonts[weight].isAvailable() && latin(text)) return fonts[weight];
        return fonts[REGULAR].isAvailable() ? fonts[REGULAR] : null;
    }

    /** The regular face, for the older widgets that draw their own text. */
    static HarfBuzzFontRenderer face(Minecraft mc) {
        font(mc, REGULAR, "");
        return fonts[REGULAR];
    }

    private static boolean latin(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x530 && !(c >= 0x2000 && c < 0x2200)) return false;
        }
        return true;
    }

    static float width(Minecraft mc, String text, float size, int weight) {
        HarfBuzzFontRenderer font = font(mc, weight, text);
        return font != null ? font.getStringWidth(text, size) : mc.fontRendererObj.getStringWidth(text) * size / 9f;
    }

    /** Draws with the text's cap height centred on cy and returns the right edge. */
    static float text(Minecraft mc, String text, float x, float cy, float size, int argb, int weight) {
        return text(mc, text, x, cy, size, argb, weight, false);
    }

    static float text(Minecraft mc, String text, float x, float cy, float size, int argb, int weight, boolean shadow) {
        if (text.isEmpty() || argb >>> 24 < 4) return x;
        HarfBuzzFontRenderer font = font(mc, weight, text);
        if (font != null) return font.drawString(text, x, cy - font.getInkCenter("H", size), size, argb, shadow);
        float s = size / 9f;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, cy - 4 * s, 0);
        GlStateManager.scale(s, s, 1);
        GlStateManager.enableBlend();
        int w = mc.fontRendererObj.drawString(text, 0, 0, argb, shadow);
        GlStateManager.popMatrix();
        return x + w * s;
    }

    static void right(Minecraft mc, String text, float rightX, float cy, float size, int argb, int weight) {
        text(mc, text, rightX - width(mc, text, size, weight), cy, size, argb, weight);
    }

    static void centered(Minecraft mc, String text, float centerX, float cy, float size, int argb, int weight) {
        text(mc, text, centerX - width(mc, text, size, weight) * .5f, cy, size, argb, weight);
    }

    /** Shortens with an ellipsis to fit. */
    static String fit(Minecraft mc, String text, float size, int weight, float maxWidth) {
        if (width(mc, text, size, weight) <= maxWidth) return text;
        float room = maxWidth - width(mc, "…", size, weight);
        if (room <= 0) return "";
        HarfBuzzFontRenderer font = font(mc, weight, text);
        String head = font != null ? font.trimToWidth(text, room, size, false)
                : mc.fontRendererObj.trimStringToWidth(text, (int) (room * 9f / size));
        return head.trim() + "…";
    }

    /** True when the interface font is loaded; without it text falls back to the game's own font. */
    static boolean ready(Minecraft mc) {
        return font(mc, REGULAR, "") != null;
    }

    /** True when the interface font can show the whole text; other scripts stay in the game's own font. */
    static boolean covers(Minecraft mc, String text) {
        HarfBuzzFontRenderer font = font(mc, REGULAR, text);
        return font != null && font.covers(text);
    }

    /** Keeps what fits from the start, or from the end, without adding an ellipsis. */
    static String trim(Minecraft mc, String text, float size, float maxWidth, boolean fromEnd) {
        HarfBuzzFontRenderer font = font(mc, REGULAR, text);
        return font != null ? font.trimToWidth(text, maxWidth, size, fromEnd) : text;
    }

    /** Breaks into lines separated by line feeds, carrying formatting codes over each break. */
    static String lines(Minecraft mc, String text, float size, float maxWidth) {
        HarfBuzzFontRenderer font = font(mc, REGULAR, text);
        return font != null ? font.wrapToWidth(text, maxWidth, size) : text;
    }

    /** Breaks at a space into at most two lines; the second is shortened if it still does not fit. */
    static String[] wrap(Minecraft mc, String text, float size, int weight, float maxWidth) {
        if (width(mc, text, size, weight) <= maxWidth) return new String[]{text};
        int cut = -1;
        for (int i = text.indexOf(' '); i > 0; i = text.indexOf(' ', i + 1)) {
            if (width(mc, text.substring(0, i), size, weight) > maxWidth) break;
            cut = i;
        }
        if (cut < 0) return new String[]{fit(mc, text, size, weight, maxWidth)};
        return new String[]{text.substring(0, cut), fit(mc, text.substring(cut + 1), size, weight, maxWidth)};
    }

    // ---------- labels ----------

    private static java.util.Properties english;

    /** The English label for a client key, whatever language the game is set to. */
    static String en(String key) {
        if (english == null) {
            english = new java.util.Properties();
            try (java.io.InputStream in = Glass.class.getResourceAsStream("/assets/hanabi/lang/en_US.lang")) {
                if (in != null) english.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                org.apache.logging.log4j.LogManager.getLogger("Hanabi").warn("Could not read English labels", e);
            }
        }
        String value = english.getProperty(key);
        return value != null ? value : net.minecraft.client.resources.I18n.format(key);
    }

    static boolean hasLabel(String key) {
        en(key);
        return english.containsKey(key);
    }

    static String moduleName(cn.hanabi.module.ClientModule module) {
        return en("hanabi.module." + module.id);
    }

    static String choice(cn.hanabi.module.Setting.Mode setting, String id) {
        String key = setting.choiceKey(id);
        return hasLabel(key) ? en(key) : id;
    }

    static String keyName(cn.hanabi.module.KeybindSetting key) {
        return key.get() == cn.hanabi.platform.Keyboard.KEY_NONE ? "None" : key.keyName();
    }

    // ---------- shapes ----------

    static int alpha(int argb, float opacity) {
        return (argb & 0xffffff) | Math.round((argb >>> 24) * Math.max(0, Math.min(1, opacity))) << 24;
    }

    static int white(float opacity) {
        return alpha(-1, opacity);
    }

    static void fill(float x, float y, float w, float h, float radius, int argb) {
        if (argb >>> 24 != 0) UiShape.box(x, y, w, h, radius, argb, 0, 0);
    }

    static void ring(float x, float y, float w, float h, float radius, int argb, float stroke) {
        if (argb >>> 24 != 0) UiShape.box(x, y, w, h, radius, 0, argb, stroke);
    }

    static void icon(Minecraft mc, int index, float x, float y, float size, int argb) {
        icon(mc, index, x, y, size, argb, 0);
    }

    static void icon(Minecraft mc, int index, float x, float y, float size, int argb, float degrees) {
        if (argb >>> 24 < 4) return;
        mc.getTextureManager().bindTexture(ICONS);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 771);
        GlStateManager.color((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x + size * .5f, y + size * .5f, 0);
        if (degrees != 0) GlStateManager.rotate(degrees, 0, 0, 1);
        GlStateManager.scale(size / CELL, size / CELL, 1);
        Gui.drawModalRectWithCustomSizedTexture(-CELL / 2, -CELL / 2, index * CELL, 0, CELL, CELL, CELL * CELLS, CELL);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    /** Restricts drawing to a rectangle in units, inside any clip already active. Pair with unclip(). */
    static void clip(float x, float y, float w, float h) {
        int l = (int) Math.floor(x * k), r = (int) Math.ceil((x + w) * k);
        int t = framebufferHeight - (int) Math.floor(y * k), b = framebufferHeight - (int) Math.ceil((y + h) * k);
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) {
            int[] box = new int[4];
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
            l = Math.max(l, box[0]); b = Math.max(b, box[1]);
            r = Math.min(r, box[0] + box[2]); t = Math.min(t, box[1] + box[3]);
        }
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(l, b, Math.max(0, r - l), Math.max(0, t - b));
    }

    static void unclip() {
        GL11.glPopAttrib();
    }
}
