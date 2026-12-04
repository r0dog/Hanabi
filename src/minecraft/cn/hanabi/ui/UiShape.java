package cn.hanabi.ui;

import static org.lwjgl.opengl.GL20.*;

/** One coverage calculation for fills, hairline borders and color controls at any GUI scale. */
final class UiShape {
    static final int GRADIENT = 0, CHECKER = 1, SATURATION = 2, HUE = 3, RAINBOW = 4;
    private static int program, size, corner, line, kind, start, end, edge;
    private UiShape() {}

    static void box(float x, float y, float w, float h, float radius, int fill, int border, float stroke) {
        draw(x, y, w, h, radius, fill, fill, border, stroke, GRADIENT);
    }

    static void draw(float x, float y, float w, float h, float radius, int left, int right,
            int border, float stroke, int pattern) {
        if (w <= 0 || h <= 0) return;
        if (program == 0) init();
        int previous = glGetInteger(GL_CURRENT_PROGRAM);
        glPushAttrib(GL_ENABLE_BIT | GL_CURRENT_BIT | GL_COLOR_BUFFER_BIT);
        try {
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glUseProgram(program);
            glUniform2f(size, w, h);
            glUniform1f(corner, Math.min(radius, Math.min(w, h) * .5f));
            glUniform1f(line, stroke);
            glUniform1i(kind, pattern);
            color(start, left);
            color(end, right);
            color(edge, border);
            // Padding lets the shader cover the last fractional framebuffer pixel outside the shape.
            glBegin(GL_QUADS);
            glTexCoord2f(-2, -2); glVertex2f(x - 2, y - 2);
            glTexCoord2f(-2, h + 2); glVertex2f(x - 2, y + h + 2);
            glTexCoord2f(w + 2, h + 2); glVertex2f(x + w + 2, y + h + 2);
            glTexCoord2f(w + 2, -2); glVertex2f(x + w + 2, y - 2);
            glEnd();
        } finally {
            glUseProgram(previous);
            glPopAttrib();
        }
    }

    private static void color(int location, int c) {
        glUniform4f(location, (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, (c >>> 24) / 255f);
    }

    private static void init() {
        program = UiShaderProgram.link("control.vert", "control.frag");
        size = glGetUniformLocation(program, "size");
        corner = glGetUniformLocation(program, "radius");
        line = glGetUniformLocation(program, "stroke");
        kind = glGetUniformLocation(program, "pattern");
        start = glGetUniformLocation(program, "leftColor");
        end = glGetUniformLocation(program, "rightColor");
        edge = glGetUniformLocation(program, "border");
    }

    static void close() {
        if (program != 0) glDeleteProgram(program);
        program = 0;
    }
}
