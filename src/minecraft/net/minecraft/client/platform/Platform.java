package net.minecraft.client.platform;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import org.lwjgl.Version;

public final class Platform {
    private Platform() {}

    public static String getVersion() { return Version.getVersion(); }
    public static long getTime() { return System.nanoTime() / 1_000_000L; }
    public static long getTimerResolution() { return 1_000L; }

    public static boolean openURL(String url) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                return false;
            }
            Desktop.getDesktop().browse(URI.create(url));
            return true;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }
}
