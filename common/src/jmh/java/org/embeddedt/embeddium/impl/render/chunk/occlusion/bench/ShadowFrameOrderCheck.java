package org.embeddedt.embeddium.impl.render.chunk.occlusion.bench;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderer;
import org.embeddedt.embeddium.impl.render.chunk.ChunkUpdateType;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.embeddedt.embeddium.impl.render.chunk.bench.voxel.BenchRenderPasses;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderListIterable;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Vector3d;

public final class ShadowFrameOrderCheck {
    private static AsyncOcclusionMode mode;

    public static void main(String[] args) {
        BenchPlatform.ensureInitialized();
        for (var selected : AsyncOcclusionMode.values()) {
            mode = selected;
            checkTerrainFirst();
            checkOverlappingSearches();
            checkShadowFirst();
            checkTranslucentSort(false, false);
            checkTranslucentSort(false, true);
            checkTranslucentSort(true, true);
        }
        System.out.println("Shadow frame order checks passed: " + AsyncOcclusionMode.values().length * 6);
    }

    private static Viewport player(int x) {
        return new Viewport((minX, minY, minZ, maxX, maxY, maxZ) ->
                minX <= 0 && maxX >= 0 && minY <= 0 && maxY >= 0 && minZ <= 0 && maxZ >= 0,
                new Vector3d((x << 4) + 8.5, 136.5, 8.5));
    }

    private static void checkTerrainFirst() {
        try (var manager = new Manager(false)) {
            manager.add(0);
            manager.terrain(0);
            manager.expect(0, true, true);
            manager.add(4);
            manager.shadow(4);
            manager.expect(0, true, true);
            manager.expect(4, false, false);
            require(manager.needsUpdate(), "Shadow consumed terrain-first dirty work");
            require(!manager.didShadowPassRunThisFrame(), "Terrain-first shadow leaked an ordering flag");
            manager.terrain(4);
            manager.expect(0, false, false);
            manager.expect(4, true, true);
            manager.empty(4);
            manager.shadow(0);
            manager.expect(4, true, true);
            require(manager.needsUpdate(), "Shadow consumed dirty metadata");
            manager.terrain(4);
            manager.expect(4, true, false);
            manager.shadow(4);
            manager.add(8);
            manager.terrain(8);
            manager.expect(4, false, false);
            manager.expect(8, true, true);
        }
    }

    private static void checkOverlappingSearches() {
        try (var manager = new Manager(false)) {
            manager.add(0);
            manager.add(4);
            manager.terrain(0);
            manager.update(player(4), false);
            manager.updateForShadowPass(player(4), player(4), false);
            if (mode == AsyncOcclusionMode.EVERYTHING) manager.expect(0, true, true);
            manager.finishTerrainGraphUpdate();
            manager.expect(4, true, true);
            manager.expect(0, false, false);
            manager.finishAllGraphUpdates();
            manager.update(player(0), false);
            manager.updateForShadowPass(player(0), player(64), false);
            manager.expect(0, true, true);
            manager.finishAllGraphUpdates();
        }
    }

    private static void checkTranslucentSort(boolean shadowFirst, boolean important) {
        try (var manager = new Manager(shadowFirst)) {
            manager.add(0);
            var section = manager.getRenderSection(0, 8, 0);
            section.getRegion().createStorage(BenchRenderPasses.TRANSLUCENT, manager.getRenderPassConfiguration());
            manager.terrain(0);
            section.setNeedsDynamicTranslucencySorting(true);
            manager.important = important;
            manager.markGraphDirty();

            var moved = new Viewport((a, b, c, d, e, f) -> true, new Vector3d(10.5, 136.5, 8.5));
            if (shadowFirst) manager.updateForShadowPass(moved, moved, false);
            manager.update(moved, false);
            if (!shadowFirst) manager.updateForShadowPass(moved, moved, false);
            manager.finishAllGraphUpdates();

            manager.expectSort(section, important ? ChunkUpdateType.IMPORTANT_SORT : ChunkUpdateType.SORT);
            if (!important) {
                manager.updateChunks(false);
                var previous = section.getBuildCancellationToken();
                require(previous != null, "Ordinary sort should be awaiting upload");
                int sequence = section.getLastSubmittedFrame();
                manager.important = true;
                manager.terrain(0);
                manager.expectSort(section, ChunkUpdateType.IMPORTANT_SORT);
                manager.updateChunks(false);
                manager.uploadChunks();
                require(previous.isCancelled() && section.getLastBuiltFrame() > sequence
                                && section.getPendingUpdate() == null && section.getBuildCancellationToken() == null,
                        "Urgent sort must replace the older camera sort before upload");
            }
        }
    }

