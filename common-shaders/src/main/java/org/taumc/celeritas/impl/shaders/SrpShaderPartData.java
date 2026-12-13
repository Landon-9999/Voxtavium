package org.taumc.celeritas.impl.shaders;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SrpShaderPartData {
    private final Matrix4f pose = new Matrix4f();
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();
    private final EntityMaterialVertexData encoder;
    private float[] geometry;
    private int revision;
    private int[] vertices;
    private ByteBuffer midpoints;
    private ByteBuffer tangents;
    private boolean validMidpoints;
    private boolean validTangents;

    public SrpShaderPartData(EntityMaterialVertexData encoder) {
        this.encoder = encoder;
    }

    public boolean update(float[] geometry, int revision, Matrix4f pose) {
        if (geometry == null || geometry.length > 262144 * 8 || geometry.length % 32 != 0
                || !pose.isFinite()) return false;
        if (this.geometry == geometry && this.revision == revision) {
            if (this.pose.equals(pose)) return true;
        } else {
            this.validMidpoints = false;
        }
        this.geometry = null;
        this.validTangents = false;
        if (this.vertices == null || this.vertices.length != geometry.length) this.vertices = new int[geometry.length];
        for (int i = 0; i < geometry.length; i += 8) {
            pose.transformPosition(position.set(geometry[i], geometry[i + 1], geometry[i + 2]));
            pose.transformDirection(normal.set(geometry[i + 5], geometry[i + 6], geometry[i + 7]));
            if (!position.isFinite() || !normal.isFinite()) return false;
            this.vertices[i] = Float.floatToRawIntBits(position.x);
            this.vertices[i + 1] = Float.floatToRawIntBits(position.y);
            this.vertices[i + 2] = Float.floatToRawIntBits(position.z);
            this.vertices[i + 3] = Float.floatToRawIntBits(geometry[i + 3]);
            this.vertices[i + 4] = Float.floatToRawIntBits(geometry[i + 4]);
            this.vertices[i + 5] = Float.floatToRawIntBits(normal.x);
            this.vertices[i + 6] = Float.floatToRawIntBits(normal.y);
            this.vertices[i + 7] = Float.floatToRawIntBits(normal.z);
        }
        this.geometry = geometry;
        this.revision = revision;
        this.pose.set(pose);
        return true;
    }

    public void copyVertices(int[] target, int offset) {
        System.arraycopy(this.vertices, 0, target, offset, this.vertices.length);
    }

    public static int tangentOffset(int mask, int vertexCount) {
        return (mask & EntityMaterialProgramAttributes.MID_UV) != 0 ? vertexCount * 2 * Float.BYTES : 0;
    }

    public static int attributeBytes(int mask, int vertexCount) {
        return tangentOffset(mask, vertexCount)
                + ((mask & EntityMaterialProgramAttributes.TANGENT) != 0 ? vertexCount * Integer.BYTES : 0);
    }

    public boolean copyAttributes(ByteBuffer target, int mask, int firstVertex, int vertexCount) {
        if (this.vertices.length == 0) return true;
        int count = this.vertices.length / 8;
        if ((mask & EntityMaterialProgramAttributes.MID_UV) != 0) {
            if (!this.validMidpoints) {
                this.midpoints = storage(this.midpoints, count * 2 * Float.BYTES);
                if (!EntityMaterialVertexData.encodeSrpMidpoints(this.geometry, this.midpoints)) return false;
                this.validMidpoints = true;
            }
            target.put(firstVertex * 2 * Float.BYTES, this.midpoints.array(), 0, this.midpoints.limit());
        }
        if ((mask & EntityMaterialProgramAttributes.TANGENT) != 0) {
            if (!this.validTangents) {
                this.tangents = storage(this.tangents, count * Integer.BYTES);
                if (!this.encoder.encodeSrpTangents(this.vertices, this.tangents)) return false;
                this.validTangents = true;
            }
            target.put(tangentOffset(mask, vertexCount) + firstVertex * Integer.BYTES,
                    this.tangents.array(), 0, this.tangents.limit());
        }
        return true;
    }

    private static ByteBuffer storage(ByteBuffer previous, int size) {
        return previous != null && previous.capacity() == size
                ? previous : ByteBuffer.allocate(size).order(ByteOrder.nativeOrder());
    }
}
