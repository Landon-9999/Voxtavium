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

    private ByteBuffer itemQuad(boolean mirrored, boolean rotated, float minU, float minV) {
        ByteBuffer model = quad(false, mirrored, rotated);
        ByteBuffer item = ByteBuffer.allocate(4 * 28).order(ByteOrder.nativeOrder());
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 24;
            item.putFloat(model.getFloat(offset)).putFloat(model.getFloat(offset + 4))
                    .putFloat(model.getFloat(offset + 8));
            item.putInt(0xFFFFFFFF);
            item.putFloat(minU + model.getFloat(offset + 12) / 16)
                    .putFloat(minV + model.getFloat(offset + 16) / 32);
            item.putInt(model.getInt(offset + 20));
        }
        item.flip();
        return item;
    }

    @Test
    void itemAtlasUvsAndTangentsSurviveColorBytesMirroringAndRotation() {
        for (boolean mirrored : new boolean[]{false, true}) {
            for (boolean rotated : new boolean[]{false, true}) {
                ByteBuffer source = itemQuad(mirrored, rotated, 0.25f, 0.75f);
                byte[] before = source.array().clone();
                source.position(24);
                ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
                ByteBuffer expected = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
                EntityMaterialVertexData encoder = new EntityMaterialVertexData();
                assertTrue(encoder.encode(quad(false, mirrored, rotated), 4, false, expected));
                assertTrue(encoder.encode(source, 4, EntityMaterialVertexData.Layout.ITEM, output));
                assertEquals(24, source.position());
                assertArrayEquals(before, source.array());
                assertEquals(48, output.remaining());
                for (int vertex = 0; vertex < 4; vertex++) {
                    int offset = vertex * 12;
                    assertEquals(0.28125f, output.getFloat(offset));
                    assertEquals(0.765625f, output.getFloat(offset + 4));
                    assertEquals(expected.getInt(offset + 8), output.getInt(offset + 8));
                    for (int axis = 0; axis < 2; axis++) {
                        float uv = source.getFloat(vertex * 28 + 16 + axis * 4);
                        float mid = output.getFloat(offset + axis * 4);
                        float relative = uv - mid;
                        float size = Math.abs(relative) * 2;
                        float start = Math.min(uv, mid - relative);
                        float reconstructed = (Math.signum(relative) * 0.5f + 0.5f) * size + start;
                        assertEquals(uv, reconstructed);
                    }
                }
            }
        }
    }

    @Test
    void itemFacesKeepSeparateAtlasRegions() {
        ByteBuffer source = ByteBuffer.allocate(8 * 28).order(ByteOrder.nativeOrder());
        source.put(itemQuad(false, false, 0.25f, 0.75f));
        source.put(itemQuad(true, true, 0.5f, 0.125f));
        source.flip();
        ByteBuffer output = ByteBuffer.allocate(96).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(source, 8, EntityMaterialVertexData.Layout.ITEM, output));
        for (int vertex = 0; vertex < 8; vertex++) {
            assertEquals(vertex < 4 ? 0.28125f : 0.53125f, output.getFloat(vertex * 12));
            assertEquals(vertex < 4 ? 0.765625f : 0.140625f, output.getFloat(vertex * 12 + 4));
            assertEquals(vertex < 4 ? 127 : 0, output.get(vertex * 12 + 8));
            assertEquals(vertex < 4 ? 0 : 127, output.get(vertex * 12 + 10));
        }
    }

    @Test
    void malformedItemDataIsRejectedBeforeUpload() {
        EntityMaterialVertexData encoder = new EntityMaterialVertexData();
        ByteBuffer source = itemQuad(false, false, 0.25f, 0.75f);
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertFalse(encoder.encode(source, 3, EntityMaterialVertexData.Layout.ITEM, output));
        assertFalse(encoder.encode(source, 4, EntityMaterialVertexData.Layout.ITEM, ByteBuffer.allocate(47)));
        source.limit(source.limit() - 1);
        assertFalse(encoder.encode(source, 4, EntityMaterialVertexData.Layout.ITEM, output));
        source.clear();
        source.putFloat(16, Float.NaN);
        assertFalse(encoder.encode(source, 4, EntityMaterialVertexData.Layout.ITEM, output));
        source.putFloat(16, 0.25f).putInt(24, 0);
        assertFalse(encoder.encode(source, 4, EntityMaterialVertexData.Layout.ITEM, output));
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
