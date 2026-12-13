/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class EntityMaterialVertexDataTest {
    @Test
    void selectiveAttributesMatchTheFullEncoding() {
        EntityMaterialVertexData encoder = new EntityMaterialVertexData();
        for (ByteOrder order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            for (boolean mirrored : new boolean[]{false, true}) {
                for (boolean rotated : new boolean[]{false, true}) {
                    ByteBuffer[] sources = {quad(false, mirrored, rotated), quad(true, mirrored, rotated),
                            itemQuad(mirrored, rotated, 0.25f, 0.75f)};
                    EntityMaterialVertexData.Layout[] layouts = EntityMaterialVertexData.Layout.values();
                    for (int layout = 0; layout < sources.length; layout++) {
                        ByteBuffer source = sources[layout];
                        byte[] before = source.array().clone();
                        ByteBuffer full = ByteBuffer.allocate(48).order(order);
                        assertTrue(encoder.encode(source, 4, layouts[layout], full));
                        for (int mask = 1; mask <= 3; mask++) {
                            ByteBuffer selective = ByteBuffer.allocate(48).order(order);
                            assertTrue(encoder.encode(source, 4, layouts[layout], selective,
                                    (mask & 1) != 0, (mask & 2) != 0));
                            assertEquals(48, selective.remaining());
                            for (int vertex = 0; vertex < 4; vertex++) {
                                for (int field = 0; field < 12; field++) {
                                    boolean enabled = (mask & (field < 8 ? 1 : 2)) != 0;
                                    assertEquals(enabled ? full.get(vertex * 12 + field) : 0,
                                            selective.get(vertex * 12 + field));
                                }
                            }
                        }
                        assertArrayEquals(before, source.array());
                    }
                }
            }
        }
    }

    @Test
    void midpointOnlyEncodingDoesNotRequirePositionsOrNormals() {
        EntityMaterialVertexData encoder = new EntityMaterialVertexData();
        ByteBuffer source = quad(true, false, false);
        for (int vertex = 0; vertex < 4; vertex++) {
            source.putFloat(vertex * 32, Float.NaN);
            source.putFloat(vertex * 32 + 20, Float.NaN);
        }
        ByteBuffer output = ByteBuffer.allocate(48).order(ByteOrder.nativeOrder());
        assertFalse(encoder.encode(source, 4, true, output));
        assertTrue(encoder.encode(source, 4, EntityMaterialVertexData.Layout.SRP_MODEL, output, true, false));
        for (int vertex = 0; vertex < 4; vertex++) {
            assertEquals(0.5f, output.getFloat(vertex * 12));
            assertEquals(0.5f, output.getFloat(vertex * 12 + 4));
        }
        source.putFloat(12, Float.NaN);
        assertFalse(encoder.encode(source, 4, EntityMaterialVertexData.Layout.SRP_MODEL, output, true, false));
        assertFalse(encoder.encode(quad(false, false, false), 3,
                EntityMaterialVertexData.Layout.MODEL, output, true, false));
        assertFalse(encoder.encode(quad(false, false, false), 4,
                EntityMaterialVertexData.Layout.MODEL, ByteBuffer.allocate(47), true, false));
    }

    @Test
    void directSrpEncodingMatchesLegacyBytesAndRejections() {
        Random random = new Random(367219);
        EntityMaterialVertexData encoder = new EntityMaterialVertexData();
        for (ByteOrder order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            for (int sample = 0; sample < 2000; sample++) {
                ByteBuffer source = ByteBuffer.allocate(128).order(order);
                for (int vertex = 0; vertex < 4; vertex++) {
                    source.putFloat(random.nextFloat() * 4 - 2).putFloat(random.nextFloat() * 4 - 2)
                            .putFloat(random.nextFloat() * 4 - 2);
                    source.putFloat(random.nextFloat()).putFloat(random.nextFloat());
                    if (sample % 2 == 0) source.putFloat(0).putFloat(0).putFloat(1);
                    else source.putFloat(random.nextFloat() * 2 - 1).putFloat(random.nextFloat() * 2 - 1)
                            .putFloat(random.nextFloat() * 2 - 1);
                }
                if (sample % 5 == 0) source.putFloat((sample % 32) * 4, Float.NaN);
                if (sample % 7 == 0) source.putFloat(20, 0).putFloat(24, 0).putFloat(28, 0);
                if (sample % 11 == 0) source.putFloat(52, Float.POSITIVE_INFINITY);
                source.flip();
                int[] data = new int[32];
                source.asIntBuffer().get(data);
                ByteBuffer expected = ByteBuffer.allocate(48).order(order);
                float[] geometry = new float[32];
                source.asFloatBuffer().get(geometry);
                ByteBuffer midpoints = ByteBuffer.allocate(32).order(order);
                ByteBuffer tangents = ByteBuffer.allocate(16).order(order);
                boolean accepted = encoder.encode(source, 4, true, expected);
                assertEquals(accepted, encoder.encodeSrpTangents(data, tangents));
                if (accepted) {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        assertEquals(expected.getInt(vertex * 12 + 8), tangents.getInt(vertex * 4));
                    }
                }
                boolean midpointAccepted = EntityMaterialVertexData.encodeSrpMidpoints(geometry, midpoints);
                assertEquals(encoder.encode(source, 4, EntityMaterialVertexData.Layout.SRP_MODEL, expected, true, false),
                        midpointAccepted);
                if (midpointAccepted) {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        assertEquals(expected.getLong(vertex * 12), midpoints.getLong(vertex * 8));
                    }
                }
            }
        }
        assertFalse(encoder.encodeSrpTangents(new int[0], ByteBuffer.allocate(16)));
        assertFalse(encoder.encodeSrpTangents(new int[31], ByteBuffer.allocate(16)));
        assertFalse(encoder.encodeSrpTangents(new int[32], ByteBuffer.allocate(15)));
        assertFalse(EntityMaterialVertexData.encodeSrpMidpoints(new float[0], ByteBuffer.allocate(32)));
        assertFalse(EntityMaterialVertexData.encodeSrpMidpoints(new float[31], ByteBuffer.allocate(32)));
        assertFalse(EntityMaterialVertexData.encodeSrpMidpoints(new float[32], ByteBuffer.allocate(31)));
    }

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
