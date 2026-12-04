package net.minecraft.client.benchmark;

import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.platform.GameWindow;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RegionRenderCacheBuilder;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.optifine.Config;
import org.lwjgl.opengl.GL11;

public final class ChunkRenderBenchmark {
    private static final long SEED = 48271L;
    private static final BlockPos CAMERA = new BlockPos(163, 91, 247);
    private static final int INITIAL_WARMUP_FRAMES = 1800;
    private static final int WARMUP_FRAMES = 480;
    private static final int BURST_INTERVAL = 60;
    private static final int FLIGHT_INTERVAL = 600;
    private static final Metric[] METRICS = Metric.values();
    private static ChunkRenderBenchmark active;

    private final Minecraft minecraft;
    private final List<Trial> trials = new ArrayList<>();
    private final Path outputDirectory;
    private final int sampleFrames;
    private final int chunkUpdates;
    private final int holdFrames;
    private final boolean flight;
    private final boolean useVbo = Boolean.parseBoolean(System.getProperty("mcp.chunkBenchmark.vbo", "true"));
    private final long startTime = System.nanoTime();
    private long worldLoadStart;
    private long worldLoadStartUptimeMs;
    private boolean joinedWorld;
    private int trialIndex;
    private int frame = -INITIAL_WARMUP_FRAMES;
    private long frameStart;
    private boolean frameInWorld;
    private boolean sampling;

    private ChunkRenderBenchmark(Minecraft minecraft, String order) {
        this.minecraft = minecraft;
        this.outputDirectory = minecraft.mcDataDir.toPath();
        this.sampleFrames = Integer.parseInt(System.getProperty("mcp.chunkBenchmark.frames", "1200"));
        this.chunkUpdates = Integer.parseInt(System.getProperty("mcp.chunkBenchmark.chunkUpdates", "5"));
        this.holdFrames = Integer.parseInt(System.getProperty("mcp.chunkBenchmark.holdFrames", "0"));
        String route = System.getProperty("mcp.chunkBenchmark.route", "fixed");
        if (!route.equals("fixed") && !route.equals("flight")) {
            throw new IllegalArgumentException("Unknown chunk benchmark route: " + route);
        }
        this.flight = route.equals("flight");
        if (this.sampleFrames < BURST_INTERVAL || this.sampleFrames % BURST_INTERVAL != 0) {
            throw new IllegalArgumentException("Benchmark frame count must be a positive multiple of " + BURST_INTERVAL);
        }
        if (this.flight && this.sampleFrames % FLIGHT_INTERVAL != 0) {
            throw new IllegalArgumentException("Flight benchmark frame count must be a multiple of " + FLIGHT_INTERVAL);
        }
        if (this.chunkUpdates < 1) {
            throw new IllegalArgumentException("Benchmark chunk updates must be positive");
        }
        if (this.holdFrames < 0 || this.holdFrames >= BURST_INTERVAL) {
            throw new IllegalArgumentException("Benchmark upload hold must be between 0 and " + (BURST_INTERVAL - 1) + " frames");
        }
        for (String mode : order.split(",", -1)) {
            if (!mode.equals("on") && !mode.equals("off")) {
                throw new IllegalArgumentException("Unknown chunk upload budget mode: " + mode);
            }
            this.trials.add(new Trial(mode, this.sampleFrames));
        }
    }

    public static ChunkRenderBenchmark startIfRequested(Minecraft minecraft) throws IOException {
        String order = System.getProperty("mcp.chunkBenchmark");
        if (order == null) {
            return null;
        }

        ChunkRenderBenchmark benchmark = new ChunkRenderBenchmark(minecraft, order);
        benchmark.writeAllocationSample();
        benchmark.startWorld();
        active = benchmark;
        return benchmark;
    }

