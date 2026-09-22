package org.taumc.celeritas.impl.render.terrain;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;
import org.taumc.celeritas.core.rfb.state.BatchGlState;

public final class RetainedItemGlint {
    private int vertexArray;
    private int vertexBuffer;
    private final int vertexCount;

    public RetainedItemGlint(int[] vertices) {
        if (vertices.length == 0 || vertices.length % 28 != 0) {
            throw new IllegalArgumentException("Expected complete ITEM quads");
        }
        this.vertexCount = vertices.length / 7;
        int previousArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int previousTexture = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        var data = MemoryUtil.memAllocInt(vertices.length);
        try {
            data.put(vertices).flip();
            this.vertexArray = GL30.glGenVertexArrays();
            this.vertexBuffer = GL15.glGenBuffers();
            GL30.glBindVertexArray(this.vertexArray);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vertexBuffer);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 28, 0L);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 28, 12L);
            GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
            GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 28, 16L);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glNormalPointer(GL11.GL_BYTE, 28, 24L);
            GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
        } catch (RuntimeException | Error exception) {
            this.delete();
            throw exception;
        } finally {
            GL30.glBindVertexArray(previousArray);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousBuffer);
            GL13.glClientActiveTexture(previousTexture);
            MemoryUtil.memFree(data);
        }
    }

    public static boolean canDraw() {
        return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0;
    }

    public void draw() {
        BatchGlState state = BatchGlState.current();
        int previousArray = state == null ? GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING)
                : state.vertexArrayBinding();
        long savedBindings = state == null ? 0 : state.saveClientArrayBindings();
        try {
            GL30.glBindVertexArray(this.vertexArray);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, this.vertexCount);
        } finally {
            GL30.glBindVertexArray(previousArray);
            if (state != null) state.restoreClientArrayBindings(savedBindings);
        }
    }

    public void delete() {
        if (this.vertexArray != 0) GL30.glDeleteVertexArrays(this.vertexArray);
        if (this.vertexBuffer != 0) GL15.glDeleteBuffers(this.vertexBuffer);
        this.vertexArray = 0;
        this.vertexBuffer = 0;
    }
}
