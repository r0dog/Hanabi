package net.minecraft.client.font.harfbuzz;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.harfbuzz.hb_raster_extents_t;
import static org.lwjgl.opengl.GL21.*;
import static org.lwjgl.util.harfbuzz.HarfBuzzRaster.*;

final class RasterPainter extends GlyphPainter {
    private int texture, side, column, row, rowHeight, oldUnpackBuffer;
    private boolean allocated;
    private long raster;

    @Override void init() {
        initialize(shaderSource("raster.vsh"), shaderSource("raster.fsh"), "atlas");
        raster = hb_raster_draw_create_or_fail();
        if (raster == 0) throw new IllegalStateException("Cannot allocate HarfBuzz rasterizer");
        texture = glGenTextures();
        side = Math.min(2048, glGetInteger(GL_MAX_TEXTURE_SIZE));
    }

    @Override void bind() {
        oldUnpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
        if (!allocated) {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_ALPHA8, side, side, 0, GL_ALPHA, GL_UNSIGNED_BYTE, (ByteBuffer)null);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            allocated = true;
        }
    }

    @Override void unbind() {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, oldUnpackBuffer);
    }

    @Override void resetAtlas() {
        column = row = rowHeight = 0;
    }

    @Override int pixelSize(float size, float x, float y, IntBuffer viewport, MemoryStack stack) {
        // Project a GUI unit into framebuffer pixels. This includes Retina, GUI scale and chat transforms.
        FloatBuffer model = stack.mallocFloat(16), projection = stack.mallocFloat(16);
        glGetFloatv(GL_MODELVIEW_MATRIX, model);
        glGetFloatv(GL_PROJECTION_MATRIX, projection);
        FloatBuffer clip = stack.mallocFloat(12);
        for (int c = 0; c < 3; c++) {
            int col = c == 2 ? 3 : c;
            for (int r = 0; r < 4; r++) {
                float value = 0;
                for (int k = 0; k < 4; k++) value += projection.get(4*k+r) * model.get(4*col+k);
                clip.put(4*c+r, value);
            }
        }
        float w = clip.get(3)*x + clip.get(7)*y + clip.get(11);
        if (Math.abs(w) < 1e-6f) return 1;
        float sx = (clip.get(0)*x + clip.get(4)*y + clip.get(8)) / w;
        float sy = (clip.get(1)*x + clip.get(5)*y + clip.get(9)) / w;
        double scale = 0;
        for (int col = 0; col < 2; col++) {
            int i = 4 * col;
            double dx = (clip.get(i) - sx * clip.get(i+3)) * viewport.get(2) / (2.0*w);
            double dy = (clip.get(i+1) - sy * clip.get(i+3)) * viewport.get(3) / (2.0*w);
            scale = Math.max(scale, Math.hypot(dx, dy));
        }
        return (int)Math.max(1, Math.min(side - 2, Math.round(size * scale)));
    }

    @Override Tile load(FontFace face, int id, int pixels) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            hb_raster_extents_t box = hb_raster_extents_t.malloc(stack);
            float scale = (float)pixels / face.units;
            hb_raster_draw_set_transform(raster, scale, 0, 0, scale, 0, 0);
            hb_raster_draw_glyph(raster, face.font, id, 0, 0);
            long image = hb_raster_draw_render(raster);
            if (image == 0) return Tile.EMPTY;
            try {
                hb_raster_image_get_extents(image, box);
                int w = box.width(), h = box.height();
                if (w <= 0 || h <= 0) return Tile.EMPTY;
                if (w + 2 > side || h + 2 > side) return pixels > 1 ? load(face, id, pixels / 2) : Tile.EMPTY;
                if (column + w + 2 > side) {
                    column = 0;
                    row += rowHeight;
                    rowHeight = 0;
                }
                if (row + h + 2 > side) evict();
                ByteBuffer source = hb_raster_image_get_buffer(image, (long)box.stride() * h);
                if (source == null) return Tile.EMPTY;
                // Transparent padding prevents linear filtering from bleeding between neighbouring glyphs.
                ByteBuffer padded = MemoryUtil.memCalloc((w + 2)*(h + 2));
                try {
                    long src = MemoryUtil.memAddress(source), dst = MemoryUtil.memAddress(padded);
                    for (int j = 0; j < h; j++)
                        MemoryUtil.memCopy(src + (long)j*box.stride(), dst + (long)(j+1)*(w+2) + 1, w);
                    glTexSubImage2D(GL_TEXTURE_2D, 0, column, row, w+2, h+2, GL_ALPHA, GL_UNSIGNED_BYTE, padded);
                } finally {
                    MemoryUtil.memFree(padded);
                }
                Tile t = new Tile();
                t.left = (float)box.x_origin() / pixels;
                t.right = (float)(box.x_origin()+w) / pixels;
                t.bottom = (float)-box.y_origin() / pixels;
                t.top = (float)-(box.y_origin()+h) / pixels;
                t.u0 = (float)(column+1) / side;
                t.u1 = (float)(column+1+w) / side;
                t.v0 = (float)(row+1+h) / side;
                t.v1 = (float)(row+1) / side;
                column += w + 2;
                rowHeight = Math.max(rowHeight, h + 2);
                return t;
            } finally {
                hb_raster_draw_recycle_image(raster, image);
            }
        }
    }

    @Override public void close() {
        if (raster != 0) hb_raster_draw_destroy(raster);
        glDeleteTextures(texture);
        super.close();
    }
}
