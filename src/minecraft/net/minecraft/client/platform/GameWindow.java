package net.minecraft.client.platform;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.settings.KeyBinding;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Platform;

import static org.lwjgl.glfw.GLFW.*;

public final class GameWindow {
    private static final Logger LOGGER = LogManager.getLogger();
    private static GLFWErrorCallback errorCallback;
    private static long handle;
    private static VideoMode targetMode = new VideoMode(854, 480);
    private static VideoMode desktopMode;
    private static int width = 854;
    private static int height = 480;
    private static int framebufferWidth = 854;
    private static int framebufferHeight = 480;
    private static int windowedX;
    private static int windowedY;
    private static int windowedWidth;
    private static int windowedHeight;
    private static boolean fullscreen;
    private static boolean resized;
    private static boolean initialized;
    private static String title = "Minecraft 1.8.9";
    private static ByteBuffer[] icons;
    private static long nextFrame;

    private GameWindow() {}

    private static void initialize() {
        if (!initialized) {
            errorCallback = GLFWErrorCallback.create((code, description) ->
                LOGGER.warn("GLFW error {}: {}", code, GLFWErrorCallback.getDescription(description)));
            errorCallback.set();
            if (!glfwInit()) {
                glfwSetErrorCallback(null);
                errorCallback.free();
                errorCallback = null;
                throw new IllegalStateException("GLFW initialization failed");
            }
            initialized = true;
            desktopMode = VideoMode.from(glfwGetVideoMode(glfwGetPrimaryMonitor()));
        }
    }

    public static int create(int samples) throws WindowException {
        initialize();
        long monitor = fullscreen ? glfwGetPrimaryMonitor() : 0;
        if (!fullscreen) {
            windowedWidth = targetMode.getWidth();
            windowedHeight = targetMode.getHeight();
        }
        handle = createWindow(monitor, 24, samples);
        if (handle == 0 && samples > 0) {
            handle = createWindow(monitor, 24, 0);
        }
        if (handle == 0) {
            handle = createWindow(monitor, 16, 0);
        }
        if (handle == 0) {
            String requirement = Platform.get() == Platform.MACOSX ? "OpenGL 2.1" : "OpenGL 3.3 or later with the compatibility profile";
            throw new WindowException("Unable to create a window. The client requires " + requirement + ".");
        }

        try {
            glfwMakeContextCurrent(handle);
            GL.createCapabilities();
            installCallbacks();
            refreshDimensions();
            if (icons != null) {
                applyIcon();
            }
            glfwShowWindow(handle);
            glfwFocusWindow(handle);
            int actualSamples = GL11.glGetInteger(32937); // GL_SAMPLES
            LOGGER.info("GLFW OpenGL framebuffer {}x{}, requested MSAA {}, actual {}", framebufferWidth, framebufferHeight, samples, actualSamples);
            return actualSamples;
        } catch (RuntimeException | Error failure) {
            destroy();
            throw failure;
        }
    }

