package net.minecraft.client.font.harfbuzz;

import java.io.IOException;
import cn.hanabi.module.TextShadows;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.DoubleToIntFunction;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.util.LongHashMap;
import org.apache.commons.io.IOUtils;
import net.optifine.Config;
import net.optifine.CustomColors;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL21.*;

/** Shared streaming quad buffer. All GL work, including cache eviction, runs on the render thread. */
abstract class GlyphPainter implements AutoCloseable {
    static final class Tile {
        static final Tile EMPTY = new Tile();
        float left, top, right, bottom; // relative to baseline, in ems (positive y down)
        float u0, v0, u1, v1, offset;
    }

    private static final int STRIDE = 13 * Float.BYTES;
    private final FloatBuffer vertices = MemoryUtil.memAllocFloat(256 * 4 * 13);
    private final Map<FontFace, LongHashMap<Tile>> tiles = new HashMap<>();
    private int tileCount;
    private int program, vbo;
    private int viewportUniform;
    private float red, green, blue, alpha;
    private DoubleToIntFunction tint;
    private float tintOrigin, tintWidth;

    static String shaderSource(String name) {
        try (InputStream stream = GlyphPainter.class.getResourceAsStream(name)) {
            if (stream == null) throw new IllegalStateException("Missing font shader " + name);
            return IOUtils.toString(stream, "UTF-8");
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read font shader " + name, ex);
        }
    }

