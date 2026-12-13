package org.embeddedt.embeddium.impl.render.chunk.vertex.format;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.ExtendedChunkVertex;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.VanillaLikeChunkVertex;

public class ChunkMeshFormats {
    private static final ChunkVertexType BASE_COMPACT = new CompactChunkVertex();
    private static final ChunkVertexType BASE_VANILLA_LIKE = new VanillaLikeChunkVertex();
    public static final ChunkVertexType COMPACT = new ExtendedChunkVertex(BASE_COMPACT);
    public static final ChunkVertexType VANILLA_LIKE = new ExtendedChunkVertex(BASE_VANILLA_LIKE);

    public static ChunkVertexType select(boolean compact, boolean extended) {
        if (extended) return compact ? COMPACT : VANILLA_LIKE;
        return compact ? BASE_COMPACT : BASE_VANILLA_LIKE;
    }
}
