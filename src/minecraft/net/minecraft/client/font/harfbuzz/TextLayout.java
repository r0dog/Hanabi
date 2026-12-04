package net.minecraft.client.font.harfbuzz;

import com.ibm.icu.text.Bidi;
import com.ibm.icu.text.BidiRun;
import com.ibm.icu.text.BreakIterator;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.harfbuzz.*;

import static org.lwjgl.util.harfbuzz.HarfBuzz.*;

/** Positions and advances are in ems. Source offsets always refer to the formatted UTF-16 string. */
final class TextLayout {
    static final int DEFAULT_COLOR = 16, COLOR_MASK = 31, RANDOM = 32, BOLD = 64,
            STRIKE = 128, UNDERLINE = 256, ITALIC = 512;
    static final float BASELINE = .8f;
    static final float BOLD_SHIFT = 0.055f;
    private static final String FORMAT_CODES = "0123456789abcdefklmnor";

    static final class Glyph {
        final FontFace face;
        final int id, style;
        final float x, y, pen, advance;

        Glyph(FontFace face, int id, int style, float x, float y, float pen, float advance) {
            this.face = face;
            this.id = id;
            this.style = style;
            this.x = x;
            this.y = y;
            this.pen = pen;
            this.advance = advance;
        }
    }

    private static final class Cell {
        final int start, end, originalStart, originalEnd, style;
        final FontFace face;
        final int script;
        float leading, trailing;

        Cell(int start, int end, int originalStart, int originalEnd, int style, FontFace face, int script) {
            this.start = start;
            this.end = end;
            this.originalStart = originalStart;
            this.originalEnd = originalEnd;
            this.style = style;
            this.face = face;
            this.script = script;
        }
    }

    final List<Glyph> glyphs = new ArrayList<>();
    private final List<Cell> cells = new ArrayList<>();
    private final int sourceLength;
    private final String plainText;
    float width;
    private float inkCenter = Float.NaN;

