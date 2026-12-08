package cn.hanabi.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Keeps one picture of each singleplayer world for the world list: the game view without the
 * interface, saved in the world's folder. It is taken a little after the world is entered, every
 * few minutes while playing, and whenever the pause menu opens, so the picture shows where the
 * player last was. Reading the frame happens on the render thread; scaling and writing do not.
 */
public final class WorldPreview {
    private WorldPreview() {}

    static final String FILE = "hanabi-preview.png";
    private static final int WIDTH = 480, HEIGHT = 270;
    private static final long EVERY = 5 * 60_000L;
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Hanabi World Preview");
        thread.setDaemon(true);
        return thread;
    });
    private static boolean requested;
    private static String world;
    private static long next;

    /** Where a world's picture is kept. */
    static File file(Minecraft mc, String folder) {
        return new File(new File(new File(mc.mcDataDir, "saves"), folder), FILE);
    }

    /** Runs file work after any picture still being written, so a reader never gets the one before it. */
    static void later(Runnable task) {
        WRITER.submit(task);
    }

    /** Asks for a fresh picture from the next frame of the world. */
    public static void request() {
        requested = true;
    }

    /** Called once per frame after the world is drawn and before the interface is drawn over it. */
    public static void frame(Minecraft mc) {
        if (!mc.isIntegratedServerRunning() || mc.thePlayer == null || mc.theWorld == null) {
            world = null;
            requested = false;
            return;
        }
        String folder = mc.getIntegratedServer().getFolderName();
        long now = System.currentTimeMillis();
        if (!folder.equals(world)) {
            world = folder;
            next = now + 10_000;
        }
        if (mc.thePlayer.ticksExisted < 20 || !(requested || now >= next)) return;
        requested = false;
        next = now + EVERY;
        int w = mc.displayWidth, h = mc.displayHeight;
        if (w < WIDTH / 2 || h < HEIGHT / 2) return;
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        File target = file(mc, folder);
        WRITER.submit(() -> write(pixels, w, h, target));
    }

    private static void write(ByteBuffer pixels, int w, int h, File target) {
        try {
            if (!target.getParentFile().isDirectory()) return;
            // The middle of the frame at 16:9, averaged down so that distant detail does not shimmer.
            int cropW = Math.min(w, h * WIDTH / HEIGHT), cropH = Math.min(h, w * HEIGHT / WIDTH);
            int left = (w - cropW) / 2, bottom = (h - cropH) / 2;
            BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < HEIGHT; y++) {
                int y0 = bottom + (HEIGHT - 1 - y) * cropH / HEIGHT, y1 = Math.max(y0 + 1, bottom + (HEIGHT - y) * cropH / HEIGHT);
                for (int x = 0; x < WIDTH; x++) {
                    int x0 = left + x * cropW / WIDTH, x1 = Math.max(x0 + 1, left + (x + 1) * cropW / WIDTH);
                    long r = 0, g = 0, b = 0;
                    for (int sy = y0; sy < y1; sy++) {
                        int at = (sy * w + x0) * 4;
                        for (int sx = x0; sx < x1; sx++, at += 4) {
                            r += pixels.get(at) & 255;
                            g += pixels.get(at + 1) & 255;
                            b += pixels.get(at + 2) & 255;
                        }
                    }
                    long n = (long) (x1 - x0) * (y1 - y0);
                    image.setRGB(x, y, (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
                }
            }
            File part = new File(target.getParentFile(), FILE + ".part");
            ImageIO.write(image, "png", part);
            try {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            LogManager.getLogger("Hanabi").warn("Could not save the world preview " + target, e);
        }
    }
}
