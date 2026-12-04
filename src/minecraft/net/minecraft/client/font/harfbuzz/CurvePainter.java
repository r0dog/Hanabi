package net.minecraft.client.font.harfbuzz;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.harfbuzz.hb_glyph_extents_t;
import static org.lwjgl.opengl.GL33.*;
import static org.lwjgl.util.harfbuzz.HarfBuzz.*;
import static org.lwjgl.util.harfbuzz.HarfBuzzGPU.*;

final class CurvePainter extends GlyphPainter {
    private long encoder;
    private int texture, buffer, capacity, used, oldTexture, oldBuffer;
    private boolean allocated;

    @Override void init() {
        String vertex = "#version 330 compatibility\n" + hb_gpu_shader_source(HB_GPU_SHADER_STAGE_VERTEX, HB_GPU_SHADER_LANG_GLSL)
                + "\n" + shaderSource("curve.vsh");
        String fragment = "#version 330 compatibility\n" + hb_gpu_shader_source(HB_GPU_SHADER_STAGE_FRAGMENT, HB_GPU_SHADER_LANG_GLSL)
                + "\n" + hb_gpu_draw_shader_source(HB_GPU_SHADER_STAGE_FRAGMENT, HB_GPU_SHADER_LANG_GLSL)
                + "\n" + shaderSource("curve.fsh");
        initialize(vertex, fragment, "hb_gpu_atlas");
        encoder = hb_gpu_draw_create_or_fail();
        if (encoder == 0) throw new IllegalStateException("Cannot allocate HarfBuzz GPU encoder");
        texture = glGenTextures();
        buffer = glGenBuffers();
        capacity = Math.min(glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE), 1024 * 1024); // RGBA16I texels
    }

    @Override void bind() {
        oldTexture = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
        oldBuffer = glGetInteger(GL_TEXTURE_BUFFER);
        glBindTexture(GL_TEXTURE_BUFFER, texture);
        glBindBuffer(GL_TEXTURE_BUFFER, buffer);
        if (!allocated) resetAtlas();
    }

    @Override void unbind() {
        glBindBuffer(GL_TEXTURE_BUFFER, oldBuffer);
        glBindTexture(GL_TEXTURE_BUFFER, oldTexture);
    }

    @Override void resetAtlas() {
        glBufferData(GL_TEXTURE_BUFFER, (long)capacity * 8, GL_DYNAMIC_DRAW);
        glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA16I, buffer);
        allocated = true;
        used = 0;
    }

    @Override int pixelSize(float size, float x, float y, IntBuffer vp, MemoryStack stack) {
        return 0; // curve cache is independent of the framebuffer and font size
    }

    @Override Tile load(FontFace face, int id, int pixels) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            hb_glyph_extents_t box = hb_glyph_extents_t.malloc(stack);
            if (!hb_gpu_draw_glyph_or_fail(encoder, face.font, id)) {
                hb_gpu_draw_clear(encoder);
                return Tile.EMPTY;
            }
            long blob = hb_gpu_draw_encode(encoder, box);
            if (blob == 0) return Tile.EMPTY;
            try {
                ByteBuffer data = hb_blob_get_data(blob);
                if (data == null || !data.hasRemaining()) return Tile.EMPTY;
                int texels = data.remaining() / 8;
                if (texels > capacity) return Tile.EMPTY;
                if (used + texels > capacity) evict();
                glBufferSubData(GL_TEXTURE_BUFFER, (long)used * 8, data);
                Tile t = new Tile();
                t.offset = used;
                used += texels;
                t.u0 = box.x_bearing();
                t.u1 = t.u0 + box.width();
                t.v0 = box.y_bearing();
                t.v1 = t.v0 + box.height();
                t.left = t.u0 / face.units;
                t.right = t.u1 / face.units;
                t.top = -t.v0 / face.units;
                t.bottom = -t.v1 / face.units;
                return t;
            } finally {
                hb_gpu_draw_recycle_blob(encoder, blob);
            }
        }
    }

    @Override public void close() {
        if (encoder != 0) hb_gpu_draw_destroy(encoder);
        glDeleteBuffers(buffer);
        glDeleteTextures(texture);
        super.close();
    }
}
