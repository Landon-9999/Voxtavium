package org.taumc.celeritas.impl.shaders;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FastEntityMaterialBatch {
    private static final int VERTEX_STRIDE = 24;
    private final EntityMaterialVertexData encoder = new EntityMaterialVertexData();
    private ByteBuffer vertices = BufferUtils.createByteBuffer(4096 * VERTEX_STRIDE);
    private ByteBuffer attributes = BufferUtils.createByteBuffer(4096 * EntityMaterialVertexData.STRIDE);
    private final FloatBuffer normal = BufferUtils.createFloatBuffer(4);
    private final FloatBuffer texture = BufferUtils.createFloatBuffer(4);
    private final FloatBuffer midpoint = BufferUtils.createFloatBuffer(4);
    private final FloatBuffer tangentValue = BufferUtils.createFloatBuffer(4);
    private int vertexArray;
    private int vertexBuffer;
    private int attributeBuffer;

    public void begin() {
        vertices.clear();
    }

    public void vertex(float x, float y, float z, float u, float v, int normal) {
        if (vertices.remaining() < VERTEX_STRIDE) {
            ByteBuffer expanded = BufferUtils.createByteBuffer(Math.multiplyExact(vertices.capacity(), 2));
            vertices.flip();
            expanded.put(vertices);
            vertices = expanded;
        }
        vertices.putFloat(x).putFloat(y).putFloat(z).putFloat(u).putFloat(v);
        vertices.put((byte) normal).put((byte) (normal >>> 8)).put((byte) (normal >>> 16)).put((byte) 0);
    }

    public void draw(int mask, boolean tessellating) {
        int count = vertices.position() / VERTEX_STRIDE;
        if (count == 0) return;
        vertices.flip();
        boolean midUv = (mask & EntityMaterialProgramAttributes.MID_UV) != 0;
        boolean tangent = (mask & EntityMaterialProgramAttributes.TANGENT) != 0;
        if (midUv || tangent) {
            int required = Math.multiplyExact(count, EntityMaterialVertexData.STRIDE);
            if (attributes.capacity() < required) attributes = BufferUtils.createByteBuffer(required);
            if (!encoder.encode(vertices, count, EntityMaterialVertexData.Layout.MODEL, attributes, midUv, tangent)) {
                midUv = false;
                tangent = false;
            }
        }

        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int vbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int clientTexture = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glGetFloatv(GL11.GL_CURRENT_NORMAL, normal);
        GL20.glGetVertexAttribfv(12, GL20.GL_CURRENT_VERTEX_ATTRIB, midpoint);
        GL20.glGetVertexAttribfv(13, GL20.GL_CURRENT_VERTEX_ATTRIB, tangentValue);
        try {
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glGetFloatv(GL11.GL_CURRENT_TEXTURE_COORDS, texture);
            GL13.glActiveTexture(activeTexture);
            if (vertexArray == 0) vertexArray = GL30.glGenVertexArrays();
            if (vertexBuffer == 0) vertexBuffer = GL15.glGenBuffers();
            if (attributeBuffer == 0) attributeBuffer = GL15.glGenBuffers();
            GL30.glBindVertexArray(vertexArray);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW);
            GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, VERTEX_STRIDE, 0L);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, VERTEX_STRIDE, 12L);
            GL11.glNormalPointer(GL11.GL_BYTE, VERTEX_STRIDE, 20L);
            if (midUv || tangent) {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, attributeBuffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, attributes, GL15.GL_STREAM_DRAW);
            }
            if (midUv) {
                GL20.glVertexAttribPointer(12, 2, GL11.GL_FLOAT, false, EntityMaterialVertexData.STRIDE, 0L);
                GL20.glEnableVertexAttribArray(12);
            } else {
                GL20.glDisableVertexAttribArray(12);
            }
            if (tangent) {
                GL20.glVertexAttribPointer(13, 4, GL11.GL_BYTE, true, EntityMaterialVertexData.STRIDE, 8L);
                GL20.glEnableVertexAttribArray(13);
            } else {
                GL20.glDisableVertexAttribArray(13);
            }
            if (tessellating) {
                HandPatchDraw.draw(GL11.GL_QUADS, 0, count);
            } else {
                GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
            }
        } finally {
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL13.glClientActiveTexture(clientTexture);
            GL13.glActiveTexture(activeTexture);
            GL11.glNormal3f(normal.get(0), normal.get(1), normal.get(2));
            GL13.glMultiTexCoord4f(GL13.GL_TEXTURE0, texture.get(0), texture.get(1), texture.get(2), texture.get(3));
            GL20.glVertexAttrib4fv(12, midpoint);
            GL20.glVertexAttrib4fv(13, tangentValue);
            vertices.clear();
        }
    }

    public void delete() {
        if (vertexArray != 0) GL30.glDeleteVertexArrays(vertexArray);
        if (vertexBuffer != 0) GL15.glDeleteBuffers(vertexBuffer);
        if (attributeBuffer != 0) GL15.glDeleteBuffers(attributeBuffer);
        vertexArray = 0;
        vertexBuffer = 0;
        attributeBuffer = 0;
        vertices.clear();
    }
}