    void initialize(String vertex, String fragment, String sampler) {
        int vs = compile(GL_VERTEX_SHADER, vertex);
        try {
            int fs = compile(GL_FRAGMENT_SHADER, fragment);
            try {
                program = glCreateProgram();
                glAttachShader(program, vs);
                glAttachShader(program, fs);
                glLinkProgram(program);
                if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException(glGetProgramInfoLog(program));
                // The sampler defaults to texture unit zero.
                if (glGetUniformLocation(program, sampler) < 0) throw new IllegalStateException("Missing sampler " + sampler);
                viewportUniform = glGetUniformLocation(program, "viewport");
                vbo = glGenBuffers();
            } finally {
                glDeleteShader(fs);
            }
        } finally {
            glDeleteShader(vs);
        }
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String message = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(message);
        }
        return shader;
    }

    abstract void init();
    abstract void bind();
    abstract void unbind();
    abstract int pixelSize(float size, float x, float y, IntBuffer viewport, MemoryStack stack);
    abstract Tile load(FontFace face, int id, int pixels);
    abstract void resetAtlas();

    void draw(TextLayout layout, float x, float y, float size, int base, boolean shadow, int[] palette) {
        draw(layout, x, y, size, base, shadow, palette, null, false);
    }

    void draw(TextLayout layout, float x, float y, float size, int base, boolean shadow, int[] palette,
              DoubleToIntFunction colors, boolean glow) {
        if (layout.glyphs.isEmpty()) return;
        int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int previousBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        glPushAttrib(GL_ENABLE_BIT | GL_COLOR_BUFFER_BIT | GL_TEXTURE_BIT | GL_CURRENT_BIT);
        glPushClientAttrib(GL_CLIENT_VERTEX_ARRAY_BIT | GL_CLIENT_PIXEL_STORE_BIT);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            glActiveTexture(GL_TEXTURE0);
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glUseProgram(program);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glEnableClientState(GL_VERTEX_ARRAY);
            glVertexPointer(2, GL_FLOAT, STRIDE, 0L);
            glClientActiveTexture(GL_TEXTURE0);
            glEnableClientState(GL_TEXTURE_COORD_ARRAY);
            glTexCoordPointer(4, GL_FLOAT, STRIDE, 8L);
            glClientActiveTexture(GL_TEXTURE1);
            glEnableClientState(GL_TEXTURE_COORD_ARRAY);
            glTexCoordPointer(3, GL_FLOAT, STRIDE, 24L);
            glClientActiveTexture(GL_TEXTURE0);
            glEnableClientState(GL_COLOR_ARRAY);
            glColorPointer(4, GL_FLOAT, STRIDE, 36L);
            glDisableClientState(GL_NORMAL_ARRAY);
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (viewportUniform >= 0) glUniform2f(viewportUniform, viewport.get(2), viewport.get(3));
            int pixels = pixelSize(size, x, y, viewport, stack);
            bind();
            try {
                tint = colors;
                tintOrigin = x;
                tintWidth = Math.max(1, layout.width * size);
                if (glow) {
                    for (int i = 0; i < 8; i++) {
                        double angle = i * Math.PI / 4;
                        paint(layout, x + (float)Math.cos(angle) * 1.35f, y + (float)Math.sin(angle) * 1.35f,
                                size, pixels, 0x24ffffff, false, palette);
                    }
                }
                if (shadow) {
                    TextShadows shadows = TextShadows.current();
                    float scale = size / 9f;
                    if (shadows == null) {
                        int dark = (base & 0xfcfcfc) >> 2 | base & 0xff000000;
                        paint(layout, x + scale, y + scale, size, pixels, dark, true, palette);
                    } else {
                        long now = System.currentTimeMillis();
                        for (int pass = 0; pass < shadows.passes(); pass++) {
                            int ink = shadows.color(base >>> 24, pass, now);
                            if ((ink >>> 24) != 0)
                                paint(layout, x + shadows.x(pass, scale), y + shadows.y(pass, scale),
                                        size, pixels, ink, true, null);
                        }
                    }
                }
                paint(layout, x, y, size, pixels, base, false, palette);
                flush();
            } finally {
                tint = null;
                vertices.clear();
                unbind();
            }
        } finally {
            glUseProgram(previousProgram);
            glPopClientAttrib();
            glBindBuffer(GL_ARRAY_BUFFER, previousBuffer);
            glPopAttrib();
        }
    }

    private void paint(TextLayout layout, float x, float y, float size, int pixels, int base, boolean shadow, int[] palette) {
        int lastColor = -1;
        float baseline = y + size * TextLayout.BASELINE;
        alpha = (base >>> 24) / 255f;
        for (TextLayout.Glyph glyph : layout.glyphs) {
            int color = glyph.style & TextLayout.COLOR_MASK;
            if (color != lastColor) {
                int rgb = base;
                if (palette != null && color != TextLayout.DEFAULT_COLOR) {
                    int index = shadow ? color + 16 : color;
                    rgb = Config.isCustomColors() ? CustomColors.getTextColor(index, palette[index]) : palette[index];
                }
                red = (rgb >> 16 & 255) / 255f;
                green = (rgb >> 8 & 255) / 255f;
                blue = (rgb & 255) / 255f;
                lastColor = color;
            }
            int id = glyph.id;
            Tile tile = tile(glyph.face, id, pixels);
            if ((glyph.style & TextLayout.RANDOM) != 0 && glyph.advance > 0 && tile != Tile.EMPTY) {
                int random = glyph.face.scramble[ThreadLocalRandom.current().nextInt(26)];
                if (random != 0) tile = tile(glyph.face, random, pixels);
            }
            float penX = x + glyph.x * size;
            if (tile != Tile.EMPTY) {
                float shear = (glyph.style & TextLayout.ITALIC) != 0 ? 0.22f : 0f;
                quad(penX, baseline + glyph.y * size, tile, size, glyph.face.units / size, shear);
                if ((glyph.style & TextLayout.BOLD) != 0)
                    quad(penX + size * TextLayout.BOLD_SHIFT, baseline + glyph.y * size, tile, size, glyph.face.units / size, shear);
            }
            if (glyph.advance > 0 && (glyph.style & (TextLayout.UNDERLINE | TextLayout.STRIKE)) != 0) {
                float left = x + glyph.pen * size;
                if ((glyph.style & TextLayout.UNDERLINE) != 0) rule(left, baseline + size * 0.1f, size * glyph.advance, size);
                if ((glyph.style & TextLayout.STRIKE) != 0) rule(left, baseline - size * 0.32f, size * glyph.advance, size);
            }
        }
    }

    private Tile tile(FontFace face, int id, int pixels) {
        long key = ((long)pixels << 32) | (id & 0xffffffffL);
        LongHashMap<Tile> entries = tiles.get(face);
        Tile tile = entries == null ? null : entries.getValueByKey(key);
        if (tile == null) {
            if (tileCount >= 8192) evict();
            tile = load(face, id, pixels);
            // load() can flush and evict when its atlas fills.
            tiles.computeIfAbsent(face, unused -> new LongHashMap<>()).add(key, tile);
            tileCount++;
        }
        return tile;
    }

    final void evict() {
        flush(); // queued quads may still reference the old atlas
        tiles.clear();
        tileCount = 0;
        resetAtlas();
    }

    private void quad(float x, float y, Tile t, float size, float inverseScale, float shear) {
        float top = t.top * size, bottom = t.bottom * size;
        float left = x + t.left * size, right = x + t.right * size;
        reserveQuad();
        vertex(left - shear * top, y + top, t.u0,t.v0,t.offset,inverseScale,-1,-1,shear);
        vertex(left - shear * bottom, y + bottom, t.u0,t.v1,t.offset,inverseScale,-1,1,shear);
        vertex(right - shear * bottom, y + bottom, t.u1,t.v1,t.offset,inverseScale,1,1,shear);
        vertex(right - shear * top, y + top, t.u1,t.v0,t.offset,inverseScale,1,-1,shear);
    }

    private void rule(float x, float y, float width, float size) {
        float bottom = y + size / 12f;
        reserveQuad();
        vertex(x,y,0,0,-1,0,0,0,0);
        vertex(x,bottom,0,0,-1,0,0,0,0);
        vertex(x+width,bottom,0,0,-1,0,0,0,0);
        vertex(x+width,y,0,0,-1,0,0,0,0);
    }

    private void reserveQuad() {
        if (vertices.remaining() < 4 * 13) flush();
    }

    private void vertex(float x, float y, float u, float v, float offset, float inv, float nx, float ny, float shear) {
        vertices.put(x).put(y).put(u).put(v).put(offset).put(inv).put(nx).put(ny).put(shear);
        if (tint == null) {
            vertices.put(red).put(green).put(blue).put(alpha);
        } else {
            int c = tint.applyAsInt((x - tintOrigin) / tintWidth);
            vertices.put((c >> 16 & 255) / 255f).put((c >> 8 & 255) / 255f).put((c & 255) / 255f)
                    .put(alpha * ((c >>> 24) / 255f));
        }
    }

    private void flush() {
        if (vertices.position() == 0) return;
        int count = vertices.position() / 13;
        vertices.flip();
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(GL_QUADS, 0, count);
        vertices.clear();
    }

    @Override
    public void close() {
        glDeleteBuffers(vbo);
        glDeleteProgram(program);
        MemoryUtil.memFree(vertices);
    }
}
