package org.taumc.celeritas.impl.shaders;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SrpShaderPartData {
    private final Matrix4f pose = new Matrix4f();
    private final Vector3f position = new Vector3f();
    private final Vector3f normal = new Vector3f();
    private final EntityMaterialVertexData encoder = new EntityMaterialVertexData();
    private float[] geometry;
    private int revision;
    private boolean extended;
    private boolean validAttributes;
    private int[] vertices;
    private ByteBuffer attributes;

    public boolean update(float[] geometry, int revision, Matrix4f pose, boolean extended) {
        if (geometry == null || geometry.length > 262144 * 8 || geometry.length % 32 != 0
                || !pose.isFinite()) return false;
        if (this.geometry == geometry && this.revision == revision && this.extended == extended
                && this.pose.equals(pose)) return true;
        this.geometry = null;
        this.validAttributes = false;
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
        if (extended) {
            int size = geometry.length / 8 * EntityMaterialVertexData.STRIDE;
            if (this.attributes == null || this.attributes.capacity() != size) {
                this.attributes = ByteBuffer.allocate(size).order(ByteOrder.nativeOrder());
            }
            this.validAttributes = size == 0 || this.encoder.encodeSrp(this.vertices, this.attributes);
        }
        this.geometry = geometry;
        this.revision = revision;
        this.pose.set(pose);
        this.extended = extended;
        return true;
    }

    public void copyVertices(int[] target, int offset) {
        System.arraycopy(this.vertices, 0, target, offset, this.vertices.length);
    }

    public boolean copyAttributes(ByteBuffer target) {
        if (!this.validAttributes) return false;
        target.put(this.attributes.array(), 0, this.attributes.limit());
        return true;
    }
}
