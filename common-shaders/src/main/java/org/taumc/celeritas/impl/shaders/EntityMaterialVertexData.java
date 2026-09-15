/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import org.embeddedt.embeddium.api.util.NormI8;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexExtendedData;

import java.nio.ByteBuffer;

public final class EntityMaterialVertexData {
    public static final int STRIDE = 12;
    private final ChunkVertexEncoder.Vertex[] quad = ChunkVertexEncoder.Vertex.uninitializedQuad();

    public enum Layout {
        MODEL(24, 12, 20, false),
        SRP_MODEL(32, 12, 20, true),
        ITEM(28, 16, 24, false);

        private final int stride;
        private final int uvOffset;
        private final int normalOffset;
        private final boolean floatNormals;

        Layout(int stride, int uvOffset, int normalOffset, boolean floatNormals) {
            this.stride = stride;
            this.uvOffset = uvOffset;
            this.normalOffset = normalOffset;
            this.floatNormals = floatNormals;
        }
    }

    public boolean encode(ByteBuffer source, int count, boolean floatNormals, ByteBuffer target) {
        return encode(source, count, floatNormals ? Layout.SRP_MODEL : Layout.MODEL, target);
    }

    public boolean encode(ByteBuffer source, int count, Layout layout, ByteBuffer target) {
        int stride = layout.stride;
        boolean floatNormals = layout.floatNormals;
        if (count <= 0 || count % 4 != 0 || (long) count * stride > source.limit()
                || (long) count * STRIDE > target.capacity()) return false;
        target.clear();
        for (int first = 0; first < count; first += 4) {
            float midU = 0, midV = 0;
            for (int i = 0; i < 4; i++) {
                int offset = (first + i) * stride;
                ChunkVertexEncoder.Vertex vertex = this.quad[i];
                vertex.x = source.getFloat(offset);
                vertex.y = source.getFloat(offset + 4);
                vertex.z = source.getFloat(offset + 8);
                vertex.u = source.getFloat(offset + layout.uvOffset);
                vertex.v = source.getFloat(offset + layout.uvOffset + 4);
                if (!Float.isFinite(vertex.x) || !Float.isFinite(vertex.y) || !Float.isFinite(vertex.z)
                        || !Float.isFinite(vertex.u) || !Float.isFinite(vertex.v)) return false;
                midU += vertex.u * 0.25f;
                midV += vertex.v * 0.25f;
            }
            int lastNormal = Integer.MIN_VALUE, tangent = 0;
            for (int i = 0; i < 4; i++) {
                int offset = (first + i) * stride + layout.normalOffset;
                float nx = floatNormals ? source.getFloat(offset) : source.get(offset) / 127.0f;
                float ny = floatNormals ? source.getFloat(offset + 4) : source.get(offset + 1) / 127.0f;
                float nz = floatNormals ? source.getFloat(offset + 8) : source.get(offset + 2) / 127.0f;
                float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (!Float.isFinite(length) || length < 1.0e-8f) return false;
                int normal = NormI8.pack(nx / length, ny / length, nz / length);
                if (normal != lastNormal) {
                    tangent = ChunkVertexExtendedData.computeTangent(this.quad, normal);
                    if ((tangent & 0xFFFFFF) == 0) return false;
                    lastNormal = normal;
                }
                target.putFloat(midU).putFloat(midV);
                target.put((byte) tangent).put((byte) (tangent >>> 8))
                        .put((byte) (tangent >>> 16)).put((byte) (tangent >>> 24));
            }
        }
        target.flip();
        return true;
    }
}
