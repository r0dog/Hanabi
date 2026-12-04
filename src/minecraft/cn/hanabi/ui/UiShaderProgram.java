package cn.hanabi.ui;

import java.io.IOException;
import java.io.InputStream;
import org.apache.commons.io.IOUtils;
import static org.lwjgl.opengl.GL20.*;

final class UiShaderProgram {
    private UiShaderProgram() {}

    static int link(String vertex, String fragment) {
        int vs = compile(GL_VERTEX_SHADER, vertex);
        try {
            int fs = compile(GL_FRAGMENT_SHADER, fragment);
            try {
                int program = glCreateProgram();
                glAttachShader(program, vs);
                glAttachShader(program, fs);
                glLinkProgram(program);
                if (glGetProgrami(program, GL_LINK_STATUS) != 0) return program;
                String log = glGetProgramInfoLog(program);
                glDeleteProgram(program);
                throw new IllegalStateException(fragment + " " + log);
            } finally { glDeleteShader(fs); }
        } finally { glDeleteShader(vs); }
    }

    private static int compile(int type, String file) {
        try (InputStream in = UiShaderProgram.class.getResourceAsStream("/assets/hanabi/shaders/" + file)) {
            if (in == null) throw new IllegalStateException(file);
            int shader = glCreateShader(type);
            glShaderSource(shader, IOUtils.toString(in, "UTF-8"));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) != 0) return shader;
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(error);
        } catch (IOException e) {
            throw new IllegalStateException(file, e);
        }
    }

}
