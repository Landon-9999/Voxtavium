/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.benchmark;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.option.OptionSet;
import net.irisshaders.iris.shaderpack.option.values.OptionValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.entity.Entity;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.common.ForgeVersion;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.ModContainer;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import org.taumc.celeritas.impl.util.PlatformUtil;

import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.jar.JarFile;

public final class BenchmarkRecorder implements GpuProfiler.RawFrameSink {
    public static final int DEFAULT_WARMUP_FRAMES = 3_600;
    public static final int DEFAULT_CAPTURE_FRAMES = 3_600;
    public static final int MAX_FRAMES = 1_000_000;

    private static final int FLAG_INVALID = 1;
    private static final int FLAG_GUI_OPEN = 1 << 1;
    private static final int FLAG_DEBUG_OPEN = 1 << 2;
    private static final int FLAG_WORLD_MISSING = 1 << 3;
    private static final int FLAG_TOGGLE_CHANGED = 1 << 4;
    private static final int FLAG_RENDERER_RELOAD = 1 << 5;
    private static final int FLAG_GPU_DROPPED = 1 << 6;
    private static final int MAX_GPU_DRAIN_FRAMES = 600;
    private static final int GPU_SECTION_COUNT = GpuProfiler.Section.values().length;
    private static final int GPU_COUNTER_COUNT = GpuProfiler.Counter.values().length;
    private static final String[] WORK_COUNTER_NAMES = {
            "visible_sections",
            "total_sections",
            "completed_builds_pending_upload",
            "scheduled_build_jobs",
            "busy_build_threads",
            "important_rebuild_queue",
            "rebuild_queue",
            "initial_build_queue",
            "important_sort_queue",
            "sort_queue",
            "additional_rebuilds_pending"
    };
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter
            .ofPattern("uuuuMMdd-HHmmss", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final BenchmarkRecorder INSTANCE = new BenchmarkRecorder();

    private enum State {
        IDLE,
        ARMED,
        WARMUP,
        CAPTURE,
        DRAINING,
        EXPORTING
    }

    private State state = State.IDLE;
    private String scenario;
    private int warmupTarget;
    private int captureTarget;
    private int warmupCompleted;
    private int captureCompleted;
    private int currentCaptureFrame = -1;
    private int drainFrames;
    private int gpuResolvedCount;
    private int gpuDroppedCount;
    private boolean restoreGpuStats;
    private long loopStart;
    private long worldStart;
    private boolean worldActive;
    private Instant startedAt;
    private Path outputPath;
    private JsonObject startMetadata;
    private JsonElement startCeleritasConfiguration;
    private JsonElement startShaderConfiguration;
    private long[] totalFrameNanoseconds;
    private long[] worldFrameNanoseconds;
    private long[] gpuSectionNanoseconds;
    private int[] gpuCounters;
    private int[] workCounters;
    private int[] frameFlags;
    private boolean[] gpuResolved;
    private boolean[] gpuDropped;

    private BenchmarkRecorder() {
    }

    public static void start(String scenario, int warmupFrames, int captureFrames) {
        INSTANCE.startCapture(scenario, warmupFrames, captureFrames);
    }

    public static void cancel() {
        INSTANCE.cancelCapture();
    }

    public static boolean isActive() {
        return INSTANCE.state != State.IDLE;
    }

    public static String getStatus() {
        return INSTANCE.status();
    }

    public static void onGameLoopStart() {
        INSTANCE.beginGameLoop();
    }

    public static void onGameLoopEnd() {
        INSTANCE.endGameLoop();
    }

    public static void onWorldRenderStart() {
        INSTANCE.beginWorldRender();
    }

    public static void onWorldRenderEnd() {
        INSTANCE.endWorldRender();
    }

    public static long getGpuFrameIndex() {
        return INSTANCE.state == State.CAPTURE ? INSTANCE.currentCaptureFrame : -1L;
    }

    public static void markToggleChange() {
        INSTANCE.markFrame(FLAG_TOGGLE_CHANGED);
    }

    public static void markRendererReload() {
        INSTANCE.markFrame(FLAG_RENDERER_RELOAD);
    }

    private void startCapture(String requestedScenario, int warmupFrames, int captureFrames) {
        if (this.state != State.IDLE) {
            throw new IllegalStateException("A benchmark is already active");
        }
        Minecraft client = Minecraft.getMinecraft();
        if (client.world == null || client.player == null) {
            throw new IllegalStateException("Join a world before starting a benchmark");
        }
        if (requestedScenario == null || requestedScenario.isBlank()) {
            throw new IllegalArgumentException("Scenario label cannot be empty");
        }
        if (warmupFrames < 0 || warmupFrames > MAX_FRAMES || captureFrames < 1 || captureFrames > MAX_FRAMES) {
            throw new IllegalArgumentException("Warmup must be 0-" + MAX_FRAMES + " frames and capture must be 1-" + MAX_FRAMES + " frames");
        }

        this.scenario = sanitizeScenario(requestedScenario);
        this.warmupTarget = warmupFrames;
        this.captureTarget = captureFrames;
        this.warmupCompleted = 0;
        this.captureCompleted = 0;
        this.currentCaptureFrame = -1;
        this.drainFrames = 0;
        this.gpuResolvedCount = 0;
        this.gpuDroppedCount = 0;
        this.startedAt = Instant.now();
        this.totalFrameNanoseconds = new long[captureFrames];
        this.worldFrameNanoseconds = new long[captureFrames];
        this.gpuSectionNanoseconds = new long[captureFrames * GPU_SECTION_COUNT];
        this.gpuCounters = new int[captureFrames * GPU_COUNTER_COUNT];
        this.workCounters = new int[captureFrames * RenderSectionManager.BENCHMARK_COUNTER_COUNT];
        this.frameFlags = new int[captureFrames];
        this.gpuResolved = new boolean[captureFrames];
        this.gpuDropped = new boolean[captureFrames];
        Arrays.fill(this.workCounters, -1);
        this.startCeleritasConfiguration = captureCeleritasConfiguration();
        this.startShaderConfiguration = captureShaderConfiguration();
        this.restoreGpuStats = GpuProfiler.isEnabled();
        this.startMetadata = captureMetadata();
        this.outputPath = createOutputPath(this.scenario, this.startedAt);
        if (this.restoreGpuStats) {
            GpuProfiler.setEnabled(false);
        }
        this.state = State.ARMED;
    }

    private void cancelCapture() {
        if (this.state == State.IDLE) {
            throw new IllegalStateException("No benchmark is active");
        }
        if (this.state == State.CAPTURE || this.state == State.DRAINING) {
            GpuProfiler.setRawFrameSink(null);
        }
        restoreGpuStats();
        clear();
    }

    private void beginGameLoop() {
        if (this.state == State.ARMED) {
            if (this.warmupTarget == 0) {
                beginCapturePhase();
            } else {
                this.state = State.WARMUP;
            }
        }

        if (this.state == State.WARMUP || this.state == State.CAPTURE) {
            this.loopStart = System.nanoTime();
        }
        if (this.state == State.CAPTURE) {
            this.currentCaptureFrame = this.captureCompleted;
            Minecraft client = Minecraft.getMinecraft();
            int flags = 0;
            if (client.world == null || client.player == null) {
                flags |= FLAG_INVALID | FLAG_WORLD_MISSING;
            }
            if (client.currentScreen != null) {
                flags |= FLAG_INVALID | FLAG_GUI_OPEN;
            }
            if (client.gameSettings.showDebugInfo) {
                flags |= FLAG_INVALID | FLAG_DEBUG_OPEN;
            }
            this.frameFlags[this.currentCaptureFrame] = flags;
            this.worldFrameNanoseconds[this.currentCaptureFrame] = 0L;
            this.worldActive = false;
        }
    }

    private void endGameLoop() {
        if (this.state == State.WARMUP) {
            this.warmupCompleted++;
            if (this.warmupCompleted >= this.warmupTarget) {
                beginCapturePhase();
            }
            return;
        }

        if (this.state == State.CAPTURE) {
            int frame = this.currentCaptureFrame;
            if (frame < 0 || frame >= this.captureTarget) {
                return;
            }
            this.totalFrameNanoseconds[frame] = Math.max(0L, System.nanoTime() - this.loopStart);
            if (this.worldActive) {
                this.worldFrameNanoseconds[frame] = Math.max(0L, System.nanoTime() - this.worldStart);
                this.worldActive = false;
            }
            writeWorkCounters(frame);
            this.captureCompleted++;
            this.currentCaptureFrame = -1;
            if (this.captureCompleted >= this.captureTarget) {
                GpuProfiler.setRawFrameSink(null);
                this.state = State.DRAINING;
            }
            return;
        }

        if (this.state == State.DRAINING) {
            this.drainFrames++;
            if (this.gpuResolvedCount + this.gpuDroppedCount >= this.captureTarget
                    || this.drainFrames >= MAX_GPU_DRAIN_FRAMES) {
                exportCapture();
            }
        }
    }

    private void beginCapturePhase() {
        GpuProfiler.setRawFrameSink(this);
        this.state = State.CAPTURE;
    }

    private void beginWorldRender() {
        if (this.state == State.CAPTURE && this.currentCaptureFrame >= 0) {
            this.worldStart = System.nanoTime();
            this.worldActive = true;
        }
    }

    private void endWorldRender() {
        if (this.state == State.CAPTURE && this.worldActive && this.currentCaptureFrame >= 0) {
            this.worldFrameNanoseconds[this.currentCaptureFrame] = Math.max(0L, System.nanoTime() - this.worldStart);
            this.worldActive = false;
        }
    }

    private void markFrame(int flag) {
        if (this.state == State.CAPTURE && this.currentCaptureFrame >= 0) {
            this.frameFlags[this.currentCaptureFrame] |= FLAG_INVALID | flag;
        }
    }

    private void writeWorkCounters(int frame) {
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer != null && renderer.getRenderSectionManager() != null) {
            renderer.getRenderSectionManager().writeBenchmarkCounters(
                    this.workCounters,
                    frame * RenderSectionManager.BENCHMARK_COUNTER_COUNT);
        }
    }

