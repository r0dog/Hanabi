package cn.hanabi.font.harfbuzz;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.Weigher;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResource;
import org.apache.commons.io.IOUtils;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL;
import org.lwjgl.util.harfbuzz.hb_feature_t;
import static org.lwjgl.util.harfbuzz.HarfBuzz.*;

/** A resource generation owns its faces, native features, shaped strings and graphics objects. */
final class VectorFont implements AutoCloseable {
    private final List<FontFace> faces = new ArrayList<>();
    private final Cache<String, TextLayout> layouts = CacheBuilder.newBuilder().maximumWeight(65536)
            .weigher((Weigher<String, TextLayout>)(text, layout) -> 8 + text.length() + layout.glyphs.size()).build();
    private hb_feature_t.Buffer features;
    private GlyphPainter painter;
    private long language;
    private String locale;
    private Locale breakLocale = Locale.ROOT;
    private boolean rtl;
    private float size;

    private VectorFont() {}

    public static VectorFont load(IResourceManager resources, ResourceLocation configuration) throws IOException {
        Properties config = new Properties();
        List<IResource> layers = resources.getAllResources(configuration);
        try {
            for (IResource layer : layers) config.load(layer.getInputStream());
        } finally {
            for (IResource layer : layers) IOUtils.closeQuietly(layer.getInputStream());
        }
        if (!Boolean.parseBoolean(config.getProperty("enabled", "true"))) return null;
        VectorFont font = new VectorFont();
        try {
            font.size = Float.parseFloat(config.getProperty("size", "9"));
            checkSize(font.size);
            for (String spec : config.getProperty("fonts", "").split(",", -1)) {
                if (spec.trim().isEmpty()) throw new IOException("Missing font resource in the fonts list");
                font.faces.add(FontFace.load(resources, spec.trim()));
            }
            String options = config.getProperty("features", "kern=1,liga=1").trim();
            if (!options.isEmpty()) {
                String[] tags = options.split(",", -1);
                font.features = hb_feature_t.calloc(tags.length);
                for (int i = 0; i < tags.length; i++) {
                    if (!hb_feature_from_string(tags[i].trim(), font.features.get(i)))
                        throw new IOException("Invalid OpenType feature " + tags[i]);
                }
            }
            String backend = config.getProperty("backend", "auto").trim();
            if (!backend.equals("auto") && !backend.equals("gpu") && !backend.equals("cpu"))
                throw new IOException("Unknown font backend " + backend);
            if (!backend.equals("cpu") && GL.getCapabilities().OpenGL33) {
                font.painter = new CurvePainter();
                try {
                    font.painter.init();
                } catch (RuntimeException | LinkageError failure) {
                    if (!backend.equals("auto")) throw failure;
                    font.painter.close();
                    font.painter = null;
                    LogManager.getLogger().warn("Cannot initialize GPU font renderer, trying CPU rasterization", failure);
                }
            } else if (backend.equals("gpu")) {
                throw new IOException("GPU font rendering requires OpenGL 3.3");
            }
            if (font.painter == null) {
                font.painter = new RasterPainter();
                font.painter.init();
            }
            LogManager.getLogger().info("HarfBuzz {}: {} font faces, {}, features {}", hb_version_string(),
                    font.faces.size(), font.painter.getClass().getSimpleName(), options);
            return font;
        } catch (IOException | RuntimeException | Error failure) {
            font.close();
            throw failure;
        }
    }

    static void checkSize(float size) {
        if (!(size > 0) || !Float.isFinite(size)) throw new IllegalArgumentException("Font size must be positive and finite");
    }

    public float size() { return size; }

    public void setLanguage(String code, boolean defaultRtl) {
        if (code == null) code = "und";
        if (!code.equals(locale) || defaultRtl != rtl) {
            locale = code;
            rtl = defaultRtl;
            String tag = code.replace('_', '-');
            language = hb_language_from_string(tag);
            breakLocale = Locale.forLanguageTag(tag);
            layouts.invalidateAll();
        }
    }