    private void startWorld() {
        GameSettings settings = this.minecraft.gameSettings;
        settings.renderDistanceChunks = 12;
        settings.useVbo = this.useVbo;
        settings.ofRenderRegions = this.useVbo;
        settings.ofChunkUpdates = this.chunkUpdates;
        settings.ofChunkUpdatesDynamic = false;
        settings.enableVsync = false;
        settings.limitFramerate = (int)GameSettings.Options.FRAMERATE_LIMIT.getValueMax();
        settings.pauseOnLostFocus = false;
        settings.snooperEnabled = false;
        settings.hideGUI = true;
        settings.difficulty = EnumDifficulty.PEACEFUL;
        GameWindow.setVSyncEnabled(false);
        if (this.useVbo && !OpenGlHelper.useVbo()) {
            throw new IllegalStateException("Chunk benchmark requires VBO and render region support");
        }

        this.worldLoadStartUptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
        this.worldLoadStart = System.nanoTime();
        this.minecraft.launchIntegratedServer("benchmark", "Chunk benchmark",
            new WorldSettings(SEED, WorldSettings.GameType.CREATIVE, true, false, WorldType.DEFAULT));
    }

    public void beforeRender(long frameStart) throws IOException {
        EntityPlayerSP player = this.minecraft.thePlayer;
        if (player == null || this.minecraft.theWorld == null) {
            if (System.nanoTime() - this.startTime > 90_000_000_000L) {
                throw new IllegalStateException("The benchmark could not join the single-player world");
            }
            return;
        }

        if (!this.joinedWorld) {
            this.joinedWorld = true;
            long worldLoadNanos = System.nanoTime() - this.worldLoadStart;
            long worldReadyUptimeMs = ManagementFactory.getRuntimeMXBean().getUptime();
            if (Boolean.getBoolean("mcp.chunkBenchmark.shaders") && !Config.isShaders()) {
                throw new IllegalStateException("The requested benchmark shader pack did not activate");
            }
            String renderer = GL11.glGetString(GL11.GL_RENDERER);
            System.out.println("Chunk benchmark renderer: " + renderer);
            Files.write(this.outputDirectory.resolve("environment.txt"), Arrays.asList(
                "Renderer: " + renderer,
                "OpenGL: " + GL11.glGetString(GL11.GL_VERSION),
                "Framebuffer: " + GameWindow.getFramebufferWidth() + "x" + GameWindow.getFramebufferHeight(),
                "Shaders active: " + Config.isShaders(),
                "Chunk updates: " + this.chunkUpdates,
                "Upload hold frames: " + this.holdFrames,
                "Route: " + (this.flight ? "flight" : "fixed"),
                "VBO: " + OpenGlHelper.useVbo(),
                "Seed: " + SEED,
                "Camera: " + CAMERA,
                "World load start (JVM uptime ms): " + this.worldLoadStartUptimeMs,
                "World ready (JVM uptime ms): " + worldReadyUptimeMs,
                "World load (ns): " + worldLoadNanos,
                "Java: " + System.getProperty("java.version")
            ), StandardCharsets.UTF_8);
        }
        player.capabilities.isFlying = true;
        player.setVelocity(0.0, 0.0, 0.0);
        double cameraX = CAMERA.getX() + 0.5;
        if (this.flight) {
            cameraX += 120.0 * Math.sin(Math.floorMod(this.frame, FLIGHT_INTERVAL) * (2.0 * Math.PI / FLIGHT_INTERVAL));
        }
        player.setPositionAndRotation(cameraX, CAMERA.getY(), CAMERA.getZ() + 0.5, 0.0F, 24.0F);
        player.lastTickPosX = player.posX;
        player.lastTickPosY = player.posY;
        player.lastTickPosZ = player.posZ;
        this.minecraft.gameSettings.ofChunkUploadBudget = this.trials.get(this.trialIndex).mode.equals("on");

        if (this.frame % BURST_INTERVAL == 0) {
            int x = (int)Math.floor(cameraX);
            this.minecraft.renderGlobal.markBlockRangeForRenderUpdate(
                x - 96, 32, CAMERA.getZ() + 16,
                x + 96, 111, CAMERA.getZ() + 143
            );
        }

        this.frameStart = frameStart;
        this.frameInWorld = true;
        this.sampling = this.frame >= 0;
    }

