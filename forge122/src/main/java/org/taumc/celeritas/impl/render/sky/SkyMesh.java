package org.taumc.celeritas.impl.render.sky;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

final class SkyMesh {
    private final FloatBuffer positions;
    private final IntBuffer colors;
    private final float[] horizontal;
    private final float[] vertical;
    private int positionBuffer;
    private int colorBuffer;
    private int lastRgb;
    private float lastOpacity = Float.NaN;
    private boolean colorsDirty;

    SkyMesh(int vertices) {
        this.positions = BufferUtils.createFloatBuffer(vertices * 3);
        this.colors = BufferUtils.createByteBuffer(vertices * 4).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        this.horizontal = new float[vertices];
        this.vertical = new float[vertices];
    }

    void vertex(double x, double y, double z, float horizontal, float vertical) {
        int index = this.positions.position() / 3;
        this.positions.put((float) x).put((float) y).put((float) z);
        this.horizontal[index] = horizontal;
        this.vertical[index] = vertical;
    }

    void tint(float red, float green, float blue, float opacity) {
        int rgb = ((int) (red * 255) & 255) | (((int) (green * 255) & 255) << 8) | (((int) (blue * 255) & 255) << 16);
        if (rgb == this.lastRgb && opacity == this.lastOpacity) return;
        for (int i = 0; i < this.horizontal.length; i++) {
            int alpha = (int) (this.horizontal[i] * opacity * this.vertical[i] * 255);
            this.colors.put(i, rgb | (alpha << 24));
        }
        this.lastRgb = rgb;
        this.lastOpacity = opacity;
        this.colorsDirty = true;
    }

    void draw(boolean useVbo, boolean upperHalf) {
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        try {
            if (useVbo) {
                boolean uploadPositions = this.positionBuffer == 0;
                if (uploadPositions) {
                    this.positionBuffer = GL15.glGenBuffers();
                    this.colorBuffer = GL15.glGenBuffers();
                }
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.positionBuffer);
                if (uploadPositions) {
                    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, this.positions.rewind(), GL15.GL_STATIC_DRAW);
                    this.colorsDirty = true;
                }
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 0, 0L);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.colorBuffer);
                if (this.colorsDirty) {
                    GL15.glBufferData(GL15.GL_ARRAY_BUFFER, this.colors, GL15.GL_STREAM_DRAW);
                    this.colorsDirty = false;
                }
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 0, 0L);
            } else {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 0, this.positions.rewind());
                GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 0, this.colors);
            }
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
            int first = upperHalf ? this.colors.capacity() / 2 : 0;
            GL11.glDrawArrays(GL11.GL_QUADS, first, this.colors.capacity() - first);
        } finally {
            GL11.glPopClientAttrib();
        }
    }

    void destroy() {
        if (this.positionBuffer != 0) {
            GL15.glDeleteBuffers(this.positionBuffer);
            GL15.glDeleteBuffers(this.colorBuffer);
            this.positionBuffer = 0;
            this.colorBuffer = 0;
        }
    }
}