    private TextLayout layout(String text) {
        TextLayout cached = layouts.getIfPresent(text);
        if (cached != null) return cached;
        TextLayout result = new TextLayout(text, rtl, faces, features, language);
        layouts.put(text, result);
        return result;
    }

    float inkCenter(String text, float em) {
        checkSize(em);
        return text == null ? em / 2 : layout(text).inkCenter() * em;
    }

    public float width(String text, float em) {
        checkSize(em);
        return text == null ? 0 : layout(text).width * em;
    }

    public float draw(String text, float x, float y, float em, int argb, boolean shadow, int[] palette) {
        checkSize(em);
        if (text == null || text.isEmpty()) return x;
        TextLayout shaped = layout(text);
        painter.draw(shaped, x, y, em, argb, shadow, palette);
        return x + shaped.width * em;
    }

    void drawTinted(String text, float x, float y, float em, java.util.function.DoubleToIntFunction tint, boolean glow, int[] palette) {
        checkSize(em);
        if (text != null && !text.isEmpty()) painter.draw(layout(text), x, y, em, -1, false, palette, tint, glow);
    }

    int hit(String text, float x, float em, boolean caret) { return layout(text).hit(x / em, caret); }
    float caret(String text, int index, float em) { return em * layout(text).caret(index); }
    float[] selectionSpans(String text, int start, int end, float em) { return layout(text).selectionSpans(start, end, em); }

    /** True when every visible character has a glyph in one of the faces. Formatting codes are skipped. */
    boolean covers(String text) {
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            java.nio.IntBuffer id = stack.mallocInt(1);
            for (int i = 0; i < text.length();) {
                int cp = text.codePointAt(i), n = Character.charCount(cp);
                if (cp == 0xa7) {
                    i += 2;
                    continue;
                }
                if (cp > 0x24f && !Character.isWhitespace(cp)) {
                    boolean found = false;
                    for (FontFace face : faces) {
                        if (face.covers(text, i, i + n, id)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) return false;
                }
                i += n;
            }
        }
        return true;
    }

    String trim(String text, float pixels, float em, boolean reverse) {
        if (pixels <= 0 || text.isEmpty()) return "";
        TextLayout shaped = layout(text);
        if (shaped.width * em <= pixels) return text;
        int at = shaped.fit(pixels / em, reverse);
        String part = reverse ? text.substring(at) : text.substring(0, at);
        // Reshaping at a line break can remove a ligature or a kerning pair.
        while (!part.isEmpty() && width(part, em) > pixels) {
            TextLayout prefix = layout(part);
            part = reverse ? part.substring(prefix.firstEnd()) : part.substring(0, prefix.lastStart());
        }
        return part;
    }

    private int lineEnd(String text, float pixels, float em) {
        int newline = text.indexOf('\n');
        String line = newline < 0 ? text : text.substring(0, newline);
        int fitted = trim(line, pixels, em, false).length();
        if (fitted == line.length()) return fitted;
        if (fitted == 0 || layout(line.substring(0, fitted)).glyphs.isEmpty()) return layout(line).firstEnd();
        if (line.charAt(fitted) == ' ') return fitted;
        return layout(line).wordBoundary(fitted, breakLocale);
    }

    String wrap(String text, float pixels, float em) {
        StringBuilder wrapped = new StringBuilder();
        String remaining = text;
        while (!remaining.isEmpty()) {
            int end = lineEnd(remaining, pixels, em);
            String line = remaining.substring(0, end);
            wrapped.append(line);
            if (end == remaining.length()) break;
            char separator = remaining.charAt(end);
            if (separator == ' ' || separator == '\n') end++;
            wrapped.append('\n');
            remaining = TextLayout.activeFormatting(line) + remaining.substring(end);
        }
        return wrapped.toString();
    }

    @Override public void close() {
        if (painter != null) {
            painter.close();
            painter = null;
        }
        layouts.invalidateAll();
        if (features != null) {
            features.free();
            features = null;
        }
        for (FontFace face : faces) face.close();
        faces.clear();
    }
}