    public static ChunkRenderBenchmark rendering() {
        ChunkRenderBenchmark benchmark = active;
        return benchmark != null && benchmark.minecraft.isCallingFromMinecraftThread() && benchmark.frameInWorld ? benchmark : null;
    }

    public boolean isSampling() {
        return this.sampling;
    }

    public static ChunkRenderBenchmark sampling() {
        ChunkRenderBenchmark benchmark = rendering();
        return benchmark != null && benchmark.sampling ? benchmark : null;
    }

    public void record(Metric metric, long value) {
        this.trials.get(this.trialIndex).metrics[metric.ordinal()][this.frame] += value;
    }

    public boolean holdsUploads() {
        return Math.floorMod(this.frame, BURST_INTERVAL) < this.holdFrames;
    }

    public void recordUploads(long nanos, int jobs, int before, int after) {
        Trial trial = this.trials.get(this.trialIndex);
        trial.uploadTimes[this.frame] += nanos;
        trial.uploadJobs[this.frame] += jobs;
        trial.pendingBefore[this.frame] = Math.max(trial.pendingBefore[this.frame], before);
        trial.pendingAfter[this.frame] = after;
    }

    public void afterFrame(long frameEnd) throws IOException {
        if (!this.frameInWorld) {
            return;
        }
        if (this.sampling) {
            this.trials.get(this.trialIndex).frameTimes[this.frame] = frameEnd - this.frameStart;
        }
        this.frameInWorld = false;
        this.sampling = false;
        if (++this.frame == this.sampleFrames) {
            this.minecraft.renderGlobal.validateVboRegions();
            Trial trial = this.trials.get(this.trialIndex);
            long totalUploads = Arrays.stream(trial.uploadJobs).sum();
            if (totalUploads == 0L) {
                throw new IllegalStateException("The benchmark did not exercise asynchronous chunk uploads");
            }
            System.out.println(trial.summary(this.trialIndex + 1));
            this.frame = -WARMUP_FRAMES;
            if (++this.trialIndex == this.trials.size()) {
                this.writeResults();
                active = null;
                this.minecraft.shutdown();
            }
        }
    }

    private void writeAllocationSample() throws IOException {
        BufferPoolMXBean direct = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream()
            .filter(pool -> pool.getName().equals("direct")).findFirst()
            .orElseThrow(() -> new IllegalStateException("Direct buffer pool statistics unavailable"));
        List<RegionRenderCacheBuilder> builders = new ArrayList<>();
        long before = direct.getTotalCapacity();
        for (int i = 0; i < 8; i++) {
            builders.add(new RegionRenderCacheBuilder());
        }
        long lazy = direct.getTotalCapacity() - before;
        for (RegionRenderCacheBuilder builder : builders) {
            for (EnumWorldBlockLayer layer : EnumWorldBlockLayer.values()) {
                builder.getWorldRendererByLayer(layer);
            }
        }
        long allLayers = direct.getTotalCapacity() - before;
        Files.write(this.outputDirectory.resolve("chunk-buffers.csv"), Arrays.asList(
            "builders,lazy_direct_bytes,all_layers_direct_bytes", builders.size() + "," + lazy + "," + allLayers
        ), StandardCharsets.UTF_8);
    }

