/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class EntityMaterialVertexDataTest {
    private ByteBuffer quad(boolean floatNormals, boolean mirrored, boolean rotated) {
        ByteBuffer buffer = ByteBuffer.allocate(4 * (floatNormals ? 32 : 24)).order(ByteOrder.nativeOrder());
        float[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (float[] corner : corners) {
            float x = corner[0], y = corner[1];
            buffer.putFloat(rotated ? 0 : x).putFloat(y).putFloat(rotated ? -x : 0);
            buffer.putFloat(mirrored ? 1 - x : x).putFloat(y);
            if (floatNormals) {
                buffer.putFloat(rotated ? 1 : 0).putFloat(0).putFloat(rotated ? 0 : 1);
            } else {
                buffer.put((byte) (rotated ? 127 : 0)).put((byte) 0).put((byte) (rotated ? 0 : 127)).put((byte) 0);
            }
        }
        buffer.flip();
        return buffer;
    }

    @Test
    void vanillaAndSrpLayoutsProduceTheSameUvBasisWithoutChangingSource() {
        for (boolean floatNormals : new boolean[]{false, true}) {
            ByteBuffer source = quad(floatNormals, false, false);
            byte[] before = source.array().clone();
            source.position(20);
            ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
            assertTrue(new EntityMaterialVertexData().encode(source, 4, floatNormals, output));
            assertEquals(20, source.position());
            assertArrayEquals(before, source.array());
            for (int vertex = 0; vertex < 4; vertex++) {
                int offset = vertex * 12;
                assertEquals(0.5f, output.getFloat(offset));
                assertEquals(0.5f, output.getFloat(offset + 4));
                assertEquals(127, output.get(offset + 8));
                assertEquals(0, output.get(offset + 9));
                assertEquals(0, output.get(offset + 10));
                assertEquals(-127, output.get(offset + 11));
            }
        }
    }

    @Test
    void mirroredUvsReverseTangentAndHandedness() {
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(quad(false, true, false), 4, false, output));
        assertEquals(-127, output.get(8));
        assertEquals(127, output.get(11));
    }

    @Test
    void rotatedGeometryRotatesItsTangent() {
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(quad(true, false, true), 4, true, output));
        assertEquals(0, output.get(8));
        assertEquals(-127, output.get(10));
        assertEquals(-127, output.get(11));
    }

    @Test
    void degenerateUvsHaveAFiniteNonzeroFallback() {
        ByteBuffer source = quad(false, false, false);
        for (int vertex = 0; vertex < 4; vertex++) {
            source.putFloat(vertex * 24 + 12, 0).putFloat(vertex * 24 + 16, 0);
        }
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(source, 4, false, output));
        assertTrue(output.get(8) != 0 || output.get(9) != 0 || output.get(10) != 0);
        assertEquals(0, output.get(10));
    }

    @Test
    void malformedGeometryAndPartialQuadsAreRejected() {
        EntityMaterialVertexData encoder = new EntityMaterialVertexData();
        ByteBuffer source = quad(false, false, false);
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertFalse(encoder.encode(source, 3, false, output));
        assertFalse(encoder.encode(source, 8, false, output));
        assertFalse(encoder.encode(source, 4, false, ByteBuffer.allocate(47)));
        source.putFloat(0, Float.NaN);
        assertFalse(encoder.encode(source, 4, false, output));
        source = quad(true, false, false);
        source.putFloat(20, 0).putFloat(24, 0).putFloat(28, 0);
        assertFalse(encoder.encode(source, 4, true, output));
    }
}