    @Override
    public void onGpuSection(long frameIndex, int sectionIndex, long nanoseconds) {
        int frame = (int) frameIndex;
        if (!acceptGpuFrame(frame) || sectionIndex < 0 || sectionIndex >= GPU_SECTION_COUNT) {
            return;
        }
        this.gpuSectionNanoseconds[frame * GPU_SECTION_COUNT + sectionIndex] += nanoseconds;
    }

    @Override
    public void onGpuCounter(long frameIndex, int counterIndex, int value) {
        int frame = (int) frameIndex;
        if (!acceptGpuFrame(frame) || counterIndex < 0 || counterIndex >= GPU_COUNTER_COUNT) {
            return;
        }
        this.gpuCounters[frame * GPU_COUNTER_COUNT + counterIndex] = value;
    }

    @Override
    public void onGpuFrameResolved(long frameIndex) {
        int frame = (int) frameIndex;
        if (!acceptGpuFrame(frame) || this.gpuResolved[frame] || this.gpuDropped[frame]) {
            return;
        }
        this.gpuResolved[frame] = true;
        this.gpuResolvedCount++;
    }

    @Override
    public void onGpuFrameDropped(long frameIndex) {
        int frame = (int) frameIndex;
        if (!acceptGpuFrame(frame) || this.gpuResolved[frame] || this.gpuDropped[frame]) {
            return;
        }
        this.gpuDropped[frame] = true;
        this.frameFlags[frame] |= FLAG_GPU_DROPPED;
        this.gpuDroppedCount++;
    }

