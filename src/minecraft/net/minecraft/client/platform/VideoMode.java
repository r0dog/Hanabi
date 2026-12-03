package net.minecraft.client.platform;

import java.util.Objects;
import org.lwjgl.glfw.GLFWVidMode;

public final class VideoMode {
    private final int width;
    private final int height;
    private final int bitsPerPixel;
    private final int frequency;

    public VideoMode(int width, int height) {
        this(width, height, 0, 0);
    }

    private VideoMode(int width, int height, int bitsPerPixel, int frequency) {
        this.width = width;
        this.height = height;
        this.bitsPerPixel = bitsPerPixel;
        this.frequency = frequency;
    }

    static VideoMode from(GLFWVidMode mode) {
        return new VideoMode(mode.width(), mode.height(), mode.redBits() + mode.greenBits() + mode.blueBits(), mode.refreshRate());
    }

    VideoMode windowed(int width, int height) {
        return new VideoMode(width, height, this.bitsPerPixel, this.frequency);
    }

    public int getWidth() { return this.width; }
    public int getHeight() { return this.height; }
    public int getBitsPerPixel() { return this.bitsPerPixel; }
    public int getFrequency() { return this.frequency; }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof VideoMode)) {
            return false;
        }
        VideoMode mode = (VideoMode) other;
        return this.width == mode.width && this.height == mode.height
            && this.bitsPerPixel == mode.bitsPerPixel && this.frequency == mode.frequency;
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.width, this.height, this.bitsPerPixel, this.frequency);
    }
}
