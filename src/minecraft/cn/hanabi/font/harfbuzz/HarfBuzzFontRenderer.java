package cn.hanabi.font.harfbuzz;

import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.client.resources.Language;
import org.apache.logging.log4j.LogManager;

/** Client-thread API for custom text. One handle remains valid across resource reloads. */
public final class HarfBuzzFontRenderer implements IResourceManagerReloadListener, AutoCloseable {
    private final Minecraft client;
    private final net.minecraft.util.ResourceLocation configuration;
    private final int[] palette = new int[32];
    private IResourceManager resources;
    private VectorFont current;
    private boolean requested;

    public HarfBuzzFontRenderer(Minecraft client) {
        this(client, new net.minecraft.util.ResourceLocation("font/harfbuzz.properties"));
    }

    public HarfBuzzFontRenderer(Minecraft client, net.minecraft.util.ResourceLocation configuration) {
        this.client = client;
        this.configuration = configuration;
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        resources = manager;
        if (requested) reload();
    }

    private void reload() {
        VectorFont next = null;
        try {
            next = VectorFont.load(resources, configuration);
            if (next != null) {
                Language language = client.getLanguageManager().getCurrentLanguage();
                if (language == null) next.setLanguage("und", false);
                else next.setLanguage(language.getLanguageCode(), language.isBidirectional());
                updatePalette(client.gameSettings.anaglyph);
            }
        } catch (IOException | RuntimeException | LinkageError failure) {
            if (next != null) next.close();
            LogManager.getLogger().warn("Could not load HarfBuzz fonts; keeping the previous generation", failure);
            return;
        }
        VectorFont previous = current;
        current = next;
        if (previous != null) previous.close();
    }

    /** Loads fonts on first use. False when disabled or when the initial load failed. */
    public boolean isAvailable() {
        if (!client.isCallingFromMinecraftThread()) throw new IllegalStateException("Use fonts on the client thread");
        if (!requested && resources != null) {
            requested = true;
            reload();
        }
        return current != null;
    }

    private VectorFont font() {
        if (!isAvailable()) throw new IllegalStateException("HarfBuzz fonts are unavailable");
        return current;
    }

    public float getDefaultSize() {
        return font().size();
    }

    /** Offset from drawString's y to the vertical center of the shaped text's ink. */
    public float getInkCenter(String text, float size) {
        return font().inkCenter(text, size);
    }

    public float getStringWidth(String text, float size) {
        return font().width(text, size);
    }

    /** Accepts ARGB and returns the right edge of the text in GUI coordinates. */
    public float drawString(String text, float x, float y, float size, int argb, boolean shadow) {
        return font().draw(text, x, y, size, argb, shadow, palette);
    }

    /** Colors span the shaped run. All glyphs and optional glow share the streaming draw batch. */
    public void drawTinted(String text, float x, float y, float size, java.util.function.DoubleToIntFunction tint, boolean glow) {
        font().drawTinted(text, x, y, size, tint, glow, palette);
    }

    /** Offsets refer to the original UTF-16 string, including formatting codes. */
    public float getCaretX(String text, int index, float size) {
        VectorFont.checkSize(size);
        return font().caret(text, index, size);
    }

    /** With nearestCaret false, returns the glyph's source index, or -1 outside the text. */
    public int getTextIndexAt(String text, float x, float size, boolean nearestCaret) {
        VectorFont.checkSize(size);
        return font().hit(text, x, size, nearestCaret);
    }

    /** Returns visual pairs of left/right coordinates for the logical selection. */
    public float[] getSelectionSpans(String text, int start, int end, float size) {
        VectorFont.checkSize(size);
        return font().selectionSpans(text, start, end, size);
    }

    /** True when the fonts have a glyph for every visible character of the text. */
    public boolean covers(String text) {
        return font().covers(text);
    }

    public String trimToWidth(String text, float width, float size, boolean fromEnd) {
        VectorFont.checkSize(size);
        return font().trim(text, width, size, fromEnd);
    }

    public String wrapToWidth(String text, float width, float size) {
        VectorFont.checkSize(size);
        return font().wrap(text, width, size);
    }

    private void updatePalette(boolean anaglyph) {
        for (int index = 0; index < palette.length; index++) {
            int bright = (index >> 3 & 1) * 85;
            int red = (index >> 2 & 1) * 170 + bright + (index == 6 ? 85 : 0);
            int green = (index >> 1 & 1) * 170 + bright;
            int blue = (index & 1) * 170 + bright;
            if (anaglyph) {
                int luminance = (red * 30 + green * 59 + blue * 11) / 100;
                green = (red * 30 + green * 70) / 100;
                blue = (red * 30 + blue * 70) / 100;
                red = luminance;
            }
            int rgb = red << 16 | green << 8 | blue;
            palette[index] = index < 16 ? rgb : (rgb & 0xfcfcfc) >> 2;
        }
    }

    @Override
    public void close() {
        if (current != null) current.close();
        current = null;
        resources = null;
    }
}