    private void writeResults() throws IOException {
        try (BufferedWriter summary = Files.newBufferedWriter(this.outputDirectory.resolve("chunk-summary.csv"));
             BufferedWriter frames = Files.newBufferedWriter(this.outputDirectory.resolve("chunk-frames.csv"))) {
            summary.write("trial,budget,frame_p50_ms,frame_p95_ms,frame_p99_ms,frames_above_16_67_ms,upload_p95_ms,upload_p99_ms,"
                + "upload_max_ms,uploads,pending_p95,pending_max,average_fps,low_5_fps,low_1_fps");
            summary.newLine();
            frames.write("trial,budget,frame,since_burst,frame_ns,upload_ns,uploads,pending_before,pending_after");
            for (Metric metric : METRICS) {
                frames.write("," + metric.name().toLowerCase(Locale.ROOT));
            }
            frames.newLine();
            for (int i = 0; i < this.trials.size(); i++) {
                Trial trial = this.trials.get(i);
                summary.write(trial.summary(i + 1));
                summary.newLine();
                for (int f = 0; f < this.sampleFrames; f++) {
                    frames.write((i + 1) + "," + trial.mode + "," + f + "," + (f % BURST_INTERVAL) + "," + trial.frameTimes[f]
                        + "," + trial.uploadTimes[f] + "," + trial.uploadJobs[f] + "," + trial.pendingBefore[f] + "," + trial.pendingAfter[f]);
                    for (long[] values : trial.metrics) {
                        frames.write("," + values[f]);
                    }
                    frames.newLine();
                }
            }
        }
    }

    public enum Metric {
        SCHEDULE_NS,
        SYNC_REBUILD_NS,
        COMPILE_CANCELS,
        REBUILD_LATENCY_NS,
        REBUILDS_UPLOADED,
        LAYER_LIST_NS,
        VBO_WRITE_NS,
        VBO_MOVE_NS,
        VBO_MOVE_BYTES,
        VBO_GROW_NS,
        VBO_GROW_BYTES
    }

    private static final class Trial {
        private final String mode;
        private final long[] frameTimes;
        private final long[] uploadTimes;
        private final long[] uploadJobs;
        private final long[] pendingBefore;
        private final long[] pendingAfter;
        private final long[][] metrics;

        private Trial(String mode, int samples) {
            this.mode = mode;
            this.frameTimes = new long[samples];
            this.uploadTimes = new long[samples];
            this.uploadJobs = new long[samples];
            this.pendingBefore = new long[samples];
            this.pendingAfter = new long[samples];
            this.metrics = new long[METRICS.length][samples];
        }

        private String summary(int number) {
            long[] frame = sorted(this.frameTimes);
            long[] upload = sorted(this.uploadTimes);
            long[] pending = sorted(this.pendingAfter);
            return String.format(Locale.ROOT, "%d,%s,%.3f,%.3f,%.3f,%d,%.3f,%.3f,%.3f,%d,%d,%d,%.3f,%.3f,%.3f", number, this.mode,
                percentile(frame, 0.50) / 1e6, percentile(frame, 0.95) / 1e6, percentile(frame, 0.99) / 1e6,
                Arrays.stream(frame).filter(nanos -> nanos > 16_666_667L).count(),
                percentile(upload, 0.95) / 1e6, percentile(upload, 0.99) / 1e6, upload[upload.length - 1] / 1e6,
                Arrays.stream(this.uploadJobs).sum(), percentile(pending, 0.95), pending[pending.length - 1],
                slowestFps(frame, 1.0), slowestFps(frame, 0.05), slowestFps(frame, 0.01));
        }

        private static long[] sorted(long[] samples) {
            long[] sorted = samples.clone();
            Arrays.sort(sorted);
            return sorted;
        }

        private static long percentile(long[] sorted, double percentile) {
            return sorted[(int)Math.ceil(sorted.length * percentile) - 1];
        }

        private static double slowestFps(long[] sorted, double fraction) {
            int count = (int)Math.ceil(sorted.length * fraction);
            long nanos = 0L;
            for (int i = sorted.length - count; i < sorted.length; i++) {
                nanos += sorted[i];
            }
            return count * 1e9 / nanos;
        }
    }
}
