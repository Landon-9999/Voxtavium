package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeBinding;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.debug.GLDebug;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.DrawCommandList;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.tessellation.*;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataStorage;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderListIterable;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.CachedTerrainBatch;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.util.BitwiseMath;
import java.util.Iterator;

public abstract class DefaultChunkRenderer extends ShaderChunkRenderer {
    private static final int CULL_MASK_NOT_UNIFORM = -1;

    private final MultiDrawBatch batch;

    private final Reference2ReferenceMap<ChunkPrimitiveType, SharedQuadIndexBuffer> sharedIndexBuffers;

    private TerrainRenderPass currentRenderPass;
    private GlVertexFormat currentVertexFormat;

    public DefaultChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration) {
        super(device, renderPassConfiguration);

        this.batch = new MultiDrawBatch((ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE) + 1);
        this.sharedIndexBuffers = new Reference2ReferenceOpenHashMap<>();
    }

    protected boolean useBlockFaceCulling() {
        return true;
    }

    protected boolean useOptimizedTerrainBatching() {
        return false;
    }

    protected final SharedQuadIndexBuffer getSharedIndexBuffer(ChunkPrimitiveType type, CommandList commandList) {
        var buffer = this.sharedIndexBuffers.get(type);
        if (buffer == null) {
            buffer = new SharedQuadIndexBuffer(commandList, type);
            this.sharedIndexBuffers.put(type, buffer);
        }
        return buffer;
    }

    protected abstract void configureShaderInterface(ChunkShaderInterface shader);

    @Override
    public void render(ChunkRenderMatrices matrices,
                       CommandList commandList,
                       ChunkRenderListIterable renderLists,
                       TerrainRenderPass renderPass,
                       CameraTransform occlusionCamera,
                       CameraTransform camera) {
        if (!renderLists.hasPass(renderPass)) {
            return;
        }

        super.begin(renderPass);

        // If there is no active program, shader compilation probably failed, and we can't render anything.
        if (this.activeProgram != null) {
            boolean useBlockFaceCulling = this.useBlockFaceCulling() && !renderPass.supportsFragmentDiscard();

            GLDebug.pushGroup(770, renderPass.name() + " terrain pass");

            ChunkShaderInterface shader = this.activeProgram.getInterface();
            shader.setProjectionMatrix(matrices.projection());
            shader.setModelViewMatrix(matrices.modelView());

            var primitiveType = shader.getPrimitiveType();

            Iterator<ChunkRenderList> iterator = renderLists.iterator(renderPass.isReverseOrder());

            this.currentRenderPass = renderPass;
            this.currentVertexFormat = this.renderPassConfiguration.getVertexTypeForPass(this.currentRenderPass).getVertexFormat();

            this.configureShaderInterface(shader);

            boolean cullBlockFaces = useBlockFaceCulling && !renderPass.isSorted();
            boolean cacheTerrainBatch = this.useOptimizedTerrainBatching() && !renderPass.isSorted();

            while (iterator.hasNext()) {
                ChunkRenderList renderList = iterator.next();

                var region = renderList.getRegion();
                var storage = region.getStorage(renderPass);

                if (storage == null) {
                    continue;
                }

                MultiDrawBatch drawBatch;

                if (cacheTerrainBatch) {
                    byte[] sections = renderList.getSectionsWithGeometry();
                    int sectionCount = renderList.getSectionsWithGeometryCount();
                    CachedTerrainBatch cached = storage.getCachedTerrainBatch(cullBlockFaces);

                    if (cached == null || !cached.isValidFor(sections, sectionCount, occlusionCamera)) {
                        fillCommandBuffer(this.batch, region, storage, renderList, occlusionCamera, renderPass,
                                cullBlockFaces, true);
                        cached = new CachedTerrainBatch(this.batch.isEmpty() ? null : this.batch.copy(),
                                sections, sectionCount, region, occlusionCamera, cullBlockFaces);
                        storage.setCachedTerrainBatch(cullBlockFaces, cached);
                    }

                    drawBatch = cached.getBatch();
                } else {
                    fillCommandBuffer(this.batch, region, storage, renderList, occlusionCamera, renderPass,
                            cullBlockFaces, false);
                    drawBatch = this.batch;
                }

                if (drawBatch == null || drawBatch.isEmpty()) {
                    continue;
                }

                if (!renderPass.isSorted()) {
                   getSharedIndexBuffer(renderPassConfiguration.getPrimitiveTypeForPass(renderPass), commandList).ensureCapacity(commandList, drawBatch.getIndexBufferSize());
                }

                var tessellation = this.prepareTessellation(commandList, region);

                setModelMatrixUniforms(shader, region, camera);
                executeDrawBatch(commandList, tessellation, primitiveType, drawBatch);
            }

            this.currentVertexFormat = null;
            this.currentRenderPass = null;

            GLDebug.popGroup();
        }

        super.end(renderPass);
    }

    private static void fillCommandBuffer(MultiDrawBatch batch,
                                          RenderRegion renderRegion,
                                          SectionRenderDataStorage renderDataStorage,
                                          ChunkRenderList renderList,
                                          CameraTransform camera,
                                          TerrainRenderPass pass,
                                          boolean useBlockFaceCulling,
                                          boolean mergeAdjacentFacings) {
        batch.clear();

        int sectionCount = renderList.getSectionsWithGeometryCount();

        if (sectionCount == 0) {
            return;
        }

        var iterator = mergeAdjacentFacings ? null : renderList.sectionsWithGeometryIterator(pass.isReverseOrder());
        byte[] sections = mergeAdjacentFacings ? renderList.getSectionsWithGeometry() : null;
        int sectionCursor = pass.isReverseOrder() ? sectionCount - 1 : 0;
        int sectionStep = pass.isReverseOrder() ? -1 : 1;

        int originX = renderRegion.getChunkX();
        int originY = renderRegion.getChunkY();
        int originZ = renderRegion.getChunkZ();

        int indexPointerMask = pass.isSorted() ? 0xFFFFFFFF : 0;
        int uniformCullMask = mergeAdjacentFacings && useBlockFaceCulling
                ? getUniformCullMask(renderRegion, camera)
                : CULL_MASK_NOT_UNIFORM;

        for (int visitedSections = 0; visitedSections < sectionCount; visitedSections++) {
            int sectionIndex;

            if (mergeAdjacentFacings) {
                sectionIndex = sections[sectionCursor] & 0xFF;
                sectionCursor += sectionStep;
            } else {
                sectionIndex = iterator.nextByteAsInt();
            }

            int chunkX = originX + LocalSectionIndex.unpackX(sectionIndex);
            int chunkY = originY + LocalSectionIndex.unpackY(sectionIndex);
            int chunkZ = originZ + LocalSectionIndex.unpackZ(sectionIndex);

            var pMeshData = renderDataStorage.getDataPointer(sectionIndex);

            int slices;

            if (useBlockFaceCulling) {
                slices = uniformCullMask != CULL_MASK_NOT_UNIFORM
                        ? uniformCullMask
                        : getVisibleFaces(camera.intX, camera.intY, camera.intZ, chunkX, chunkY, chunkZ);
            } else {
                slices = ModelQuadFacing.ALL;
            }

            slices &= renderDataStorage.getSliceMask(pMeshData);

            if (slices != 0) {
                if (mergeAdjacentFacings) {
                    addMergedDrawCommands(batch, renderDataStorage, pMeshData, slices);
                } else {
                    addDrawCommands(batch, renderDataStorage, pMeshData, slices, indexPointerMask);
                }
            }
        }
    }

    private static int getUniformCullMask(RenderRegion region, CameraTransform camera) {
        int minX = region.getChunkX();
        int minY = region.getChunkY();
        int minZ = region.getChunkZ();
        int maxX = minX + RenderRegion.REGION_WIDTH - 1;
        int maxY = minY + RenderRegion.REGION_HEIGHT - 1;
        int maxZ = minZ + RenderRegion.REGION_LENGTH - 1;

        int minimumCorner = getVisibleFaces(camera.intX, camera.intY, camera.intZ, minX, minY, minZ);
        int maximumCorner = getVisibleFaces(camera.intX, camera.intY, camera.intZ, maxX, maxY, maxZ);

        return minimumCorner == maximumCorner ? minimumCorner : CULL_MASK_NOT_UNIFORM;
    }

    private static void addMergedDrawCommands(MultiDrawBatch batch, SectionRenderDataStorage storage,
                                              long pMeshData, int mask) {
        int maximumElementCount = 0;

        for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
            if ((mask & (1 << facing)) != 0) {
                maximumElementCount = Math.max(maximumElementCount, storage.getElementCount(pMeshData, facing));
            }
        }

        int facing = 0;

        while (facing < ModelQuadFacing.COUNT) {
            if ((mask & (1 << facing)) == 0) {
                facing++;
                continue;
            }

            int firstFacing = facing;
            int elementCount = 0;

            do {
                int facingElementCount = storage.getElementCount(pMeshData, facing);
                if (elementCount > 0 && elementCount + facingElementCount > maximumElementCount) {
                    break;
                }
                elementCount += facingElementCount;
                facing++;
            } while (facing < ModelQuadFacing.COUNT && (mask & (1 << facing)) != 0);

            batch.appendDrawCommand(
                    storage.getVertexOffset(pMeshData, firstFacing),
                    elementCount,
                    0L);
        }
    }

    private static void addDrawCommands(MultiDrawBatch batch, SectionRenderDataStorage storage,
                                        long pMeshData, int mask, int indexPointerMask) {
        for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
            int included = (mask >> facing) & 1;
            batch.appendDrawCommand(
                    storage.getVertexOffset(pMeshData, facing),
                    storage.getElementCount(pMeshData, facing) * included,
                    storage.getIndexOffset(pMeshData, facing) & indexPointerMask);
        }
    }

    private static final int MODEL_UNASSIGNED = ModelQuadFacing.UNASSIGNED.ordinal();
    private static final int MODEL_POS_X      = ModelQuadFacing.POS_X.ordinal();
    private static final int MODEL_POS_Y      = ModelQuadFacing.POS_Y.ordinal();
    private static final int MODEL_POS_Z      = ModelQuadFacing.POS_Z.ordinal();

    private static final int MODEL_NEG_X      = ModelQuadFacing.NEG_X.ordinal();
    private static final int MODEL_NEG_Y      = ModelQuadFacing.NEG_Y.ordinal();
    private static final int MODEL_NEG_Z      = ModelQuadFacing.NEG_Z.ordinal();

    /**
     * When true, block face culling checks are inverted to debug if the feature works properly.
     */
    private static final boolean DEBUG_BLOCK_FACE_CULLING = false;

    private static int getVisibleFaces(int originX, int originY, int originZ, int chunkX, int chunkY, int chunkZ) {
        // This is carefully written so that we can keep everything branch-less.
        //
        // Normally, this would be a ridiculous way to handle the problem. But the Hotspot VM's
        // heuristic for generating SETcc/CMOV instructions is broken, and it will always create a
        // branch even when a trivial ternary is encountered.
        //
        // For example, the following will never be transformed into a SETcc:
        //   (a > b) ? 1 : 0
        //
        // So we have to instead rely on sign-bit extension and masking (which generates a ton
        // of unnecessary instructions) to get this to be branch-less.
        //
        // To do this, we can transform the previous expression into the following.
        //   (b - a) >> 31
        //
        // This works because if (a > b) then (b - a) will always create a negative number. We then shift the sign bit
        // into the least significant bit's position (which also discards any bits following the sign bit) to get the
        // output we are looking for.
        //
        // If you look at the output which LLVM produces for a series of ternaries, you will instantly become distraught,
        // because it manages to a) correctly evaluate the cost of instructions, and b) go so far
        // as to actually produce vector code.  (https://godbolt.org/z/GaaEx39T9)

        int boundsMinX = (chunkX << 4), boundsMaxX = boundsMinX + 16;
        int boundsMinY = (chunkY << 4), boundsMaxY = boundsMinY + 16;
        int boundsMinZ = (chunkZ << 4), boundsMaxZ = boundsMinZ + 16;

        // the "unassigned" plane is always front-facing, since we can't check it
        int planes = (1 << MODEL_UNASSIGNED);

        if (DEBUG_BLOCK_FACE_CULLING) {
            planes |= BitwiseMath.lessThan(originX, (boundsMaxX + 3)) << MODEL_POS_X;
            planes |= BitwiseMath.lessThan(originY, (boundsMaxY + 3)) << MODEL_POS_Y;
            planes |= BitwiseMath.lessThan(originZ, (boundsMaxZ + 3)) << MODEL_POS_Z;

            planes |=    BitwiseMath.greaterThan(originX, (boundsMinX - 3)) << MODEL_NEG_X;
            planes |=    BitwiseMath.greaterThan(originY, (boundsMinY - 3)) << MODEL_NEG_Y;
            planes |=    BitwiseMath.greaterThan(originZ, (boundsMinZ - 3)) << MODEL_NEG_Z;
        } else {
            planes |= BitwiseMath.greaterThan(originX, (boundsMinX - 3)) << MODEL_POS_X;
            planes |= BitwiseMath.greaterThan(originY, (boundsMinY - 3)) << MODEL_POS_Y;
            planes |= BitwiseMath.greaterThan(originZ, (boundsMinZ - 3)) << MODEL_POS_Z;

            planes |=    BitwiseMath.lessThan(originX, (boundsMaxX + 3)) << MODEL_NEG_X;
            planes |=    BitwiseMath.lessThan(originY, (boundsMaxY + 3)) << MODEL_NEG_Y;
            planes |=    BitwiseMath.lessThan(originZ, (boundsMaxZ + 3)) << MODEL_NEG_Z;
        }



        return planes;
    }

    private static void setModelMatrixUniforms(ChunkShaderInterface shader, RenderRegion region, CameraTransform camera) {
        float x = getCameraTranslation(region.getOriginX(), camera.intX, camera.fracX);
        float y = getCameraTranslation(region.getOriginY(), camera.intY, camera.fracY);
        float z = getCameraTranslation(region.getOriginZ(), camera.intZ, camera.fracZ);

        shader.setRegionOffset(x, y, z);
    }

    private static float getCameraTranslation(int chunkBlockPos, int cameraBlockPos, float cameraPos) {
        return (chunkBlockPos - cameraBlockPos) - cameraPos;
    }

    private GlTessellation prepareTessellation(CommandList commandList, RenderRegion region) {
        var resources = region.getResources(this.currentVertexFormat);
        var tessellation = this.currentRenderPass.isSorted() ? resources.getIndexedTessellation() : resources.getTessellation();

        if (tessellation == null) {
            tessellation = this.createRegionTessellation(commandList, resources);
            if (this.currentRenderPass.isSorted()) {
                resources.updateIndexedTessellation(commandList, tessellation);
            } else {
                resources.updateTessellation(commandList, tessellation);
            }
        }

        return tessellation;
    }

    private GlVertexAttributeBinding[] generateVertexAttributeBindings() {
        var attributes = this.currentVertexFormat.getAttributes();
        var bindings = new GlVertexAttributeBinding[attributes.size()];
        int i = 0;
        for (var attr : attributes) {
            bindings[i] = new GlVertexAttributeBinding(i, attr);
            i++;
        }
        return bindings;
    }

    protected TessellationBinding[] makeTessellationBindingArray(CommandList commandList, RenderRegion.DeviceResources resources) {
        return new TessellationBinding[] {
                TessellationBinding.forVertexBuffer(resources.getVertexBuffer(), this.generateVertexAttributeBindings()),
                TessellationBinding.forElementBuffer(this.currentRenderPass.isSorted() ? resources.getIndexBuffer() : this.getSharedIndexBuffer(this.renderPassConfiguration.getPrimitiveTypeForPass(this.currentRenderPass), commandList).getBufferObject())
        };
    }

    protected GlTessellation createRegionTessellation(CommandList commandList, RenderRegion.DeviceResources resources) {
        var bindings = makeTessellationBindingArray(commandList, resources);
        GlVertexArrayTessellation tessellation = new GlVertexArrayTessellation(new GlVertexArray(), bindings);
        tessellation.init(commandList);

        return tessellation;
    }

    private static void executeDrawBatch(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType, MultiDrawBatch batch) {
        try (DrawCommandList drawCommandList = commandList.beginTessellating(tessellation)) {
            drawCommandList.multiDrawElementsBaseVertex(batch, primitiveType, GlIndexType.UNSIGNED_INT);
        }
    }

    @Override
    public void delete(CommandList commandList) {
        super.delete(commandList);

        this.sharedIndexBuffers.values().forEach(buffer -> buffer.delete(commandList));
        this.batch.delete();
    }
}
