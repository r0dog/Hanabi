package cn.hanabi.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.client.AnvilConverterException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiCreateWorld;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.ISaveFormat;
import net.minecraft.world.storage.SaveFormatComparator;
import net.minecraft.world.storage.WorldInfo;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;

/**
 * Singleplayer: the saved worlds, most recently played first. Beside the list, the selected world's
 * picture and what its save says about it: mode, difficulty, day, time played, size, where the
 * player is, and the seed.
 */
final class GlassWorlds extends GlassListPage {
    private static int textureIds;
    private List<SaveFormatComparator> worlds = new ArrayList<>();
    private final Map<String, Details> details = new HashMap<>();
    private boolean failed;
    private long copied;

    /** What is read from a world's folder, off the render thread. Fields appear as they become known. */
    private static final class Details {
        volatile WorldInfo info;
        volatile long bytes = -1;
        ResourceLocation picture;
        /** True while a picture file is there to show, so its place is kept before it is decoded. */
        boolean expected;
        boolean dropped;
    }

    GlassWorlds(Minecraft mc, GuiScreen parent) {
        super(mc, parent);
    }

    @Override
    void opened() {
        load();
    }

    @Override
    void closed() {
        super.closed();
        forget();
    }

    private void load() {
        forget();
        try {
            worlds = new ArrayList<>(mc.getSaveLoader().getSaveList());
            Collections.sort(worlds);
            failed = false;
        } catch (AnvilConverterException e) {
            LogManager.getLogger("Hanabi").error("Couldn't load the world list", e);
            worlds = new ArrayList<>();
            failed = true;
        }
    }

    private void forget() {
        for (Details d : details.values()) {
            d.dropped = true;
            if (d.picture != null) mc.getTextureManager().deleteTexture(d.picture);
        }
        details.clear();
    }

    @Override String title() { return "Singleplayer"; }
    @Override String emptyText() { return failed ? "The saves folder could not be read" : "No worlds yet"; }
    @Override int count() { return worlds.size(); }

    @Override
    String name(int i) {
        String name = worlds.get(i).getDisplayName();
        return name == null || name.trim().isEmpty() ? "World " + (i + 1) : name;
    }

    @Override
    String meta(int i) {
        SaveFormatComparator world = worlds.get(i);
        return mode(world) + "  ·  " + when(world.getLastTimePlayed()) + (world.requiresConversion() ? "  ·  Needs conversion" : "");
    }

    private static String mode(SaveFormatComparator world) {
        return world.isHardcoreModeEnabled() ? "Hardcore" : capital(world.getEnumGameType().getName());
    }

    private static String capital(String word) {
        return word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    static String when(long millis) {
        Calendar then = Calendar.getInstance(), day = Calendar.getInstance();
        then.setTimeInMillis(millis);
        Date date = new Date(millis);
        String time = new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(date);
        if (same(then, day)) return "Today " + time;
        day.add(Calendar.DAY_OF_YEAR, -1);
        if (same(then, day)) return "Yesterday " + time;
        boolean thisYear = then.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR);
        return new SimpleDateFormat(thisYear ? "MMM d" : "MMM d, yyyy", Locale.ENGLISH).format(date);
    }

