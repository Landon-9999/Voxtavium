package org.embeddedt.embeddium.impl.render.chunk.region;

import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.*;
import org.embeddedt.embeddium.impl.gl.arena.PendingUpload;
import org.embeddedt.embeddium.impl.gl.arena.staging.FallbackStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkSortOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkTaskOutput;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class RenderRegionManager {
    private final Long2ReferenceOpenHashMap<RenderRegion> regions = new Long2ReferenceOpenHashMap<>();
    private final BitSet regionIds = new BitSet();
    private int nextFreeId;

    private final StagingBuffer stagingBuffer;

    private final RenderPassConfiguration<?> renderPassConfiguration;
    private final boolean useCompactRenderData;

    public RenderRegionManager(CommandList commandList, RenderPassConfiguration<?> renderPassConfiguration) {
        this(commandList, renderPassConfiguration, false);
    }

    public RenderRegionManager(CommandList commandList, RenderPassConfiguration<?> renderPassConfiguration,
                               boolean useCompactRenderData) {
        this.stagingBuffer = createStagingBuffer(commandList);
        this.renderPassConfiguration = renderPassConfiguration;
        this.useCompactRenderData = useCompactRenderData;
    }

    public void update() {
        this.stagingBuffer.flip();

        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            Iterator<RenderRegion> it = this.regions.values()
                    .iterator();

            while (it.hasNext()) {
                RenderRegion region = it.next();
                region.update(commandList);

                if (region.isEmpty()) {
                    region.delete(commandList);

                    it.remove();
                    this.regionIds.clear(region.getId());
                    this.nextFreeId = Math.min(this.nextFreeId, region.getId());
                }
            }
        }
    }

    public void uploadMeshes(CommandList commandList, Collection<? extends ChunkTaskOutput> results) {
        for (var entry : this.createMeshUploadQueues(results)) {
            var rebuilds = new ArrayList<ChunkBuildOutput>();
            var resorts = new ArrayList<ChunkTaskOutput>();

            for (ChunkTaskOutput output : entry.getValue()) {
                if (output instanceof ChunkBuildOutput buildOutput && !buildOutput.isIndexOnlyUpload()) {
                    rebuilds.add(buildOutput);
                } else {
                    resorts.add(output);
                }
            }

            this.uploadMeshes(commandList, entry.getKey(), rebuilds);
            this.uploadResorts(commandList, entry.getKey(), resorts);
        }
    }

    /* Copied from fastutil 8 as we don't have access to it when limited to fastutil 7 */
    private static <K, V> ObjectIterable<Reference2ReferenceMap.Entry<K, V>> fastIterable(Reference2ReferenceMap<K, V> map) {
        final ObjectSet<Reference2ReferenceMap.Entry<K, V>> entries = map.reference2ReferenceEntrySet();
        return entries instanceof Reference2ReferenceMap.FastEntrySet ? () -> ((Reference2ReferenceMap.FastEntrySet<K, V>)entries).fastIterator() : entries;
    }

    private void uploadMeshes(CommandList commandList, RenderRegion region, Collection<ChunkBuildOutput> results) {
        Map<GlVertexFormat, ArrayList<PendingSectionUpload>> uploadsByFormat = new Object2ObjectOpenHashMap<>(2);

        boolean needIndexBuffer = false;

        for (ChunkBuildOutput result : results) {
            // Delete all existing data for the section in the region
            region.removeMeshes(result.render.getSectionIndex());

            // Add uploads for any new data
            for (var entry : fastIterable(result.meshes)) {
                var format = this.renderPassConfiguration.getVertexTypeForPass(entry.getKey()).getVertexFormat();
                var uploads = uploadsByFormat.computeIfAbsent(format, $ -> new ArrayList<>());
                BuiltSectionMeshParts mesh = Objects.requireNonNull(entry.getValue());

                needIndexBuffer |= mesh.getIndexData() != null;

                uploads.add(new PendingSectionUpload(result.render, mesh, entry.getKey(),
                        new PendingUpload(mesh.getVertexData()), mesh.getIndexData() != null ? new PendingUpload(mesh.getIndexData()) : null));
            }
        }

        // If we have nothing to upload, abort!
        if (uploadsByFormat.isEmpty()) {
            return;
        }

        boolean bufferChanged = false;

        for (var entry : uploadsByFormat.entrySet()) {
            var resources = region.createResources(entry.getKey(), commandList);
            var uploads = entry.getValue();
            var geometryArena = resources.getGeometryArena();

            bufferChanged |= geometryArena.upload(commandList, uploads.stream()
                    .map(upload -> upload.vertexUpload));

            if (needIndexBuffer) {
                bufferChanged |= resources.getOrCreateIndexArena(commandList).upload(commandList, uploads.stream()
                        .map(upload -> upload.indexUpload).filter(Objects::nonNull));
            }
        }


        // If any of the buffers changed, the tessellation will need to be updated
        // Once invalidated the tessellation will be re-created on the next attempted use
        if (bufferChanged) {
            region.refresh(commandList);
        }

        // Collect the upload results
        for (var uploads : uploadsByFormat.values()) {
            for (PendingSectionUpload upload : uploads) {
                var storage = region.createStorage(upload.pass, renderPassConfiguration,
                        this.useCompactRenderData && !upload.pass.isSorted());
                storage.setMeshes(upload.section.getSectionIndex(),
                        upload.vertexUpload.getResult(), upload.indexUpload != null ? upload.indexUpload.getResult() : null, upload.meshData.getVertexRanges());
            }
        }

        region.removeEmptyStorages();
    }

    private void uploadResorts(CommandList commandList, RenderRegion region, Collection<ChunkTaskOutput> results) {
        Map<GlVertexFormat, ArrayList<PendingResortUpload>> uploadsByFormat = new Object2ObjectOpenHashMap<>(2);

        for (ChunkTaskOutput result : results) {
            if (result instanceof ChunkSortOutput sortOutput) {
                for (var entry : fastIterable(sortOutput.meshes)) {
                    this.addResortUpload(uploadsByFormat, region, result.render, entry.getKey(),
                            entry.getValue().indexData());
                }
            } else if (result instanceof ChunkBuildOutput buildOutput) {
                for (var entry : fastIterable(buildOutput.meshes)) {
                    this.addResortUpload(uploadsByFormat, region, result.render, entry.getKey(),
                            Objects.requireNonNull(entry.getValue().getIndexData()));
                }
            } else {
                throw new IllegalStateException("Unexpected chunk task output: " + result.getClass().getName());
            }
        }

        // If we have nothing to upload, abort!
        if (uploadsByFormat.isEmpty()) {
            return;
        }

        boolean bufferChanged = false;

        for (var entry : uploadsByFormat.entrySet()) {
            var resources = region.createResources(entry.getKey(), commandList);
            var uploads = entry.getValue();

            bufferChanged |= resources.getOrCreateIndexArena(commandList).upload(commandList, uploads.stream()
                    .map(upload -> upload.indexUpload).filter(Objects::nonNull));
        }

        // If any of the buffers changed, the tessellation will need to be updated
        // Once invalidated the tessellation will be re-created on the next attempted use
        if (bufferChanged) {
            region.refresh(commandList);
        }

        // Collect the upload results
        for (var uploads : uploadsByFormat.values()) {
            for (PendingResortUpload upload : uploads) {
                var storage = region.createStorage(upload.pass, renderPassConfiguration,
                        this.useCompactRenderData && !upload.pass.isSorted());
                storage.replaceIndexBuffer(upload.section.getSectionIndex(), upload.indexUpload.getResult());
            }
        }
    }

    private void addResortUpload(Map<GlVertexFormat, ArrayList<PendingResortUpload>> uploadsByFormat,
                                 RenderRegion region, RenderSection section, TerrainRenderPass pass,
                                 NativeBuffer indexData) {
        var format = this.renderPassConfiguration.getVertexTypeForPass(pass).getVertexFormat();
        var uploads = uploadsByFormat.computeIfAbsent(format, $ -> new ArrayList<>());
        var storage = region.getStorage(pass);

        if (storage != null) {
            storage.removeIndexBuffer(section.getSectionIndex());
        }

        uploads.add(new PendingResortUpload(section, pass, new PendingUpload(indexData)));
    }

    private Reference2ReferenceMap.FastEntrySet<RenderRegion, List<ChunkTaskOutput>> createMeshUploadQueues(
            Collection<? extends ChunkTaskOutput> results) {
        var map = new Reference2ReferenceOpenHashMap<RenderRegion, List<ChunkTaskOutput>>();

        for (var result : results) {
            var queue = map.computeIfAbsent(result.render.getRegion(), k -> new ArrayList<>());
            queue.add(result);
        }

        return map.reference2ReferenceEntrySet();
    }

    public void delete(CommandList commandList) {
        for (RenderRegion region : this.regions.values()) {
            region.delete(commandList);
        }

        this.regions.clear();
        this.regionIds.clear();
        this.nextFreeId = 0;
        this.stagingBuffer.delete(commandList);
    }

    public Collection<RenderRegion> getLoadedRegions() {
        return this.regions.values();
    }

    public StagingBuffer getStagingBuffer() {
        return this.stagingBuffer;
    }

    public RenderRegion createForChunk(int chunkX, int chunkY, int chunkZ) {
        return this.create(chunkX >> RenderRegion.REGION_WIDTH_SH,
                chunkY >> RenderRegion.REGION_HEIGHT_SH,
                chunkZ >> RenderRegion.REGION_LENGTH_SH);
    }

    public int getRegionIdsLength() {
        return this.regionIds.length();
    }

    private int getNextId() {
        int id = this.nextFreeId;
        this.regionIds.set(id);
        this.nextFreeId = this.regionIds.nextClearBit(id + 1);
        return id;
    }

    @NotNull
    private RenderRegion create(int x, int y, int z) {
        var key = RenderRegion.key(x, y, z);
        var instance = this.regions.get(key);

        if (instance == null) {
            this.regions.put(key, instance = new RenderRegion(x, y, z, this.getNextId(), this.stagingBuffer));
        }

        return instance;
    }

    private record PendingSectionUpload(RenderSection section, BuiltSectionMeshParts meshData, TerrainRenderPass pass, PendingUpload vertexUpload, PendingUpload indexUpload) {
        private PendingSectionUpload(RenderSection section, BuiltSectionMeshParts meshData, TerrainRenderPass pass, PendingUpload vertexUpload) {
            this(section, meshData, pass, vertexUpload, null);
        }
    }

    private record PendingResortUpload(RenderSection section, TerrainRenderPass pass, PendingUpload indexUpload) {

    }


    private static StagingBuffer createStagingBuffer(CommandList commandList) {
        if (MappedStagingBuffer.isSupported(RenderDevice.INSTANCE)) {
            return new MappedStagingBuffer(commandList);
        }

        return new FallbackStagingBuffer(commandList);
    }
}
