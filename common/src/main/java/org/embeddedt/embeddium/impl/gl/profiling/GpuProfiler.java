/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.embeddedt.embeddium.impl.gl.profiling;

import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class GpuProfiler {
    public enum Section {
        GPU_FRAME,
        WORLD,
        TERRAIN,
        ENTITIES,
        BLOCK_ENTITIES,
        SHADOWS,
        SHADOW_TERRAIN,
        SHADOW_ENTITIES,
        SHADOW_BLOCK_ENTITIES,
        SHADER_BEGIN,
        SHADER_PREPARE,
        SHADER_DEFERRED,
        SHADER_COMPOSITE,
        SHADER_FINAL,
        SRP,
        TERRAIN_SOLID,
        TERRAIN_CUTOUT,
        TERRAIN_TRANSLUCENT,
        SHADOW_TERRAIN_SOLID,
        SHADOW_TERRAIN_CUTOUT,
        SHADOW_TERRAIN_TRANSLUCENT
    }

    public enum Counter {
        ENTITIES,
        BLOCK_ENTITIES,
        SHADOW_ENTITIES,
        SHADOW_BLOCK_ENTITIES,
        ENTITY_RENDER_STATE_BATCH_RESETS,
        ENTITY_RENDER_STATE_BATCH_HITS,
        SRP_RENDER_CALLS,
        SRP_BATCH_DRAWS,
        SRP_BATCH_FALLBACKS,
        SRP_PERSISTENT_UPLOADS,
        SRP_LEGACY_UPLOADS,
        SRP_CACHE_HITS,
        SRP_CACHE_BUILDS,
        SRP_SHARED_MESH_HITS,
        SRP_POSE_CACHE_HITS,
        SRP_GEOMETRY_BYTES,
        SRP_POSE_BYTES,
        SRP_POSE_MATRICES,
        TERRAIN_SOLID_TRIANGLES,
        TERRAIN_CUTOUT_TRIANGLES,
        TERRAIN_TRANSLUCENT_TRIANGLES,
        SHADOW_SOLID_TRIANGLES,
        SHADOW_CUTOUT_TRIANGLES,
        SHADOW_TRANSLUCENT_TRIANGLES,
        SRP_SHADER_BATCH_DRAWS,
        SRP_SHADER_BATCH_VERTICES,
        SHADOW_CAMERA_SECTION_TRIANGLES,
        SHADOW_VOXEL_ONLY_TRIANGLES,
        SHADOW_EXTRA_CASTER_TRIANGLES,
        SHADOW_OTHER_TRIANGLES,
        SHADOW_COVERAGE_MISMATCHES
    }

    public interface RawFrameSink {
        void onGpuSection(long frameIndex, int sectionIndex, long nanoseconds);

        void onGpuCounter(long frameIndex, int counterIndex, int value);

        void onGpuFrameResolved(long frameIndex);

        void onGpuFrameDropped(long frameIndex);
    }

    private static final class Event {
        final Section section;
        final int startQuery;
        final int endQuery;

        Event(Section section, int startQuery, int endQuery) {
            this.section = section;
            this.startQuery = startQuery;
            this.endQuery = endQuery;
        }
    }

    private static final class Frame {
        private final List<Event> events = new ArrayList<>();
        private final int[] counterTotals = new int[Counter.values().length];
        private final EnumMap<Counter, Map<String, Integer>> idCounters;
        private final RawFrameSink rawSink;
        private final long frameIndex;
        private final boolean liveStats;

        private Frame(RawFrameSink rawSink, long frameIndex, boolean liveStats) {
            this.rawSink = rawSink;
            this.frameIndex = frameIndex;
            this.liveStats = liveStats;
            this.idCounters = liveStats ? new EnumMap<>(Counter.class) : null;
        }
    }

    private static final int MAX_PENDING_FRAMES = 12;
    private static final double AVERAGE_WEIGHT = 0.2D;
    private static final Section[] SECTIONS = Section.values();
    private static final Counter[] COUNTERS = Counter.values();
    private static final int[] LAST_TOTALS = new int[COUNTERS.length];
    private static final ArrayDeque<Frame> PENDING_FRAMES = new ArrayDeque<>();
    private static final ArrayDeque<Integer> AVAILABLE_QUERIES = new ArrayDeque<>();
    private static final EnumMap<Section, Integer> ACTIVE_QUERIES = new EnumMap<>(Section.class);
    private static final EnumMap<Section, Double> AVERAGE_TIMES = new EnumMap<>(Section.class);
    private static final EnumMap<Counter, Map<String, Integer>> LAST_COUNTERS = new EnumMap<>(Counter.class);
    private static final long[] RESOLVE_TOTALS = new long[SECTIONS.length];

    private static boolean enabled;
    private static boolean hasResults;
    private static Frame currentFrame;
    private static RawFrameSink rawFrameSink;

    private GpuProfiler() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isProfiling() {
        return enabled || rawFrameSink != null;
    }

    public static boolean areIdCountersEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean enabled) {
        if (GpuProfiler.enabled == enabled) {
            return;
        }

        discardAll();
        AVERAGE_TIMES.clear();
        LAST_COUNTERS.clear();
        Arrays.fill(LAST_TOTALS, 0);
        hasResults = false;
        GpuProfiler.enabled = enabled;
    }

    public static void beginFrame() {
        beginFrame(-1L);
    }

    public static void beginFrame(long frameIndex) {
        resolvePendingFrames();

        if (!isProfiling()) {
            return;
        }

        if (currentFrame != null) {
            discardFrame(currentFrame, true);
            discardActiveQueries();
        }

        currentFrame = new Frame(rawFrameSink, frameIndex, enabled);
    }

    public static void endFrame() {
        if (currentFrame == null) {
            return;
        }

        for (Section section : SECTIONS) {
            if (ACTIVE_QUERIES.containsKey(section)) {
                finish(section);
            }
        }

        if (!currentFrame.events.isEmpty()) {
            PENDING_FRAMES.addLast(currentFrame);
        }

        currentFrame = null;

        while (PENDING_FRAMES.size() > MAX_PENDING_FRAMES) {
            discardFrame(PENDING_FRAMES.removeFirst(), true);
        }
    }

    public static void start(Section section) {
        if (currentFrame == null || ACTIVE_QUERIES.containsKey(section)) {
            return;
        }

        int query = acquireQuery();
        GL33C.glQueryCounter(query, GL33C.GL_TIMESTAMP);
        ACTIVE_QUERIES.put(section, query);
    }

    public static void finish(Section section) {
        if (currentFrame == null) {
            return;
        }

        Integer startQuery = ACTIVE_QUERIES.remove(section);
        if (startQuery == null) {
            return;
        }

        int endQuery = acquireQuery();
        GL33C.glQueryCounter(endQuery, GL33C.GL_TIMESTAMP);
        currentFrame.events.add(new Event(section, startQuery, endQuery));
    }

    public static void count(Counter counter, String id) {
        if (currentFrame == null) {
            return;
        }

        currentFrame.counterTotals[counter.ordinal()]++;
        if (currentFrame.idCounters != null && id != null && !id.isEmpty()) {
            currentFrame.idCounters
                    .computeIfAbsent(counter, unused -> new HashMap<>())
                    .merge(id, 1, Integer::sum);
        }
    }

    public static void add(Counter counter, int amount) {
        if (currentFrame != null) currentFrame.counterTotals[counter.ordinal()] += amount;
    }

    public static void count(Counter counter) {
        if (currentFrame != null) {
            currentFrame.counterTotals[counter.ordinal()]++;
        }
    }

    public static void setRawFrameSink(RawFrameSink sink) {
        if (currentFrame != null) {
            throw new IllegalStateException("Cannot change the raw GPU sink during a GPU frame");
        }
        rawFrameSink = sink;
    }

    public static List<String> getDebugStrings() {
        if (!enabled) {
            return List.of();
        }

        List<String> lines = new ArrayList<>();
        lines.add("GPU timings (asynchronous average)");

        if (!hasResults) {
            lines.add("Waiting for GPU results...");
            return lines;
        }

        lines.add("GPU frame: " + formatTime(Section.GPU_FRAME) + " ms");
        lines.add("World: " + formatTime(Section.WORLD) + " ms");
        lines.add("Camera: terrain " + formatTime(Section.TERRAIN)
                + ", entities " + formatTime(Section.ENTITIES)
                + ", block entities " + formatTime(Section.BLOCK_ENTITIES) + " ms");
        lines.add("Shadows: total " + formatTime(Section.SHADOWS)
                + ", terrain " + formatTime(Section.SHADOW_TERRAIN)
                + ", entities " + formatTime(Section.SHADOW_ENTITIES)
                + ", block entities " + formatTime(Section.SHADOW_BLOCK_ENTITIES) + " ms");
        lines.add("Camera terrain GPU: solid " + formatTime(Section.TERRAIN_SOLID)
                + ", cutout " + formatTime(Section.TERRAIN_CUTOUT)
                + ", translucent " + formatTime(Section.TERRAIN_TRANSLUCENT) + " ms");
        lines.add("Shadow terrain GPU: solid " + formatTime(Section.SHADOW_TERRAIN_SOLID)
                + ", cutout " + formatTime(Section.SHADOW_TERRAIN_CUTOUT)
                + ", translucent " + formatTime(Section.SHADOW_TERRAIN_TRANSLUCENT) + " ms");
        lines.add("Shaders: begin " + formatTime(Section.SHADER_BEGIN)
                + ", prepare " + formatTime(Section.SHADER_PREPARE)
                + ", deferred " + formatTime(Section.SHADER_DEFERRED) + " ms");
        lines.add("Shaders: composite " + formatTime(Section.SHADER_COMPOSITE)
                + ", final " + formatTime(Section.SHADER_FINAL) + " ms");
        lines.add("Draws: entities " + getCount(Counter.ENTITIES)
                + " camera/" + getCount(Counter.SHADOW_ENTITIES) + " shadow"
                + ", block entities " + getCount(Counter.BLOCK_ENTITIES)
                + " camera/" + getCount(Counter.SHADOW_BLOCK_ENTITIES) + " shadow");
        addTriangleLine(lines, "Camera terrain input tris", Counter.TERRAIN_SOLID_TRIANGLES,
                Counter.TERRAIN_CUTOUT_TRIANGLES, Counter.TERRAIN_TRANSLUCENT_TRIANGLES);
        addTriangleLine(lines, "Shadow terrain input tris", Counter.SHADOW_SOLID_TRIANGLES,
                Counter.SHADOW_CUTOUT_TRIANGLES, Counter.SHADOW_TRANSLUCENT_TRIANGLES);
        lines.add(String.format(Locale.ROOT, "Shadow tris by section: camera %,d, voxel-only %,d, extra casters %,d, other %,d",
                getCount(Counter.SHADOW_CAMERA_SECTION_TRIANGLES), getCount(Counter.SHADOW_VOXEL_ONLY_TRIANGLES),
                getCount(Counter.SHADOW_EXTRA_CASTER_TRIANGLES), getCount(Counter.SHADOW_OTHER_TRIANGLES)));
        if (getCount(Counter.SHADOW_COVERAGE_MISMATCHES) != 0) {
            lines.add("Shadow coverage: " + getCount(Counter.SHADOW_COVERAGE_MISMATCHES) + " unmatched batches counted as other");
        }
        lines.add("Entity state batching: resets " + getCount(Counter.ENTITY_RENDER_STATE_BATCH_RESETS)
                + ", same-renderer hits " + getCount(Counter.ENTITY_RENDER_STATE_BATCH_HITS));
        lines.add("SRP batches: " + formatTime(Section.SRP) + " ms/frame, "
                + getCount(Counter.SRP_RENDER_CALLS) + " camera renders, "
                + getCount(Counter.SRP_BATCH_DRAWS) + " GPU batches, "
                + getCount(Counter.SRP_BATCH_FALLBACKS) + " fallback roots");
        lines.add("SRP shader batches: " + getCount(Counter.SRP_SHADER_BATCH_DRAWS)
                + ", streamed vertices " + getCount(Counter.SRP_SHADER_BATCH_VERTICES));
        lines.add("SRP cache: " + getCount(Counter.SRP_CACHE_BUILDS) + " builds, "
                + getCount(Counter.SRP_SHARED_MESH_HITS) + " shared meshes, "
                + getCount(Counter.SRP_POSE_CACHE_HITS) + " unchanged poses");
        lines.add("SRP bytes/frame: " + getCount(Counter.SRP_GEOMETRY_BYTES) + " geometry, "
                + getCount(Counter.SRP_POSE_BYTES) + " pose parameters");
        addTopLine(lines, "SRP fallback reasons", Counter.SRP_BATCH_FALLBACKS);
        addTopLine(lines, "SRP batch models", Counter.SRP_BATCH_DRAWS);
        lines.add("SRP uploads: " + getCount(Counter.SRP_PERSISTENT_UPLOADS)
                + " persistent, " + getCount(Counter.SRP_LEGACY_UPLOADS) + " legacy");
        addTopLine(lines, "Top entities", Counter.ENTITIES);
        addTopLine(lines, "Top shadow entities", Counter.SHADOW_ENTITIES);
        addTopLine(lines, "Top block entities", Counter.BLOCK_ENTITIES);
        addTopLine(lines, "Top shadow block entities", Counter.SHADOW_BLOCK_ENTITIES);
        return lines;
    }

    private static void resolvePendingFrames() {
        while (!PENDING_FRAMES.isEmpty()) {
            Frame frame = PENDING_FRAMES.peekFirst();
            Event lastEvent = frame.events.get(frame.events.size() - 1);
            if (GL32C.glGetQueryObjecti(lastEvent.endQuery, GL32C.GL_QUERY_RESULT_AVAILABLE) == 0) {
                return;
            }

            PENDING_FRAMES.removeFirst();
            Arrays.fill(RESOLVE_TOTALS, 0L);

            for (Event event : frame.events) {
                long start = GL33C.glGetQueryObjectui64(event.startQuery, GL32C.GL_QUERY_RESULT);
                long end = GL33C.glGetQueryObjectui64(event.endQuery, GL32C.GL_QUERY_RESULT);
                RESOLVE_TOTALS[event.section.ordinal()] += Math.max(0L, end - start);
                releaseQuery(event.startQuery);
                releaseQuery(event.endQuery);
            }

            if (frame.liveStats) {
                for (Section section : SECTIONS) {
                    double value = RESOLVE_TOTALS[section.ordinal()];
                    AVERAGE_TIMES.merge(section, value,
                            (previous, current) -> previous + (current - previous) * AVERAGE_WEIGHT);
                }

                System.arraycopy(frame.counterTotals, 0, LAST_TOTALS, 0, LAST_TOTALS.length);
                LAST_COUNTERS.clear();
                frame.idCounters.forEach((counter, values) -> LAST_COUNTERS.put(counter, Map.copyOf(values)));
                hasResults = true;
            }

            if (frame.rawSink != null) {
                for (Section section : SECTIONS) {
                    frame.rawSink.onGpuSection(frame.frameIndex, section.ordinal(), RESOLVE_TOTALS[section.ordinal()]);
                }
                for (Counter counter : COUNTERS) {
                    frame.rawSink.onGpuCounter(frame.frameIndex, counter.ordinal(), frame.counterTotals[counter.ordinal()]);
                }
                frame.rawSink.onGpuFrameResolved(frame.frameIndex);
            }
        }
    }

    private static String formatTime(Section section) {
        return String.format(Locale.ROOT, "%.2f", AVERAGE_TIMES.getOrDefault(section, 0.0D) / 1_000_000.0D);
    }

    private static int getCount(Counter counter) {
        return LAST_TOTALS[counter.ordinal()];
    }

    private static void addTriangleLine(List<String> lines, String label, Counter solid, Counter cutout, Counter translucent) {
        int solidCount = getCount(solid);
        int cutoutCount = getCount(cutout);
        int translucentCount = getCount(translucent);
        lines.add(String.format(Locale.ROOT, "%s: %,d (solid %,d, cutout %,d, translucent %,d)",
                label, (long) solidCount + cutoutCount + translucentCount, solidCount, cutoutCount, translucentCount));
    }

    private static void addTopLine(List<String> lines, String label, Counter counter) {
        Map<String, Integer> counts = LAST_COUNTERS.get(counter);
        if (counts == null || counts.isEmpty()) {
            return;
        }

        String value = counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(3)
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .reduce((left, right) -> left + ", " + right)
                .orElse("");
        lines.add(label + ": " + value);
    }

    private static void discardAll() {
        if (currentFrame != null) {
            discardFrame(currentFrame, true);
            currentFrame = null;
        }

        discardActiveQueries();

        while (!PENDING_FRAMES.isEmpty()) {
            discardFrame(PENDING_FRAMES.removeFirst(), true);
        }

        while (!AVAILABLE_QUERIES.isEmpty()) {
            GL32C.glDeleteQueries(AVAILABLE_QUERIES.removeFirst());
        }
    }

    private static void discardActiveQueries() {
        ACTIVE_QUERIES.values().forEach(GpuProfiler::releaseQuery);
        ACTIVE_QUERIES.clear();
    }

    private static int acquireQuery() {
        return AVAILABLE_QUERIES.isEmpty() ? GL32C.glGenQueries() : AVAILABLE_QUERIES.removeFirst();
    }

    private static void releaseQuery(int query) {
        AVAILABLE_QUERIES.addLast(query);
    }

    private static void discardFrame(Frame frame, boolean notifySink) {
        for (Event event : frame.events) {
            releaseQuery(event.startQuery);
            releaseQuery(event.endQuery);
        }
        if (notifySink && frame.rawSink != null) {
            frame.rawSink.onGpuFrameDropped(frame.frameIndex);
        }
    }
}