    private static boolean same(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    // ---------- the selected world ----------

    private Details details(String folder) {
        Details known = details.get(folder);
        if (known != null) return known;
        Details d = new Details();
        details.put(folder, d);
        File directory = WorldPreview.file(mc, folder).getParentFile();
        d.expected = new File(directory, WorldPreview.FILE).isFile();
        WorldPreview.later(() -> {
            try {
                d.info = mc.getSaveLoader().getWorldInfo(folder);
                File file = new File(directory, WorldPreview.FILE);
                BufferedImage image = file.isFile() ? ImageIO.read(file) : null;
                mc.addScheduledTask(() -> show(d, image));
                d.bytes = size(directory.toPath());
            } catch (IOException | RuntimeException e) {
                LogManager.getLogger("Hanabi").warn("Could not read the details of world " + folder, e);
            }
        });
        return d;
    }

    private void show(Details d, BufferedImage image) {
        d.expected = image != null;
        if (d.dropped || image == null) return;
        d.picture = new ResourceLocation("hanabi", "glass/world-preview-" + textureIds++);
        mc.getTextureManager().loadTexture(d.picture, new DynamicTexture(image));
        mc.getTextureManager().bindTexture(d.picture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private static long size(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile).mapToLong(p -> p.toFile().length()).sum();
        }
    }

    @Override
    float sideRoom(float w) {
        return 9 + (w - 18) * 9 / 16f + 14 + 4 * 48 + 6 + 32 + 20;
    }

    @Override
    void side(int i, float x, float y, float w) {
        SaveFormatComparator world = worlds.get(i);
        Details d = details(world.getFileName());
        WorldInfo info = d.info;
        float pictureH = d.expected ? (w - 18) * 9 / 16f : 0;
        float factsY = y + (d.expected ? 9 + pictureH + 14 : 20);
        float h = factsY + 4 * 48 + 6 + 32 + 20 - y;
        LiquidGlass.card(x, y, w, h, 28, 1, .62f, 3, .08f);
        if (d.picture == null) ease(d, 0, 0);
        if (d.expected && d.picture == null) Glass.fill(x + 9, y + 9, w - 18, pictureH, 19, Glass.white(.04f));
        if (d.picture != null) {
            mc.getTextureManager().bindTexture(d.picture);
            GlStateManager.color(1, 1, 1, 1);
            UiShape.image(x + 9, y + 9, w - 18, pictureH, 19, 0, 0, 1, 1, ease(d, 1, 60));
        }
        float left = x + 26, column = (w - 52) * .5f, right = left + column, room = column - 14;
        String none = info == null ? "…" : "—";
        String mode = mode(world) + (world.getCheatsEnabled() && !world.isHardcoreModeEnabled() ? ", cheats on" : "");
        fact(left, factsY, room, "Mode", mode, Glass.INK);
        fact(right, factsY, room, "Difficulty", info == null || info.getDifficulty() == null ? none
                : capital(info.getDifficulty().name().toLowerCase(Locale.ROOT)) + (info.isDifficultyLocked() ? ", locked" : ""), Glass.INK);
        fact(left, factsY + 48, room, "World time", info == null ? none : "Day " + (info.getWorldTime() / 24000L + 1), Glass.INK);
        fact(right, factsY + 48, room, "Time played", info == null ? none : played(info.getWorldTotalTime()), Glass.INK);
        fact(left, factsY + 96, room, "Last played", when(world.getLastTimePlayed()), Glass.INK);
        fact(right, factsY + 96, room, "Size on disk", d.bytes < 0 ? "…" : bytes(d.bytes), Glass.INK);
        fact(left, factsY + 144, room, "Player", info == null ? none : where(info), Glass.INK);
        fact(right, factsY + 144, room, "Seed", info == null ? none : Long.toString(info.getSeed()), Glass.INK);

        float by = factsY + 4 * 48 + 6, bx = x + 20;
        boolean justCopied = System.currentTimeMillis() - copied < 1400;
        bx += chip("folder", bx, by, Glass.FOLDER, "Open Folder", () -> open(world.getFileName())) + 8;
        if (info != null) {
            bx += chip("seed", bx, by, justCopied ? Glass.CHECK : Glass.COPY, justCopied ? "Copied" : "Copy Seed", () -> {
                GuiScreen.setClipboardString(Long.toString(info.getSeed()));
                copied = System.currentTimeMillis();
            }) + 8;
            chip("again", bx, by, Glass.PLUS, "Re-Create", () -> {
                GuiCreateWorld create = new GuiCreateWorld(host);
                create.recreateFromExistingWorld(info);
                mc.displayGuiScreen(create);
            });
        }
    }

    private static String played(long ticks) {
        long minutes = ticks / 1200;
        if (minutes < 1) return "Under a minute";
        if (minutes < 60) return minutes + " min";
        return minutes / 60 + " h " + minutes % 60 + " min";
    }

    private static String bytes(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(1, bytes / 1024) + " KB";
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ENGLISH, "%.1f MB", bytes / 1048576.0);
        return String.format(Locale.ENGLISH, "%.2f GB", bytes / 1073741824.0);
    }

    /** Where the player was when the world was saved; the spawn point for a world not played yet. */
    private static String where(WorldInfo info) {
        NBTTagCompound player = info.getPlayerNBTTagCompound();
        if (player == null || !player.hasKey("Pos", 9)) return "Spawn " + info.getSpawnX() + ", " + info.getSpawnY() + ", " + info.getSpawnZ();
        NBTTagList pos = player.getTagList("Pos", 6);
        int dimension = player.getInteger("Dimension");
        String place = dimension == -1 ? "Nether" : dimension == 1 ? "The End" : dimension == 0 ? "Overworld" : "Dimension " + dimension;
        return place + " " + (int) Math.floor(pos.getDoubleAt(0)) + ", " + (int) Math.floor(pos.getDoubleAt(1)) + ", " + (int) Math.floor(pos.getDoubleAt(2));
    }

    private void open(String folder) {
        File directory = WorldPreview.file(mc, folder).getParentFile();
        try {
            java.awt.Desktop.getDesktop().open(directory);
        } catch (IOException | RuntimeException e) {
            LogManager.getLogger("Hanabi").warn("Could not open " + directory, e);
        }
    }

    // ---------- actions ----------

    @Override
    void rename(int i, String name, String detail) {
        mc.getSaveLoader().renameWorld(worlds.get(i).getFileName(), name);
        load();
    }

    @Override
    void remove(int i) {
        ISaveFormat saves = mc.getSaveLoader();
        saves.flushCache();
        saves.deleteWorldDirectory(worlds.get(i).getFileName());
        load();
    }

    @Override
    void enter(int i) {
        String folder = worlds.get(i).getFileName();
        if (folder == null || !mc.getSaveLoader().canLoadWorld(folder)) return;
        String name = name(i);
        mc.displayGuiScreen(null);
        mc.launchIntegratedServer(folder, name, null);
    }

    @Override
    void bar(float x, float y, float w) {
        float used = button("play", x, y, "Play", true, count() > 0, () -> enter(selected));
        button("new", x + used + 10, y, "New World", false, true, () -> mc.displayGuiScreen(new GuiCreateWorld(host)));
    }
}