    private boolean acceptGpuFrame(int frame) {
        return this.state != State.IDLE && frame >= 0 && frame < this.captureTarget;
    }

    private void exportCapture() {
        this.state = State.EXPORTING;
        try {
            Files.createDirectories(this.outputPath.getParent());
            Path temporary = this.outputPath.resolveSibling(this.outputPath.getFileName() + ".tmp");
            try (BufferedWriter buffered = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8);
                    JsonWriter writer = new JsonWriter(buffered)) {
                writer.setIndent("  ");
                writeResult(writer);
            }
            try {
                Files.move(temporary, this.outputPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, this.outputPath, StandardCopyOption.REPLACE_EXISTING);
            }
            notifyPlayer("Celeritas benchmark saved to " + this.outputPath.toAbsolutePath());
        } catch (IOException | RuntimeException exception) {
            CeleritasVintage.logger().error("Failed to export Celeritas benchmark", exception);
            notifyPlayer("Celeritas benchmark export failed: " + exception.getMessage());
        } finally {
            restoreGpuStats();
            clear();
        }
    }

    private void writeResult(JsonWriter writer) throws IOException {
        JsonElement endCeleritasConfiguration = captureCeleritasConfiguration();
        JsonElement endShaderConfiguration = captureShaderConfiguration();
        writer.beginObject();
        writer.name("schema_version").value(1);
        writer.name("scenario").value(this.scenario);
        writer.name("started_at_utc").value(this.startedAt.toString());
        writer.name("completed_at_utc").value(Instant.now().toString());
        writer.name("warmup_frames").value(this.warmupCompleted);
        writer.name("capture_frames").value(this.captureCompleted);
        writer.name("metadata");
        GSON.toJson(this.startMetadata, writer);
        writer.name("end_context");
        GSON.toJson(captureSceneContext(), writer);
        writer.name("configuration_changed").value(!this.startCeleritasConfiguration.equals(endCeleritasConfiguration));
        writer.name("shader_configuration_changed").value(!this.startShaderConfiguration.equals(endShaderConfiguration));
        writer.name("end_celeritas_configuration");
        GSON.toJson(endCeleritasConfiguration, writer);
        writer.name("end_shader_configuration");
        GSON.toJson(endShaderConfiguration, writer);
        writeNames(writer);
        writeSummary(writer);
        writer.name("frames").beginArray();
        for (int frame = 0; frame < this.captureCompleted; frame++) {
            writer.beginObject();
            writer.name("index").value(frame);
            writer.name("total_ns").value(this.totalFrameNanoseconds[frame]);
            writer.name("world_ns").value(this.worldFrameNanoseconds[frame]);
            writer.name("flags").value(this.frameFlags[frame]);
            writer.name("gpu_resolved").value(this.gpuResolved[frame]);
            writer.name("gpu_ns").beginArray();
            int gpuOffset = frame * GPU_SECTION_COUNT;
            for (int section = 0; section < GPU_SECTION_COUNT; section++) {
                writer.value(this.gpuSectionNanoseconds[gpuOffset + section]);
            }
            writer.endArray();
            writer.name("gpu_counters").beginArray();
            int gpuCounterOffset = frame * GPU_COUNTER_COUNT;
            for (int counter = 0; counter < GPU_COUNTER_COUNT; counter++) {
                writer.value(this.gpuCounters[gpuCounterOffset + counter]);
            }
            writer.endArray();
            writer.name("work_counters").beginArray();
            int workOffset = frame * RenderSectionManager.BENCHMARK_COUNTER_COUNT;
            for (int counter = 0; counter < RenderSectionManager.BENCHMARK_COUNTER_COUNT; counter++) {
                writer.value(this.workCounters[workOffset + counter]);
            }
            writer.endArray();
            writer.endObject();
        }
        writer.endArray();
        writer.endObject();
    }

    private void writeNames(JsonWriter writer) throws IOException {
        writer.name("gpu_sections").beginArray();
        for (GpuProfiler.Section section : GpuProfiler.Section.values()) {
            writer.value(section.name().toLowerCase(Locale.ROOT));
        }
        writer.endArray();
        writer.name("gpu_counters").beginArray();
        for (GpuProfiler.Counter counter : GpuProfiler.Counter.values()) {
            writer.value(counter.name().toLowerCase(Locale.ROOT));
        }
        writer.endArray();
        writer.name("work_counters").beginArray();
        for (String counter : WORK_COUNTER_NAMES) {
            writer.value(counter);
        }
        writer.endArray();
        writer.name("frame_flags").beginObject();
        writer.name("invalid").value(FLAG_INVALID);
        writer.name("gui_open").value(FLAG_GUI_OPEN);
        writer.name("debug_open").value(FLAG_DEBUG_OPEN);
        writer.name("world_missing").value(FLAG_WORLD_MISSING);
        writer.name("toggle_changed").value(FLAG_TOGGLE_CHANGED);
        writer.name("renderer_reload").value(FLAG_RENDERER_RELOAD);
        writer.name("gpu_dropped").value(FLAG_GPU_DROPPED);
        writer.endObject();
    }

    private void writeSummary(JsonWriter writer) throws IOException {
        long[] sorted = copyValidFrameTimes();
        Arrays.sort(sorted);
        writer.name("summary").beginObject();
        writer.name("capture_duration_ns").value(sum(this.totalFrameNanoseconds, this.captureCompleted));
        writer.name("valid_frames").value(sorted.length);
        writer.name("valid_capture_duration_ns").value(sum(sorted, sorted.length));
        writer.name("median_ms").value(nanosecondsToMilliseconds(percentile(sorted, 0.50D)));
        writer.name("p95_ms").value(nanosecondsToMilliseconds(percentile(sorted, 0.95D)));
        writer.name("p99_ms").value(nanosecondsToMilliseconds(percentile(sorted, 0.99D)));
        writer.name("slowest_one_percent_ms").value(nanosecondsToMilliseconds(slowestOnePercent(sorted)));
        writer.name("frames_over_16_67_ms").value(countOver(sorted, sorted.length, 16_670_000L));
        writer.name("frames_over_33_33_ms").value(countOver(sorted, sorted.length, 33_330_000L));
        writer.name("frames_over_50_ms").value(countOver(sorted, sorted.length, 50_000_000L));
        writer.name("invalid_frames").value(countInvalidFrames());
        writer.name("gpu_resolved_frames").value(this.gpuResolvedCount);
        writer.name("gpu_dropped_frames").value(this.gpuDroppedCount);
        writer.name("gpu_unresolved_frames").value(Math.max(0, this.captureCompleted - this.gpuResolvedCount - this.gpuDroppedCount));
        writer.endObject();
    }

    private JsonObject captureMetadata() {
        Minecraft client = Minecraft.getMinecraft();
        JsonObject metadata = new JsonObject();
        metadata.addProperty("artifact_sha256", getArtifactSha256());
        metadata.addProperty("celeritas_version", CeleritasVintage.VERSION);
        metadata.addProperty("git_revision", System.getProperty("celeritas.benchmark.gitRevision",
                getArtifactManifestValue("Celeritas-Git-Revision")));
        metadata.addProperty("git_dirty", System.getProperty("celeritas.benchmark.gitDirty",
                getArtifactManifestValue("Celeritas-Git-Dirty")));
        metadata.addProperty("minecraft_version", Loader.MC_VERSION);
        metadata.addProperty("forge_version", ForgeVersion.getVersion());
        metadata.addProperty("java_version", System.getProperty("java.version"));
        metadata.addProperty("java_vm", System.getProperty("java.vm.name"));
        metadata.addProperty("java_vendor", System.getProperty("java.vendor"));
        metadata.addProperty("heap_initial_bytes", ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getInit());
        metadata.addProperty("heap_committed_bytes", Runtime.getRuntime().totalMemory());
        metadata.addProperty("heap_max_bytes", Runtime.getRuntime().maxMemory());
        metadata.add("garbage_collectors", captureGarbageCollectors());
        OperatingSystemMXBean operatingSystem = ManagementFactory.getOperatingSystemMXBean();
        metadata.addProperty("operating_system", operatingSystem.getName() + " " + operatingSystem.getVersion());
        metadata.addProperty("architecture", operatingSystem.getArch());
        metadata.addProperty("available_processors", operatingSystem.getAvailableProcessors());
        metadata.addProperty("cpu_model", System.getProperty("celeritas.benchmark.cpu", "not-recorded"));
        metadata.addProperty("power_profile", System.getProperty("celeritas.benchmark.powerProfile", "not-recorded"));
        metadata.addProperty("gpu_vendor", safeGlString(GL11.GL_VENDOR));
        metadata.addProperty("gpu_renderer", safeGlString(GL11.GL_RENDERER));
        metadata.addProperty("opengl_version", safeGlString(GL11.GL_VERSION));
        metadata.addProperty("resolution", client.displayWidth + "x" + client.displayHeight);
        metadata.addProperty("fullscreen", client.isFullScreen());
        metadata.addProperty("render_distance_chunks", client.gameSettings.renderDistanceChunks);
        metadata.addProperty("vsync", client.gameSettings.enableVsync);
        metadata.addProperty("fps_limit", client.gameSettings.limitFramerate);
        metadata.addProperty("third_person_view", client.gameSettings.thirdPersonView);
        metadata.addProperty("f3_open_at_start", client.gameSettings.showDebugInfo);
        metadata.add("scene", captureSceneContext());
        metadata.add("celeritas_configuration", this.startCeleritasConfiguration);
        metadata.add("shader_configuration", this.startShaderConfiguration);
        metadata.add("mods", captureMods());
        metadata.addProperty("live_gpu_stats_suspended", this.restoreGpuStats);
        return metadata;
    }

    private static JsonObject captureSceneContext() {
        Minecraft client = Minecraft.getMinecraft();
        JsonObject scene = new JsonObject();
        scene.addProperty("save_or_server", getSaveOrServer(client));
        if (client.world != null) {
            scene.addProperty("dimension", client.world.provider.getDimension());
            scene.addProperty("world_time", client.world.getWorldTime());
        }
        Entity camera = client.getRenderViewEntity();
        if (camera != null) {
            scene.addProperty("x", camera.posX);
            scene.addProperty("y", camera.posY);
            scene.addProperty("z", camera.posZ);
            scene.addProperty("yaw", camera.rotationYaw);
            scene.addProperty("pitch", camera.rotationPitch);
        }
        return scene;
    }

    private static JsonElement captureCeleritasConfiguration() {
        JsonObject configuration = new JsonObject();
        configuration.add("performance", GSON.toJsonTree(CeleritasVintage.options().performance));
        configuration.add("advanced", GSON.toJsonTree(CeleritasVintage.options().advanced));
        configuration.add("quality", GSON.toJsonTree(CeleritasVintage.options().quality));
        return configuration;
    }

    private static JsonElement captureShaderConfiguration() {
        JsonObject configuration = new JsonObject();
        configuration.addProperty("enabled", IrisCommon.getIrisConfig().areShadersEnabled());
        configuration.addProperty("pack", IrisCommon.getCurrentPackName());
        IrisCommon.getCurrentPack().ifPresent(pack -> {
            configuration.addProperty("profile", pack.getProfileInfo());
            configuration.add("options", captureShaderOptions(pack));
        });
        return configuration;
    }

    private static JsonObject captureShaderOptions(ShaderPack pack) {
        OptionSet set = pack.getShaderPackOptions().getOptionSet();
        OptionValues values = pack.getShaderPackOptions().getOptionValues();
        JsonObject options = new JsonObject();
        set.getBooleanOptions().keySet().stream().sorted()
                .forEach(name -> options.addProperty(name, values.getBooleanValueOrDefault(name)));
        set.getStringOptions().keySet().stream().sorted()
                .forEach(name -> options.addProperty(name, values.getStringValueOrDefault(name)));
        return options;
    }

    private static JsonArray captureMods() {
        JsonArray mods = new JsonArray();
        Loader.instance().getActiveModList().stream()
                .sorted(Comparator.comparing(ModContainer::getModId))
                .forEach(mod -> {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("id", mod.getModId());
                    entry.addProperty("name", mod.getName());
                    entry.addProperty("version", mod.getVersion());
                    mods.add(entry);
                });
        return mods;
    }

    private static JsonArray captureGarbageCollectors() {
        JsonArray collectors = new JsonArray();
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            collectors.add(collector.getName());
        }
        return collectors;
    }

    private static String getArtifactSha256() {
        ModContainer container = Loader.instance().getIndexedModList().get(CeleritasVintage.MODID);
        if (container == null || container.getSource() == null) {
            return "unavailable";
        }
        File source = container.getSource();
        if (!source.isFile()) {
            return "development-directory";
        }
        try (InputStream input = new BufferedInputStream(Files.newInputStream(source.toPath()))) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65_536];
            int length;
            while ((length = input.read(buffer)) >= 0) {
                digest.update(buffer, 0, length);
            }
            return toHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException exception) {
            return "unavailable:" + exception.getClass().getSimpleName();
        }
    }

    private static String getArtifactManifestValue(String key) {
        ModContainer container = Loader.instance().getIndexedModList().get(CeleritasVintage.MODID);
        if (container == null || container.getSource() == null || !container.getSource().isFile()) {
            return "not-recorded";
        }
        try (JarFile jar = new JarFile(container.getSource())) {
            if (jar.getManifest() == null) {
                return "not-recorded";
            }
            String value = jar.getManifest().getMainAttributes().getValue(key);
            return value == null ? "not-recorded" : value;
        } catch (IOException exception) {
            return "not-recorded";
        }
    }

    private static String getSaveOrServer(Minecraft client) {
        if (client.getIntegratedServer() != null) {
            return client.getIntegratedServer().getFolderName();
        }
        ServerData server = client.getCurrentServerData();
        return server == null ? "unknown" : server.serverIP;
    }

    private static String safeGlString(int name) {
        String value = GL11.glGetString(name);
        return value == null ? "unavailable" : value;
    }

    private static Path createOutputPath(String scenario, Instant time) {
        return PlatformUtil.getGameDir().toPath()
                .resolve("benchmark-results")
                .resolve("celeritas-" + FILE_TIME.format(time) + "-" + scenario + ".json");
    }

    private static String sanitizeScenario(String value) {
        String sanitized = value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-");
        sanitized = sanitized.replaceAll("^-+|-+$", "");
        if (sanitized.isEmpty()) {
            throw new IllegalArgumentException("Scenario label must contain a letter or number");
        }
        return sanitized.length() > 64 ? sanitized.substring(0, 64) : sanitized;
    }

    private String status() {
        return switch (this.state) {
            case IDLE -> "No Celeritas benchmark is active";
            case ARMED -> "Celeritas benchmark armed for the next frame";
            case WARMUP -> "Celeritas benchmark warmup " + this.warmupCompleted + "/" + this.warmupTarget + " frames";
            case CAPTURE -> "Celeritas benchmark capture " + this.captureCompleted + "/" + this.captureTarget + " frames";
            case DRAINING -> "Celeritas benchmark waiting for GPU results: "
                    + (this.gpuResolvedCount + this.gpuDroppedCount) + "/" + this.captureTarget + " frames";
            case EXPORTING -> "Celeritas benchmark is writing " + this.outputPath.toAbsolutePath();
        };
    }

    private void restoreGpuStats() {
        if (this.restoreGpuStats && !GpuProfiler.isEnabled()) {
            GpuProfiler.setEnabled(true);
        }
        this.restoreGpuStats = false;
    }

    private void clear() {
        this.state = State.IDLE;
        this.scenario = null;
        this.outputPath = null;
        this.startMetadata = null;
        this.startCeleritasConfiguration = null;
        this.startShaderConfiguration = null;
        this.totalFrameNanoseconds = null;
        this.worldFrameNanoseconds = null;
        this.gpuSectionNanoseconds = null;
        this.gpuCounters = null;
        this.workCounters = null;
        this.frameFlags = null;
        this.gpuResolved = null;
        this.gpuDropped = null;
        this.currentCaptureFrame = -1;
        this.worldActive = false;
    }

    private static long sum(long[] values, int length) {
        long result = 0L;
        for (int i = 0; i < length; i++) {
            result += values[i];
        }
        return result;
    }

    private static long percentile(long[] sorted, double percentile) {
        if (sorted.length == 0) {
            return 0L;
        }
        int index = Math.max(0, (int) Math.ceil(percentile * sorted.length) - 1);
        return sorted[Math.min(index, sorted.length - 1)];
    }

    private static long slowestOnePercent(long[] sorted) {
        if (sorted.length == 0) {
            return 0L;
        }
        int count = Math.max(1, (int) Math.ceil(sorted.length * 0.01D));
        long total = 0L;
        for (int i = sorted.length - count; i < sorted.length; i++) {
            total += sorted[i];
        }
        return total / count;
    }

    private static int countOver(long[] values, int length, long threshold) {
        int count = 0;
        for (int i = 0; i < length; i++) {
            if (values[i] > threshold) {
                count++;
            }
        }
        return count;
    }

    private int countInvalidFrames() {
        int count = 0;
        for (int i = 0; i < this.captureCompleted; i++) {
            if ((this.frameFlags[i] & FLAG_INVALID) != 0) {
                count++;
            }
        }
        return count;
    }

    private long[] copyValidFrameTimes() {
        long[] values = new long[this.captureCompleted - countInvalidFrames()];
        int index = 0;
        for (int frame = 0; frame < this.captureCompleted; frame++) {
            if ((this.frameFlags[frame] & FLAG_INVALID) == 0) {
                values[index++] = this.totalFrameNanoseconds[frame];
            }
        }
        return values;
    }

    private static double nanosecondsToMilliseconds(long nanoseconds) {
        return nanoseconds / 1_000_000.0D;
    }

    private static String toHex(byte[] bytes) {
        char[] characters = new char[bytes.length * 2];
        char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            characters[i * 2] = digits[value >>> 4];
            characters[i * 2 + 1] = digits[value & 0x0F];
        }
        return new String(characters);
    }

    private static void notifyPlayer(String message) {
        Minecraft client = Minecraft.getMinecraft();
        if (client.player != null) {
            client.player.sendMessage(new TextComponentString(message));
        }
    }
}
