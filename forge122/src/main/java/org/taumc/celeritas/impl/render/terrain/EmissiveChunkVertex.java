package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;

import java.util.Map;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class EmissiveChunkVertex implements ChunkVertexType {
    static final EmissiveChunkVertex COMPACT = new EmissiveChunkVertex(true);
    static final EmissiveChunkVertex VANILLA_LIKE = new EmissiveChunkVertex(false);

    private final ChunkVertexType base;
    private final GlVertexFormat format;

    private EmissiveChunkVertex(boolean compact) {
        this.base = ChunkMeshFormats.select(compact, false);
        int offset = base.getVertexFormat().getStride();
        var type = compact ? GlVertexAttributeFormat.UNSIGNED_SHORT : GlVertexAttributeFormat.FLOAT;
        this.format = GlVertexFormat.builder(offset + 2 * type.size())
                .addAllElements(base.getVertexFormat())
                .addElement("a_EmissiveTexCoord", offset, type, 2, false, false)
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
        if (this == COMPACT) {
            return (ptr, material, vertex, sectionIndex) -> {
                long uv = encoder.write(ptr, material, vertex, sectionIndex);
                int packed = 0;
                if (vertex.emissiveU >= 0) {
                    int x = Math.round(vertex.emissiveU * 32768.0f) + 1;
                    int y = Math.round(vertex.emissiveV * 32768.0f) + 1;
                    packed = x | (y << 16);
                }
                LWJGL.memPutInt(uv, packed);
                return uv + Integer.BYTES;
            };
        }
        return (ptr, material, vertex, sectionIndex) -> {
            long uv = encoder.write(ptr, material, vertex, sectionIndex);
            LWJGL.memPutFloat(uv, vertex.emissiveU);
            LWJGL.memPutFloat(uv + Float.BYTES, vertex.emissiveV);
            return uv + 2 * Float.BYTES;
        };
    }
}