    private static void checkShadowFirst() {
        try (var manager = new Manager(true)) {
            manager.add(0);
            manager.shadow(0);
            manager.expect(0, true, true);
            require(manager.didShadowPassRunThisFrame(), "Shadow-first search did not set ordering flag");
            manager.terrain(0);
            require(!manager.didShadowPassRunThisFrame(), "Terrain did not consume ordering flag");
            manager.add(4);
            manager.shadow(4);
            manager.expect(0, false, false);
            manager.expect(4, true, true);
            manager.empty(4);
            manager.terrain(4);
            manager.expect(4, true, true);
            require(manager.needsUpdate(), "Terrain consumed metadata dirtied after shadow-first search");
            manager.shadow(4);
            manager.expect(4, true, false);
            manager.terrain(4);
            require(!manager.needsUpdate(), "Shadow-first frame left stale work or ordering flag");
            manager.add(8);
            manager.shadow(8);
            manager.expect(4, false, false);
            manager.expect(8, true, true);
            manager.terrain(8);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(mode + ": " + message);
        }
    }

    private static final class Manager extends RenderSectionManager implements AutoCloseable {
        private final boolean shadowFirst;
        private final ChunkBuildContext context;
        private boolean shadow;
        private boolean important;

        Manager(boolean shadowFirst) {
            this(shadowFirst, new ChunkBuildContext(BenchRenderPasses.configuration()));
        }

        private Manager(boolean shadowFirst, ChunkBuildContext context) {
            super(BenchRenderPasses.configuration(), () -> context, (device, configuration) -> new UnusedRenderer(configuration),
                    16, RenderDevice.INSTANCE.createCommandList(), 0, 16, -1, true);
            this.shadowFirst = shadowFirst;
            this.context = context;
        }

        void add(int x) {
            this.onSectionAdded(x, 8, 0);
            this.updateSectionInfo(this.getRenderSection(x, 8, 0),
                    new BenchSectionData(VisibilityEncoding.EVERYTHING, x, 8, 0, true));
            this.markGraphDirty();
        }

        void empty(int x) {
            this.updateSectionInfo(this.getRenderSection(x, 8, 0), RenderSection.EMPTY_DATA);
            this.markGraphDirty();
        }

        void terrain(int x) {
            this.shadow = false;
            this.update(player(x), false);
            this.finishAllGraphUpdates();
            require(this.lastCameraPosition.x() == (x << 4) + 8, "Terrain camera bookkeeping is stale");
        }

        void shadow(int x) {
            this.shadow = true;
            try {
                this.updateForShadowPass(player(x), new Viewport((a, b, c, d, e, f) -> true,
                        new Vector3d((x << 4) + 8.5, 136.5, 8.5)), false);
                this.finishAllGraphUpdates();
                require(this.lastCameraPosition.x() == (x << 4) + 8, "Shadow player camera bookkeeping is stale");
            } finally {
                this.shadow = false;
            }
        }

        void expectSort(RenderSection section, ChunkUpdateType type) {
            var queue = this.renderListManager.getRebuildLists().byUpdateType().get(type);
            require(section.getPendingUpdate() == type && queue.size() == 1 && queue.peek() == section,
                    "Expected one " + type + " in the published terrain queue, shadowFirst=" + this.shadowFirst);
        }

        void expect(int x, boolean visible, boolean geometry) {
            require(this.renderListManager.isSectionVisible(x, 8, 0) == visible,
                    "Unexpected player visibility at " + x);
            boolean listed = false;
            var section = this.getRenderSection(x, 8, 0);
            for (var lists = this.renderListManager.getRenderLists().iterator(); lists.hasNext(); ) {
                var list = lists.next();
                var iterator = list.sectionsWithGeometryIterator();
                while (iterator != null && iterator.hasNext()) {
                    listed |= list.getRegion().getSection(iterator.nextByteAsInt()) == section;
                }
            }
            require(listed == geometry, "Unexpected player geometry membership at " + x);
        }

        @Override
        protected AsyncOcclusionMode getAsyncOcclusionMode() { return mode; }
        @Override
        protected boolean allowImportantRebuilds() { return this.important; }
        @Override
        protected boolean isShadowPassBeforeTerrain() { return this.shadowFirst; }
        @Override
        public boolean isInShadowPass() { return this.shadow; }
        @Override
        protected boolean useFogOcclusion() { return false; }
        @Override
        protected boolean shouldUseOcclusionCulling(Viewport viewport, boolean spectator) { return !this.shadow; }
        @Override
        protected boolean shouldUseShadowOcclusionCulling(Viewport viewport, boolean spectator) { return false; }
        @Override
        protected boolean isSectionVisuallyEmpty(int x, int y, int z) { return true; }
        @Override
        protected ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection section, int frame) {
            throw new AssertionError("Headless lifecycle check must not build chunks");
        }
        @Override
        public void close() {
            for (var section : this.getAllRenderSections().toArray(RenderSection[]::new)) {
                this.onSectionRemoved(section.getChunkX(), section.getChunkY(), section.getChunkZ());
            }
            this.destroy();
            this.context.cleanup();
        }
    }

    private record UnusedRenderer(RenderPassConfiguration<?> configuration) implements ChunkRenderer {
        @Override
        public void render(ChunkRenderMatrices matrices, CommandList commands, ChunkRenderListIterable lists,
                           TerrainRenderPass pass, CameraTransform occlusionCamera, CameraTransform camera) {
            throw new AssertionError("Headless lifecycle check must not render chunks");
        }
        @Override
        public void delete(CommandList commands) { }
        @Override
        public RenderPassConfiguration<?> getRenderPassConfiguration() { return this.configuration; }
    }
}
