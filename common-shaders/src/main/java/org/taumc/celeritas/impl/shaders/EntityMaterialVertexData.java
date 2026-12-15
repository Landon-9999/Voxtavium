/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import org.embeddedt.embeddium.api.util.NormI8;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexExtendedData;
import org.embeddedt.embeddium.impl.util.QuadUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class EntityMaterialVertexData {
    public static final int STRIDE = 12;
    private final ChunkVertexEncoder.Vertex[] quad = ChunkVertexEncoder.Vertex.uninitializedQuad();

    public enum Layout {
        MODEL(24, 12, 20, false),
        SRP_MODEL(32, 12, 20, true),
        ITEM(28, 16, 24, false),
        BLOCK(28, 16, -1, false);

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

        public int attributeStride(boolean tangents) {
            return this == BLOCK && tangents ? STRIDE + Integer.BYTES : STRIDE;
        }
    }

    public boolean encode(ByteBuffer source, int count, boolean floatNormals, ByteBuffer target) {
        return encode(source, count, floatNormals ? Layout.SRP_MODEL : Layout.MODEL, target);
    }

    static boolean encodeSrpMidpoints(float[] geometry, ByteBuffer target) {
        if (geometry.length == 0 || geometry.length % 32 != 0
                || geometry.length / 8 * 2 * Float.BYTES > target.capacity()) return false;
        target.clear();
        for (int first = 0; first < geometry.length; first += 32) {
            float midU = 0, midV = 0;
            for (int i = first; i < first + 32; i += 8) {
                float u = geometry[i + 3], v = geometry[i + 4];
                if (!Float.isFinite(u) || !Float.isFinite(v)) return false;
                midU += u * 0.25f;
                midV += v * 0.25f;
            }
            for (int i = 0; i < 4; i++) target.putFloat(midU).putFloat(midV);
        }
        target.flip();
        return true;
    }

    boolean encodeSrpTangents(int[] source, ByteBuffer target) {
        if (source.length == 0 || source.length % 32 != 0
                || source.length / 8 * Integer.BYTES > target.capacity()) return false;
        boolean littleEndian = target.order() == ByteOrder.LITTLE_ENDIAN;
        target.clear();
        for (int first = 0; first < source.length; first += 32) {
            for (int i = 0; i < 4; i++) {
                int offset = first + i * 8;
                ChunkVertexEncoder.Vertex vertex = this.quad[i];
                vertex.x = Float.intBitsToFloat(source[offset]);
                vertex.y = Float.intBitsToFloat(source[offset + 1]);
                vertex.z = Float.intBitsToFloat(source[offset + 2]);
                vertex.u = Float.intBitsToFloat(source[offset + 3]);
                vertex.v = Float.intBitsToFloat(source[offset + 4]);
                if (!Float.isFinite(vertex.x) || !Float.isFinite(vertex.y) || !Float.isFinite(vertex.z)
                        || !Float.isFinite(vertex.u) || !Float.isFinite(vertex.v)) return false;
            }
            int lastX = 0, lastY = 0, lastZ = 0, lastNormal = Integer.MIN_VALUE, tangent = 0;
            for (int i = 0; i < 4; i++) {
                int offset = first + i * 8 + 5;
                int x = source[offset], y = source[offset + 1], z = source[offset + 2];
                if (i == 0 || x != lastX || y != lastY || z != lastZ) {
                    float nx = Float.intBitsToFloat(x), ny = Float.intBitsToFloat(y), nz = Float.intBitsToFloat(z);
                    float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (!Float.isFinite(length) || length < 1.0e-8f) return false;
                    int normal = NormI8.pack(nx / length, ny / length, nz / length);
                    if (normal != lastNormal) {
                        tangent = ChunkVertexExtendedData.computeTangent(this.quad, normal);
                        if ((tangent & 0xFFFFFF) == 0) return false;
                        lastNormal = normal;
                    }
                    lastX = x;
                    lastY = y;
                    lastZ = z;
                }
                target.putInt(littleEndian ? tangent : Integer.reverseBytes(tangent));
            }
        }
        target.flip();
        return true;
    }

    public boolean encode(ByteBuffer source, int count, Layout layout, ByteBuffer target) {
        return encode(source, count, layout, target, true, true);
    }

    public boolean encode(ByteBuffer source, int count, Layout layout, ByteBuffer target,
            boolean midTexCoord, boolean tangents) {
        int stride = layout.stride;
        boolean floatNormals = layout.floatNormals;
        if (count <= 0 || count % 4 != 0 || (long) count * stride > source.limit()
                || (long) count * layout.attributeStride(tangents) > target.capacity()) return false;
        target.clear();
        for (int first = 0; first < count; first += 4) {
            float midU = 0, midV = 0;
            for (int i = 0; i < 4; i++) {
                int offset = (first + i) * stride;
                ChunkVertexEncoder.Vertex vertex = this.quad[i];
                if (tangents) {
                    vertex.x = source.getFloat(offset);
                    vertex.y = source.getFloat(offset + 4);
                    vertex.z = source.getFloat(offset + 8);
                    if (!Float.isFinite(vertex.x) || !Float.isFinite(vertex.y) || !Float.isFinite(vertex.z)) return false;
                }
                vertex.u = source.getFloat(offset + layout.uvOffset);
                vertex.v = source.getFloat(offset + layout.uvOffset + 4);
                if (!Float.isFinite(vertex.u) || !Float.isFinite(vertex.v)) return false;
                if (midTexCoord) {
                    midU += vertex.u * 0.25f;
                    midV += vertex.v * 0.25f;
                }
            }
            if (layout == Layout.BLOCK && tangents) {
                int normal = QuadUtil.calculateNormal(this.quad);
                int tangent = ChunkVertexExtendedData.computeTangent(this.quad, normal);
                for (int i = 0; i < 4; i++) {
                    target.putFloat(midU).putFloat(midV);
                    putPacked(target, tangent);
                    putPacked(target, normal);
                }
                continue;
            }
            int lastNormal = Integer.MIN_VALUE, tangent = 0;
            for (int i = 0; i < 4; i++) {
                if (!tangents) {
                    target.putFloat(midU).putFloat(midV).putInt(0);
                    continue;
                }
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
                putPacked(target, tangent);
            }
        }
        target.flip();
        return true;
    }

    private static void putPacked(ByteBuffer target, int value) {
        target.putInt(target.order() == ByteOrder.LITTLE_ENDIAN ? value : Integer.reverseBytes(value));
    }
}
