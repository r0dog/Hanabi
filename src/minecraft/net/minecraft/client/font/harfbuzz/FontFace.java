package net.minecraft.client.font.harfbuzz;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.io.IOUtils;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.util.harfbuzz.HarfBuzz.*;

final class FontFace implements AutoCloseable {
    final long font;
    final int units;
    final int[] scramble = new int[26];
    private final byte[] coverage = new byte[Character.MAX_VALUE + 1];

    private FontFace(long face) {
        units = hb_face_get_upem(face);
        font = hb_font_create(face);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer id = stack.mallocInt(1);
            for (int i = 0; i < scramble.length; i++) {
                if (hb_font_get_nominal_glyph(font, 'A' + i, id)) scramble[i] = id.get(0);
            }
        }
    }

    static FontFace load(IResourceManager resources, String spec) throws IOException {
        int separator = spec.lastIndexOf('#');
        int index = separator < 0 ? 0 : Integer.parseInt(spec.substring(separator + 1));
        ResourceLocation path = new ResourceLocation(separator < 0 ? spec : spec.substring(0, separator));
        byte[] bytes;
        try (InputStream stream = resources.getResource(path).getInputStream()) {
            bytes = IOUtils.toByteArray(stream);
        }
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        long blob;
        try {
            data.put(bytes).flip();
            blob = hb_blob_create_or_fail(data, HB_MEMORY_MODE_DUPLICATE, 0, null);
        } finally {
            MemoryUtil.memFree(data);
        }
        if (blob == 0) throw new IOException("Cannot read font " + spec);
        try {
            if (index < 0 || index >= hb_face_count(blob)) throw new IOException("Invalid font or collection index: " + spec);
            long face = hb_face_create_or_fail(blob, index);
            if (face == 0) throw new IOException("Invalid font face: " + spec);
            try {
                if (hb_face_get_glyph_count(face) == 0) throw new IOException("Empty font: " + spec);
                return new FontFace(face);
            } finally {
                hb_face_destroy(face);
            }
        } finally {
            hb_blob_destroy(blob);
        }
    }

    boolean covers(String text, int start, int end, IntBuffer result) {
        for (int i = start; i < end;) {
            int cp = text.codePointAt(i);
            if (Character.getType(cp) != Character.FORMAT && !(cp >= 0xfe00 && cp <= 0xfe0f)
                    && !(cp >= 0xe0100 && cp <= 0xe01ef) && !hasGlyph(cp, result)) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    private boolean hasGlyph(int codepoint, IntBuffer result) {
        if (codepoint >= coverage.length) return hb_font_get_nominal_glyph(font, codepoint, result);
        byte known = coverage[codepoint];
        if (known == 0) {
            known = (byte)(hb_font_get_nominal_glyph(font, codepoint, result) ? 1 : -1);
            coverage[codepoint] = known;
        }
        return known > 0;
    }

    @Override
    public void close() {
        hb_font_destroy(font);
    }
}
