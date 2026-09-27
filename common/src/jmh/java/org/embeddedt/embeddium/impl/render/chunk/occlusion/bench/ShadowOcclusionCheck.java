package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.lists.RenderListManager;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionGraph;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Vector3d;
import org.joml.Vector3f;

public final class ShadowOcclusionCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        int cases = 0;
        for (var mode : AsyncOcclusionMode.values()) {
            for (boolean cameraOptimized : new boolean[]{false, true}) {
                for (int axis = 0; axis < 3; axis++) {
                    for (int sign : new int[]{-1, 1}) {
                        check(mode, cameraOptimized, axis, sign);
                        cases += 3;
                    }
                }
            }
        }
        System.out.println("Shadow occlusion checks passed: " + cases);
    }

    private static void check(AsyncOcclusionMode mode, boolean cameraOptimized, int axis, int sign) {
        var graph = new SectionGraph(0, 16, mode, true);
        var camera = new RenderListManager(graph, false, mode, cameraOptimized, null);
        var shadow = new RenderListManager(graph, true, mode, true, null);
        var conservative = new RenderListManager(graph, true, mode, false, null);
        int dx = axis == 0 ? sign : 0;
        int dy = axis == 1 ? sign : 0;
        int dz = axis == 2 ? sign : 0;
        var sections = new RenderSection[5];

        try {
            for (int step = -1; step <= 3; step++) {
                int x = step * dx;
                int y = 8 + step * dy;
                int z = step * dz;
                var region = BenchPlatform.regionManager().createForChunk(x, y, z);
                var section = new RenderSection(region, x, y, z);
                section.setInfo(new BenchSectionData(step == 2 ? VisibilityEncoding.NULL
                        : VisibilityEncoding.EVERYTHING, x, y, z, true));
                graph.attachRenderSection(section);
                sections[step + 1] = section;
            }

            int regions = BenchPlatform.regionManager().getRegionIdsLength();
            var position = new Vector3d(8.5, 136.5, 8.5);
            var cameraViewport = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) ->
                    minX <= 0 && maxX >= 0 && minY <= 0 && maxY >= 0 && minZ <= 0 && maxZ >= 0,
                    position);
            var shadowViewport = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) -> true, position);
            var light = new Vector3f(dx, dy, dz);

            camera.startGraphUpdate(cameraViewport, regions, 96, true, -1, null, 32);
            camera.finishPreviousGraphUpdate();

            shadow.startShadowGraphUpdate(shadowViewport, regions, 96, light, 32);
            shadow.finishPreviousGraphUpdate();
            expectStatistics(shadow, true, 3);
            expectVisible(shadow, 0, 8, 0, true);
            expectVisible(shadow, dx, 8 + dy, dz, true);
            expectVisible(shadow, 2 * dx, 8 + 2 * dy, 2 * dz, true);
            expectVisible(shadow, 3 * dx, 8 + 3 * dy, 3 * dz, false);
            expectVisible(shadow, -dx, 8 - dy, -dz, false);

            shadow.startShadowGraphUpdate(shadowViewport, regions, 96, null, 32);
            shadow.finishPreviousGraphUpdate();
            expectStatistics(shadow, false, 5);
            expectVisible(shadow, 3 * dx, 8 + 3 * dy, 3 * dz, true);
            expectVisible(shadow, -dx, 8 - dy, -dz, true);

            conservative.startShadowGraphUpdate(shadowViewport, regions, 96, light, 32);
            conservative.finishPreviousGraphUpdate();
            expectStatistics(conservative, false, 5);
        } finally {
            camera.destroy();
            shadow.destroy();
            conservative.destroy();
            graph.destroy();
            for (var section : sections) {
                if (section != null) {
                    section.delete();
                }
            }
        }
    }

    private static void expectStatistics(RenderListManager manager, boolean optimized, int visible) {
        var stats = manager.getShadowSearchStatistics();
        if (stats == null || stats.optimized() != optimized || stats.mainVisibleRoots() != 1
                || stats.visibleSections() != visible) {
            throw new AssertionError("Expected optimized=" + optimized + ", roots=1, visible=" + visible
                    + "; got " + stats);
        }
    }

    private static void expectVisible(RenderListManager manager, int x, int y, int z, boolean expected) {
        if (manager.isSectionVisible(x, y, z) != expected) {
            throw new AssertionError("Unexpected visibility at " + x + "," + y + "," + z);
        }
    }
}