    private static long createWindow(long monitor, int depth, int samples) {
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_DEPTH_BITS, depth);
        glfwWindowHint(GLFW_SAMPLES, samples);
        if (Platform.get() == Platform.MACOSX) {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 2);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
        } else {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_COMPAT_PROFILE);
        }
        if (monitor != 0 && targetMode.getFrequency() > 0) {
            glfwWindowHint(GLFW_REFRESH_RATE, targetMode.getFrequency());
        }
        return glfwCreateWindow(targetMode.getWidth(), targetMode.getHeight(), title, monitor, 0);
    }

    private static void installCallbacks() {
        glfwSetWindowSizeCallback(handle, (window, w, h) -> {
            if (w > 0 && h > 0) {
                resized |= width != w || height != h;
                width = w;
                height = h;
            }
        });
        glfwSetFramebufferSizeCallback(handle, (window, w, h) -> {
            if (w > 0 && h > 0) {
                resized |= framebufferWidth != w || framebufferHeight != h;
                framebufferWidth = w;
                framebufferHeight = h;
            }
        });
        glfwSetKeyCallback(handle, (window, key, scanCode, action, mods) -> Keyboard.onKey(key, scanCode, action));
        glfwSetCharCallback(handle, (window, codepoint) -> Keyboard.onText(codepoint));
        glfwSetCursorPosCallback(handle, (window, x, y) -> Mouse.onPosition(x, y));
        glfwSetCursorEnterCallback(handle, (window, entered) -> Mouse.onEnter(entered));
        glfwSetMouseButtonCallback(handle, (window, button, action, mods) -> Mouse.onButton(button, action));
        glfwSetScrollCallback(handle, (window, x, y) -> Mouse.onScroll(y));
        glfwSetWindowFocusCallback(handle, (window, focused) -> {
            Keyboard.reset();
            Mouse.reset();
            KeyBinding.unPressAllKeys();
        });
    }

    private static void refreshDimensions() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer w = stack.mallocInt(1);
            IntBuffer h = stack.mallocInt(1);
            glfwGetWindowSize(handle, w, h);
            width = Math.max(1, w.get(0));
            height = Math.max(1, h.get(0));
            glfwGetFramebufferSize(handle, w, h);
            framebufferWidth = Math.max(1, w.get(0));
            framebufferHeight = Math.max(1, h.get(0));
        }
    }

    public static void destroy() {
        if (handle != 0) {
            Callbacks.glfwFreeCallbacks(handle);
            glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            glfwDestroyWindow(handle);
            handle = 0;
        }
        if (initialized) {
            glfwTerminate();
            glfwSetErrorCallback(null);
            errorCallback.free();
            errorCallback = null;
            initialized = false;
        }
    }

    public static void update() {
        if (handle != 0) {
            glfwSwapBuffers(handle);
            glfwPollEvents();
            Keyboard.endPoll();
        }
    }

    public static void sync(int fps) {
        if (fps <= 0) {
            return;
        }
        long frameTime = 1_000_000_000L / fps;
        long now = System.nanoTime();
        // A changed cap, a stalled frame or an early wakeup must not leave the deadline racing ahead.
        long remaining = nextFrame - now;
        if (remaining > frameTime || remaining < -frameTime) {
            nextFrame = now;
        }
        while (nextFrame > now && !Thread.currentThread().isInterrupted()) {
            LockSupport.parkNanos(nextFrame - now);
            now = System.nanoTime();
        }
        nextFrame = Math.max(nextFrame + frameTime, now);
    }

    public static int getWidth() { return width; }
    public static int getHeight() { return height; }
    public static int getFramebufferWidth() { return framebufferWidth; }
    public static int getFramebufferHeight() { return framebufferHeight; }
    public static boolean isCreated() { return handle != 0; }
    public static boolean isActive() { return handle != 0 && glfwGetWindowAttrib(handle, GLFW_FOCUSED) == GLFW_TRUE; }
    public static boolean isCloseRequested() { return handle != 0 && glfwWindowShouldClose(handle); }
    static long handle() { return handle; }

    public static boolean wasResized() {
        boolean result = resized;
        resized = false;
        return result;
    }

    public static void setVSyncEnabled(boolean enabled) {
        if (handle != 0) {
            glfwSwapInterval(enabled ? 1 : 0);
        }
    }

    public static void setTitle(String text) {
        title = text;
        if (handle != 0) {
            glfwSetWindowTitle(handle, text);
        }
    }

    public static VideoMode getDesktopDisplayMode() {
        initialize();
        return desktopMode;
    }

    public static VideoMode[] getAvailableDisplayModes() {
        initialize();
        GLFWVidMode.Buffer modes = glfwGetVideoModes(glfwGetPrimaryMonitor());
        if (modes == null) {
            return new VideoMode[]{desktopMode};
        }
        VideoMode[] result = new VideoMode[modes.remaining()];
        for (int i = 0; i < result.length; i++) {
            result[i] = VideoMode.from(modes.get(i));
        }
        return result;
    }

    public static VideoMode getDisplayMode() {
        if (handle == 0 || fullscreen) {
            return targetMode;
        }
        return desktopMode.windowed(width, height);
    }

    public static void setDisplayMode(VideoMode mode) {
        targetMode = mode;
        if (handle != 0 && fullscreen) {
            applyFullscreenMode();
        }
    }

    public static void setFullscreen(boolean enabled) {
        if (enabled == fullscreen) {
            return;
        }
        if (enabled && handle == 0) {
            windowedWidth = targetMode.getWidth();
            windowedHeight = targetMode.getHeight();
            VideoMode primary = getDesktopDisplayMode();
            windowedX = Math.max(0, (primary.getWidth() - windowedWidth) / 2);
            windowedY = Math.max(0, (primary.getHeight() - windowedHeight) / 2);
        }
        if (handle != 0 && enabled) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer x = stack.mallocInt(1);
                IntBuffer y = stack.mallocInt(1);
                glfwGetWindowPos(handle, x, y);
                windowedX = x.get(0);
                windowedY = y.get(0);
            }
            windowedWidth = width;
            windowedHeight = height;
        }
        fullscreen = enabled;
        if (handle != 0) {
            if (enabled) {
                applyFullscreenMode();
            } else {
                glfwSetWindowMonitor(handle, 0, windowedX, windowedY, windowedWidth, windowedHeight, GLFW_DONT_CARE);
                refreshDimensions();
                resized = true;
            }
        }
    }

    private static void applyFullscreenMode() {
        int frequency = targetMode.getFrequency();
        glfwSetWindowMonitor(handle, glfwGetPrimaryMonitor(), 0, 0, targetMode.getWidth(), targetMode.getHeight(),
            frequency == 0 ? GLFW_DONT_CARE : frequency);
        refreshDimensions();
        resized = true;
    }

    public static void setIcon(ByteBuffer[] images) {
        icons = images;
        if (handle != 0) {
            applyIcon();
        }
    }

    private static void applyIcon() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GLFWImage.Buffer nativeImages = GLFWImage.malloc(icons.length, stack);
            for (int i = 0; i < icons.length; i++) {
                int size = (int)Math.sqrt(icons[i].remaining() / 4);
                nativeImages.get(i).set(size, size, icons[i]);
            }
            glfwSetWindowIcon(handle, nativeImages);
        }
    }
}
