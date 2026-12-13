package org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexExtendedData;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;

import java.util.Map;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class ExtendedChunkVertex implements ChunkVertexType {
    private static final int EXTRA_BYTES = 20;
    private final ChunkVertexType base;
    private final GlVertexFormat format;

    public ExtendedChunkVertex(ChunkVertexType base) {
        this.base = base;
        int offset = base.getVertexFormat().getStride();
        this.format = GlVertexFormat.builder(offset + EXTRA_BYTES)
                .addAllElements(base.getVertexFormat())
                .addElement("mc_midTexCoord", offset, GlVertexAttributeFormat.UNSIGNED_SHORT, 2, false, false)
                .addElement("at_tangent", offset + 4, GlVertexAttributeFormat.BYTE, 4, true, false)
                .addElement("iris_Normal", offset + 8, GlVertexAttributeFormat.BYTE, 3, true, false)
                .addElement("mc_Entity", offset + 12, GlVertexAttributeFormat.SHORT, 2, false, false)
                .addElement("at_midBlock", offset + 16, GlVertexAttributeFormat.BYTE, 4, false, false)
                .build();
    }

    @Override
    public float getPositionScale() {
        return this.base.getPositionScale();
    }

    @Override
    public float getPositionOffset() {
        return this.base.getPositionOffset();
    }

    @Override
    public float getTextureScale() {
        return this.base.getTextureScale();
    }

    @Override
    public Map<String, String> getDefines() {
        return this.base.getDefines();
    }

    @Override
    public GlVertexFormat getVertexFormat() {
        return this.format;
    }

    @Override
    public ChunkVertexEncoder createEncoder() {
        ChunkVertexEncoder encoder = this.base.createEncoder();
        return (ptr, material, vertex, sectionIndex) -> {
            long extra = encoder.write(ptr, material, vertex, sectionIndex);
            ChunkVertexExtendedData.Data data = ChunkVertexExtendedData.current();
            LWJGL.memPutInt(extra, data.midTexCoord);
            LWJGL.memPutInt(extra + 4, data.tangent);
            LWJGL.memPutInt(extra + 8, data.normal);
            LWJGL.memPutShort(extra + 12, data.blockId);
            LWJGL.memPutShort(extra + 14, data.renderType);
            int midBlock = ChunkVertexExtendedData.computeMidBlock(vertex.x, vertex.y, vertex.z, data.localX, data.localY, data.localZ);
            LWJGL.memPutInt(extra + 16, midBlock | (data.lightValue << 24));
            return extra + EXTRA_BYTES;
        };
    }
}
