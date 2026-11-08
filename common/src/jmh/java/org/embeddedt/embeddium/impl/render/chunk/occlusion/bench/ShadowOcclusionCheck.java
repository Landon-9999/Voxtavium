package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.embeddedt.embeddium.impl.render.chunk.LocalSectionIndex;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.lists.RenderListManager;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionGraph;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.embeddedt.embeddium.impl.render.viewport.frustum.ShadowSearchFrustum;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.joml.Vector3d;
import org.joml.Vector3f;

public final class ShadowOcclusionCheck {
    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        int cases = 0;
        for (var mode : AsyncOcclusionMode.values()) {
            for (boolean cameraOptimized : new boolean[]{false, true}) {
                for (boolean shadowOptimized : new boolean[]{false, true}) {
                    for (boolean distanceRejected : new boolean[]{false, true}) {
                        checkRejectedSnapshots(mode, cameraOptimized, shadowOptimized, distanceRejected);
                        cases += 12;
                    }
                }
                for (int axis = 0; axis < 3; axis++) {
                    for (int sign : new int[]{-1, 1}) {
                        check(mode, cameraOptimized, axis, sign);
                        cases += 3;
                    }
                }
                for (int sign : new int[]{-1, 1}) {
                    cases += checkRequiredCoverage(mode, cameraOptimized, sign);
                    cases += checkCameraRegion(mode, cameraOptimized, sign);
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

    private static void checkRejectedSnapshots(AsyncOcclusionMode mode, boolean cameraOptimized,
                                               boolean shadowOptimized, boolean distanceRejected) {
        var graph = new SectionGraph(0, 16, mode, true);
        var camera = new RenderListManager(graph, false, mode, cameraOptimized, null);
        var shadow = new RenderListManager(graph, true, mode, shadowOptimized, null);
        var sections = new RenderSection[2];
        try {
            for (int x = 0; x < sections.length; x++) {
                var region = BenchPlatform.regionManager().createForChunk(x, 8, 0);
                var section = new RenderSection(region, x, 8, 0);
                section.setInfo(new BenchSectionData(VisibilityEncoding.EVERYTHING, x, 8, 0, true));
                graph.attachRenderSection(section);
                sections[x] = section;
            }
            int regions = BenchPlatform.regionManager().getRegionIdsLength();
            var position = new Vector3d(8.5, 136.5, 8.5);
            var unrestricted = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) -> true, position);
            var restricted = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) -> minX <= 0, position);
            for (boolean accepted : new boolean[]{true, false, true, false}) {
                var viewport = !accepted && !distanceRejected ? restricted : unrestricted;
                float distance = !accepted && distanceRejected ? 1 : 96;
                camera.startGraphUpdate(viewport, regions, distance, true, -1, null, 32);
                camera.finishPreviousGraphUpdate();
                expectSubmission(camera, 0, 8, 0, true);
                expectSubmission(camera, 1, 8, 0, accepted);
                shadow.startShadowGraphUpdate(viewport, regions, distance, null, 32);
                shadow.finishPreviousGraphUpdate();
                expectSubmission(shadow, 0, 8, 0, true);
                expectSubmission(shadow, 1, 8, 0, accepted);
                shadow.startShadowGraphUpdate(viewport, regions, distance, new Vector3f(1, 0, 0), 32);
                shadow.finishPreviousGraphUpdate();
                expectSubmission(shadow, 0, 8, 0, true);
                expectSubmission(shadow, 1, 8, 0, accepted);
            }
        } finally {
            camera.destroy();
            shadow.destroy();
            graph.destroy();
            for (var section : sections) {
                if (section != null) {
                    section.delete();
                }
            }
        }
    }

    private static int checkRequiredCoverage(AsyncOcclusionMode mode, boolean cameraOptimized, int sign) {
        var graph = new SectionGraph(0, 16, mode, true);
        var camera = new RenderListManager(graph, false, mode, cameraOptimized, null);
        var shadow = new RenderListManager(graph, true, mode, true, null);
        int[][] coordinates = {
                {0, 8, 0},
                {sign, 8, 0},
                {2 * sign, 8, 0},
                {3 * sign, 8, 0},
                {4 * sign, 8, 0},
                {3 * sign, 11, 0},
                {4 * sign, 11, 0},
                {-sign, 8, 0},
                {3 * sign, 9, 0},
                {3 * sign, 10, 0}
        };
        var sections = new RenderSection[coordinates.length];
        int cases = 0;
        try {
            for (int i = 0; i < coordinates.length; i++) {
                int x = coordinates[i][0];
                int y = coordinates[i][1];
                int z = coordinates[i][2];
                var region = BenchPlatform.regionManager().createForChunk(x, y, z);
                var section = new RenderSection(region, x, y, z);
                section.setInfo(new BenchSectionData(i == 2 ? VisibilityEncoding.NULL
                        : VisibilityEncoding.EVERYTHING, x, y, z, true));
                graph.attachRenderSection(section);
                sections[i] = section;
            }
            int regions = BenchPlatform.regionManager().getRegionIdsLength();
            var position = new Vector3d(8.5, 136.5, 8.5);
            var cameraViewport = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) ->
                    minX <= 0 && maxX >= 0 && minY <= 0 && maxY >= 0 && minZ <= 0 && maxZ >= 0,
                    position);
            camera.startGraphUpdate(cameraViewport, regions, 96, true, -1, null, 32);
            camera.finishPreviousGraphUpdate();
            for (float requiredMax : new float[]{40, 24, 40}) {
                var shadowViewport = new Viewport(new RequiredCoverageFrustum(sign, requiredMax), position);
                for (boolean optimized : new boolean[]{true, false, true}) {
                    shadow.startShadowGraphUpdate(shadowViewport, regions, 96,
                            optimized ? new Vector3f(sign, 0, 0) : null, 32);
                    shadow.finishPreviousGraphUpdate();
                    expectStatistics(shadow, optimized, !optimized ? coordinates.length : requiredMax == 40 ? 7 : 3);
                    for (int i = 0; i < coordinates.length; i++) {
                        int x = coordinates[i][0];
                        int y = coordinates[i][1];
                        int z = coordinates[i][2];
                        boolean expected = !optimized || i < 3 || requiredMax == 40 && (i == 3 || i == 5 || i >= 8);
                        expectSubmission(shadow, x, y, z, expected);
                        expectSubmission(camera, x, y, z, i == 0);
                    }
                    cases++;
                }
            }
        } finally {
            camera.destroy();
            shadow.destroy();
            graph.destroy();
            for (var section : sections) {
                if (section != null) {
                    section.delete();
                }
            }
        }
        return cases;
    }

    private static int checkCameraRegion(AsyncOcclusionMode mode, boolean cameraOptimized, int sign) {
        var graph = new SectionGraph(0, 16, mode, true);
        var camera = new RenderListManager(graph, false, mode, cameraOptimized, null);
        var shadow = new RenderListManager(graph, true, mode, true, null);
        var sections = new RenderSection[5];
        int cases = 0;
        try {
            for (int step = 0; step < sections.length; step++) {
                int x = step * sign;
                var region = BenchPlatform.regionManager().createForChunk(x, 8, 0);
                var section = new RenderSection(region, x, 8, 0);
                section.setInfo(new BenchSectionData(VisibilityEncoding.EVERYTHING, x, 8, 0, true));
                graph.attachRenderSection(section);
                sections[step] = section;
            }
            int regions = BenchPlatform.regionManager().getRegionIdsLength();
            var position = new Vector3d(8.5, 136.5, 8.5);
            var viewport = new Viewport((minX, minY, minZ, maxX, maxY, maxZ) -> true, position);
            var room = new LongOpenHashSet();
            room.add(PositionUtil.packSection(0, 8, 0));
            room.add(PositionUtil.packSection(sign, 8, 0));
            for (boolean enclosed : new boolean[]{true, false, true}) {
                camera.startGraphUpdate(viewport, regions, 96, true, -1, enclosed ? room : null, 32);
                camera.finishPreviousGraphUpdate();
                for (boolean requiredCoverage : new boolean[]{false, true}) {
                    var shadowViewport = requiredCoverage
                            ? new Viewport(new RequiredCoverageFrustum(sign, 24), position)
                            : viewport;
                    for (boolean optimized : new boolean[]{true, false}) {
                        shadow.startShadowGraphUpdate(shadowViewport, regions, 96,
                                optimized ? new Vector3f(sign, 0, 0) : null, 32);
                        shadow.finishPreviousGraphUpdate();
                        int visible = enclosed && optimized ? requiredCoverage ? 3 : 2 : sections.length;
                        var stats = shadow.getShadowSearchStatistics();
                        if (stats == null || stats.optimized() != optimized
                                || stats.mainVisibleRoots() != (enclosed ? 2 : sections.length)
                                || stats.visibleSections() != visible) {
                            throw new AssertionError("Unexpected room shadow statistics: " + stats
                                    + ", enclosed=" + enclosed + ", requiredCoverage=" + requiredCoverage
                                    + ", optimized=" + optimized + ", expected visible=" + visible);
                        }
                        for (int step = 0; step < sections.length; step++) {
                            expectSubmission(shadow, step * sign, 8, 0, step < visible);
                            expectSubmission(camera, step * sign, 8, 0, !enclosed || step < 2);
                        }
                        cases++;
                    }
                }
            }
        } finally {
            camera.destroy();
            shadow.destroy();
            graph.destroy();
            for (var section : sections) {
                if (section != null) {
                    section.delete();
                }
            }
        }
        return cases;
    }

    private record RequiredCoverageFrustum(int sign, float requiredMax) implements Frustum, ShadowSearchFrustum {
        @Override
        public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            return true;
        }

        @Override
        public boolean supportsOcclusionSearch() {
            return true;
        }

        @Override
        public boolean hasRequiredCoverage() {
            return true;
        }

        @Override
        public boolean isRequiredCoverage(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            float alongMin = this.sign > 0 ? minX : -maxX;
            float alongMax = this.sign > 0 ? maxX : -minX;
            return alongMax >= -4 && alongMin <= this.requiredMax
                    && maxY >= -8 && minY <= 56 && maxZ >= -8 && minZ <= 8;
        }

        @Override
        public float shadowLightX() {
            return this.sign;
        }

        @Override
        public float shadowLightY() {
            return 0;
        }

        @Override
        public float shadowLightZ() {
            return 0;
        }
    }

    private static void expectSubmission(RenderListManager manager, int x, int y, int z, boolean expected) {
        int submissions = 0;
        var lists = manager.getRenderLists().iterator();
        while (lists.hasNext()) {
            var list = lists.next();
            var region = list.getRegion();
            var indices = list.sectionsWithGeometryIterator();
            if (indices == null) {
                continue;
            }
            while (indices.hasNext()) {
                int index = indices.nextByteAsInt();
                if (region.getChunkX() + LocalSectionIndex.unpackX(index) == x
                        && region.getChunkY() + LocalSectionIndex.unpackY(index) == y
                        && region.getChunkZ() + LocalSectionIndex.unpackZ(index) == z) {
                    submissions++;
                }
            }
        }
        if (submissions != (expected ? 1 : 0)) {
            throw new AssertionError("Expected " + (expected ? 1 : 0) + " submissions at "
                    + x + "," + y + "," + z + "; got " + submissions);
        }
        expectVisible(manager, x, y, z, expected);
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
