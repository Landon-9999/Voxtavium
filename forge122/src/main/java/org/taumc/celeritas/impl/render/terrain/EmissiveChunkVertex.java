package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;

import java.util.Map;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class EmissiveChunkVertex implements ChunkVertexType {
    static final EmissiveChunkVertex COMPACT = new EmissiveChunkVertex(ChunkMeshFormats.select(true, false));
    static final EmissiveChunkVertex VANILLA_LIKE = new EmissiveChunkVertex(ChunkMeshFormats.select(false, false));

    private final ChunkVertexType base;
    private final GlVertexFormat format;

    private EmissiveChunkVertex(ChunkVertexType base) {
        this.base = base;
        int offset = base.getVertexFormat().getStride();
        this.format = GlVertexFormat.builder(offset + Integer.BYTES)
                .addAllElements(base.getVertexFormat())
                .addElement("a_EmissiveTexCoord", offset, GlVertexAttributeFormat.UNSIGNED_SHORT, 2, false, false)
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
        var defines = this.base.getDefines();
        defines.put("CELERITAS_BLOCK_EMISSIVES", "");
        return defines;
    }

    @Override
    public GlVertexFormat getVertexFormat() {
        return this.format;
    }

    @Override
    public ChunkVertexEncoder createEncoder() {
        var encoder = this.base.createEncoder();
        return (ptr, material, vertex, sectionIndex) -> {
            long uv = encoder.write(ptr, material, vertex, sectionIndex);
            LWJGL.memPutInt(uv, vertex.emissiveUv);
            return uv + Integer.BYTES;
        };
    }
}
