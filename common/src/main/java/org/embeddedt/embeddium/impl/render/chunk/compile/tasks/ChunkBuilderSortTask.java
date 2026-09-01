package org.embeddedt.embeddium.impl.render.chunk.compile.tasks;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkSortOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkTaskOutput;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import org.embeddedt.embeddium.impl.util.task.CancellationToken;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer;

import java.util.Map;

public class ChunkBuilderSortTask extends ChunkBuilderTask<ChunkTaskOutput> {
    private final RenderSection render;
    private final float cameraX, cameraY, cameraZ;
    private final int frame;
    private final Map<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> translucentMeshes;
    private final RenderPassConfiguration<?> renderPassConfiguration;
    private final boolean separateSortOutput;

    public ChunkBuilderSortTask(RenderSection render, float cameraX, float cameraY, float cameraZ, int frame, Map<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> translucentMeshes, RenderPassConfiguration<?> renderPassConfiguration) {
        this(render, cameraX, cameraY, cameraZ, frame, translucentMeshes, renderPassConfiguration, false);
    }

    public ChunkBuilderSortTask(RenderSection render, float cameraX, float cameraY, float cameraZ, int frame,
                                Map<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> translucentMeshes,
                                RenderPassConfiguration<?> renderPassConfiguration, boolean separateSortOutput) {
        this.render = render;
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.frame = frame;
        this.translucentMeshes = translucentMeshes;
        this.renderPassConfiguration = renderPassConfiguration;
        this.separateSortOutput = separateSortOutput;
    }

    @Override
    public ChunkTaskOutput execute(ChunkBuildContext context, CancellationToken cancellationSource) {
        Reference2ReferenceOpenHashMap<TerrainRenderPass, BuiltSectionMeshParts> legacyMeshes =
                this.separateSortOutput ? null : new Reference2ReferenceOpenHashMap<>();
        Reference2ReferenceOpenHashMap<TerrainRenderPass, ChunkSortOutput.SortedMesh> sortedMeshes =
                this.separateSortOutput ? new Reference2ReferenceOpenHashMap<>() : null;

        for(Map.Entry<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> entry : translucentMeshes.entrySet()) {
            var sortBuffer = entry.getValue();
            var primitiveType = this.renderPassConfiguration.getPrimitiveTypeForPass(entry.getKey());
            var newIndexBuffer = new NativeBuffer(primitiveType.getIndexBufferSize(sortBuffer.centersLength() / 3));
            primitiveType.generateSortedIndexBuffer(newIndexBuffer.getDirectBuffer(), sortBuffer.centersLength() / 3, sortBuffer, cameraX - this.render.getOriginX(), cameraY - this.render.getOriginY(), cameraZ - this.render.getOriginZ());

            if (this.separateSortOutput) {
                sortedMeshes.put(entry.getKey(), new ChunkSortOutput.SortedMesh(newIndexBuffer));
            } else {
                legacyMeshes.put(entry.getKey(), new BuiltSectionMeshParts(
                        null,
                        newIndexBuffer,
                        sortBuffer,
                        null
                ));
            }
        }

        if (this.separateSortOutput) {
            return new ChunkSortOutput(this.render, this.frame, sortedMeshes);
        }

        ChunkBuildOutput result = new ChunkBuildOutput(render, null, legacyMeshes, this.frame);
        result.setIndexOnlyUpload(true);
        return result;
    }
}