    TextLayout(String source, boolean defaultRtl, List<FontFace> faces, hb_feature_t.Buffer features, long language) {
        sourceLength = source.length();
        StringBuilder plain = new StringBuilder(source.length());
        int[] original = new int[source.length()];
        int[] styles = new int[source.length()];
        int style = DEFAULT_COLOR;
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '§' && i + 1 < source.length()) {
                style = applyFormat(style, source.charAt(++i));
            } else {
                original[plain.length()] = i;
                styles[plain.length()] = style;
                plain.append(ch);
            }
        }
        plainText = plain.toString();
        if (plainText.isEmpty()) return;
        String text = plainText;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer gid = stack.mallocInt(1);
            BreakIterator graphemes = BreakIterator.getCharacterInstance(Locale.ROOT);
            graphemes.setText(text);
            long unicode = hb_unicode_funcs_get_default();
            for (int start = 0, end = graphemes.next(); end != BreakIterator.DONE; start = end, end = graphemes.next()) {
                int script = hb_unicode_script(unicode, text.codePointAt(start));
                FontFace face = faces.get(0);
                for (FontFace candidate : faces) {
                    if (candidate.covers(text, start, end, gid)) {
                        face = candidate;
                        break;
                    }
                }
                cells.add(new Cell(start, end, original[start], original[end - 1] + 1, styles[start], face, script));
            }
        }
        Bidi bidi = new Bidi(text, defaultRtl ? Bidi.DIRECTION_DEFAULT_RIGHT_TO_LEFT : Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT);
        ByteBuffer encoded = MemoryUtil.memUTF16(text, false);
        long buffer = hb_buffer_create();
        try {
            for (int i = 0; i < bidi.countRuns(); i++) {
                BidiRun run = bidi.getVisualRun(i);
                int first = cellAtOrAfter(run.getStart()), limit = cellAtOrAfter(run.getLimit());
                List<Integer> boundaries = new ArrayList<>();
                int script = HB_SCRIPT_COMMON;
                for (int c = first; c < limit; c++) {
                    Cell current = cells.get(c);
                    if (c == first || current.style != cells.get(c - 1).style || current.face != cells.get(c - 1).face
                            || (specific(script) && specific(current.script) && script != current.script)) {
                        boundaries.add(c);
                        script = current.script;
                    }
                    if (specific(current.script)) script = current.script;
                }
                boundaries.add(limit);
                boolean rtl = (run.getEmbeddingLevel() & 1) != 0;
                for (int j = 0; j + 1 < boundaries.size(); j++) {
                    int k = rtl ? boundaries.size() - 2 - j : j;
                    shape(encoded, boundaries.get(k), boundaries.get(k + 1), rtl, buffer, features, language);
                }
            }
        } finally {
            hb_buffer_destroy(buffer);
            MemoryUtil.memFree(encoded);
        }
    }

    private static int applyFormat(int style, char token) {
        int code = FORMAT_CODES.indexOf(Character.toLowerCase(token));
        if (code < 16) return code < 0 ? 15 : code;
        if (code == 21) return DEFAULT_COLOR;
        return style | RANDOM << (code - 16);
    }

    /** Recreate the style in effect at a wrap boundary for a separately drawn line. */
    static String activeFormatting(String line) {
        int style = DEFAULT_COLOR;
        for (int i = 0; i + 1 < line.length(); i++) {
            if (line.charAt(i) == '§') style = applyFormat(style, line.charAt(++i));
        }
        StringBuilder prefix = new StringBuilder();
        int color = style & COLOR_MASK;
        if (color != DEFAULT_COLOR) prefix.append('§').append(FORMAT_CODES.charAt(color));
        for (int i = 0; i < 5; i++) {
            if ((style & (RANDOM << i)) != 0) prefix.append('§').append(FORMAT_CODES.charAt(16 + i));
        }
        return prefix.toString();
    }

    private static boolean specific(int script) {
        return script != HB_SCRIPT_COMMON && script != HB_SCRIPT_INHERITED && script != HB_SCRIPT_UNKNOWN;
    }

    private int cellAtOrAfter(int plainOffset) {
        int lo = 0, hi = cells.size();
        while (lo < hi) {
            int m = (lo + hi) >>> 1;
            if (cells.get(m).start < plainOffset) lo = m + 1;
            else hi = m;
        }
        return lo;
    }

    private void shape(ByteBuffer text, int first, int limit, boolean rtl, long buffer, hb_feature_t.Buffer features, long language) {
        Cell run = cells.get(first);
        int end = cells.get(limit - 1).end;
        hb_buffer_clear_contents(buffer);
        // Supply surrounding text so joining forms survive colour/font changes.
        hb_buffer_add_utf16(buffer, text, run.start, end - run.start);
        hb_buffer_set_direction(buffer, rtl ? HB_DIRECTION_RTL : HB_DIRECTION_LTR);
        hb_buffer_set_language(buffer, language);
        hb_buffer_guess_segment_properties(buffer);
        hb_shape(run.face.font, buffer, features);
        hb_glyph_info_t.Buffer infos = hb_buffer_get_glyph_infos(buffer);
        hb_glyph_position_t.Buffer positions = hb_buffer_get_glyph_positions(buffer);
        if (infos == null || positions == null) return;
        int count = infos.remaining();
        int priorCluster = end;
        for (int i = 0; i < count;) {
            int next = i + 1;
            int cluster = infos.get(i).cluster();
            while (next < count && infos.get(next).cluster() == infos.get(i).cluster()) next++;
            int logicalEnd = rtl ? priorCluster : (next == count ? end : infos.get(next).cluster());
            float left = width;
            for (; i < next; i++) {
                hb_glyph_position_t pos = positions.get(i);
                float unit = 1f / run.face.units;
                float advance = pos.x_advance() * unit;
                if ((run.style & BOLD) != 0 && advance > 0) advance += BOLD_SHIFT;
                glyphs.add(new Glyph(run.face, infos.get(i).codepoint(), run.style, width + pos.x_offset() * unit,
                        -pos.y_offset() * unit, width, advance));
                width += advance;
            }
            // A ligature may contain several independently editable graphemes.
            int a = cellAtOrAfter(cluster), b = cellAtOrAfter(logicalEnd);
            for (int c = a; c < b; c++) {
                float step = (width - left) / (b - a);
                Cell cell = cells.get(c);
                cell.leading = rtl ? width - step * (c - a) : left + step * (c - a);
                cell.trailing = rtl ? width - step * (c - a + 1) : left + step * (c - a + 1);
            }
            priorCluster = cluster;
        }
    }

    /** Distance in ems from the painter's draw origin to the middle of the visible glyphs. */
    float inkCenter() {
        if (!Float.isNaN(inkCenter)) return inkCenter;
        float top = Float.POSITIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            hb_glyph_extents_t box = hb_glyph_extents_t.malloc(stack);
            for (Glyph glyph : glyphs) {
                if (hb_font_get_glyph_extents(glyph.face.font, glyph.id, box) && box.height() != 0) {
                    float first = glyph.y - box.y_bearing() / (float)glyph.face.units;
                    float last = first - box.height() / (float)glyph.face.units;
                    top = Math.min(top, Math.min(first, last));
                    bottom = Math.max(bottom, Math.max(first, last));
                }
                if (glyph.advance > 0 && (glyph.style & UNDERLINE) != 0) {
                    top = Math.min(top, .1f);
                    bottom = Math.max(bottom, .1f + 1f/12);
                }
                if (glyph.advance > 0 && (glyph.style & STRIKE) != 0) {
                    top = Math.min(top, -.32f);
                    bottom = Math.max(bottom, -.32f + 1f/12);
                }
            }
        }
        inkCenter = top <= bottom ? BASELINE + (top + bottom) / 2 : .5f;
        return inkCenter;
    }

    int fit(float space, boolean reverse) {
        if (width <= space) return reverse ? 0 : sourceLength;
        float used = 0;
        int boundary = reverse ? sourceLength : 0;
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(reverse ? cells.size() - 1 - i : i);
            used += Math.abs(cell.trailing - cell.leading);
            if (used > space) break;
            boundary = reverse ? cell.originalStart : cell.originalEnd;
        }
        return boundary;
    }

    int firstEnd() {
        return cells.isEmpty() ? sourceLength : cells.get(0).originalEnd;
    }

    int lastStart() {
        return cells.isEmpty() ? 0 : cells.get(cells.size() - 1).originalStart;
    }

    int wordBoundary(int rawFit, Locale locale) {
        int fit = 0;
        for (Cell cell : cells) {
            if (cell.originalEnd > rawFit) break;
            fit = cell.end;
        }
        if (fit == 0) return firstEnd();
        BreakIterator breaks = BreakIterator.getLineInstance(locale);
        breaks.setText(plainText);
        int word = breaks.isBoundary(fit) ? fit : breaks.preceding(fit);
        if (word > 0 && plainText.charAt(word - 1) == ' ') word--;
        if (word <= 0) return rawFit;
        int after = cellAtOrAfter(word);
        return after == 0 ? rawFit : cells.get(after - 1).originalEnd;
    }

    float caret(int offset) {
        for (Cell cell : cells) {
            if (offset < cell.originalEnd) return cell.leading;
        }
        return cells.isEmpty() ? 0 : cells.get(cells.size() - 1).trailing;
    }

    int hit(float x, boolean nearestCaret) {
        float distance = Float.POSITIVE_INFINITY;
        int best = 0;
        for (Cell cell : cells) {
            float left = Math.min(cell.leading, cell.trailing), right = Math.max(cell.leading, cell.trailing);
            if (!nearestCaret && x >= left && x < right) return cell.originalStart;
            float before = Math.abs(x - cell.leading);
            if (before < distance) {
                distance = before;
                best = cell.originalStart;
            }
            float after = Math.abs(x - cell.trailing);
            if (after < distance) {
                distance = after;
                best = cell.originalEnd;
            }
        }
        return nearestCaret ? best : -1;
    }

    float[] selectionSpans(int start, int end, float em) {
        List<Cell> selected = new ArrayList<>();
        for (Cell cell : cells)
            if (cell.originalStart < end && cell.originalEnd > start) selected.add(cell);
        selected.sort(Comparator.comparingDouble(c -> Math.min(c.leading, c.trailing)));
        float[] spans = new float[selected.size() * 2];
        int count = 0;
        for (Cell cell : selected) {
            float left = em * Math.min(cell.leading, cell.trailing), right = em * Math.max(cell.leading, cell.trailing);
            if (count > 0 && left <= spans[count - 1] + 0.001f)
                spans[count - 1] = Math.max(right, spans[count - 1]);
            else {
                spans[count++] = left;
                spans[count++] = right;
            }
        }
        return Arrays.copyOf(spans, count);
    }
}
