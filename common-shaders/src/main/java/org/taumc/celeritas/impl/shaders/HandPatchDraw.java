package org.taumc.celeritas.impl.shaders;

import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL40;

import java.nio.ByteBuffer;

public final class HandPatchDraw {
    private static int quadIndices;
    private static int quadCapacity;

    private HandPatchDraw() {
    }

    public static void draw(int mode, int first, int count) {
        int previousSize = GL11.glGetInteger(GL40.GL_PATCH_VERTICES);
        if (previousSize != 3) GL40.glPatchParameteri(GL40.GL_PATCH_VERTICES, 3);
        try {
            switch (mode) {
                case GL11.GL_TRIANGLES -> GL11.glDrawArrays(GL40.GL_PATCHES, first, count);
                case GL11.GL_QUADS -> drawQuads(first, count / 4);
                default -> throw new IllegalArgumentException("Not a hand patch source: " + mode);
            }
        } finally {
            if (previousSize != 3) GL40.glPatchParameteri(GL40.GL_PATCH_VERTICES, previousSize);
        }
    }

    private static void drawQuads(int first, int quads) {
        if (quads == 0) return;
        int previousBuffer = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        boolean restart = GL11.glIsEnabled(GL31.GL_PRIMITIVE_RESTART);
        if (quadIndices == 0) quadIndices = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, quadIndices);
        try {
            if (quads > quadCapacity) grow(quads);
            if (restart) GL11.glDisable(GL31.GL_PRIMITIVE_RESTART);
            try {
                GL32.glDrawElementsBaseVertex(GL40.GL_PATCHES, quads * 6, GL11.GL_UNSIGNED_INT, 0L, first);
            } finally {
                if (restart) GL11.glEnable(GL31.GL_PRIMITIVE_RESTART);
            }
        } finally {
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, previousBuffer);
        }
    }

    private static void grow(int quads) {
        int capacity = Math.max(quads, Math.max(64, quadCapacity * 2));
        int bytes = Math.multiplyExact(capacity, 6 * Integer.BYTES);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, bytes, GL15.GL_STATIC_DRAW);
        quadCapacity = 0;
        ByteBuffer data = GL30.glMapBufferRange(GL15.GL_ELEMENT_ARRAY_BUFFER, 0, bytes, GL30.GL_MAP_WRITE_BIT);
        if (data == null) throw new IllegalStateException("Could not map hand patch indices");
        try {
            QuadPrimitiveType.TRIANGULATED.generateSimpleIndexBuffer(data, capacity);
        } finally {
            if (!GL15.glUnmapBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER)) {
                throw new IllegalStateException("Hand patch index buffer contents lost");
            }
        }
        quadCapacity = capacity;
    }

    public static void destroy() {
        if (quadIndices != 0) GL15.glDeleteBuffers(quadIndices);
        quadIndices = 0;
        quadCapacity = 0;
    }
}
