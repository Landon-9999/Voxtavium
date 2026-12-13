package org.taumc.celeritas.impl.shaders;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SrpShaderPartDataTest {
    private final EntityMaterialVertexData encoder = new EntityMaterialVertexData();

    private static void assertAttributes(ByteBuffer expected, ByteBuffer actual, int count, int mask) {
        int bytes = 0;
        if ((mask & EntityMaterialProgramAttributes.MID_UV) != 0) {
            for (int i = 0; i < count; i++, bytes += 8) {
                assertEquals(expected.getLong(i * 12), actual.getLong(bytes));
            }
        }
        if ((mask & EntityMaterialProgramAttributes.TANGENT) != 0) {
            for (int i = 0; i < count; i++, bytes += 4) {
                assertEquals(expected.getInt(i * 12 + 8), actual.getInt(bytes));
            }
        }
        assertEquals(bytes, actual.limit());
    }

    private static float[] geometry(boolean mirrored) {
        float[] data = new float[64];
        float[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 8; i++) {
            float x = corners[i % 4][0], y = corners[i % 4][1];
            int offset = i * 8;
            data[offset] = x;
            data[offset + 1] = y;
            data[offset + 2] = i < 4 ? 0 : 2;
            data[offset + 3] = (mirrored ? 1 - x : x) / 16;
            data[offset + 4] = y / 32;
            data[offset + 7] = i < 4 ? 1 : -1;
        }
        return data;
    }

    private static void assertParity(SrpShaderPartData cache, float[] geometry, int revision, Matrix4f pose) {
        ByteBuffer original = ByteBuffer.allocate(geometry.length * 4).order(ByteOrder.nativeOrder());
        Vector3f position = new Vector3f(), normal = new Vector3f();
        for (int i = 0; i < geometry.length; i += 8) {
            pose.transformPosition(position.set(geometry[i], geometry[i + 1], geometry[i + 2]));
            pose.transformDirection(normal.set(geometry[i + 5], geometry[i + 6], geometry[i + 7]));
            original.putFloat(position.x).putFloat(position.y).putFloat(position.z);
            original.putFloat(geometry[i + 3]).putFloat(geometry[i + 4]);
            original.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z);
        }
        original.flip();
        int[] expectedVertices = new int[geometry.length];
        original.asIntBuffer().get(expectedVertices);
        ByteBuffer expectedAttributes = ByteBuffer.allocate(geometry.length / 8 * 12).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(original, geometry.length / 8,
                EntityMaterialVertexData.Layout.SRP_MODEL, expectedAttributes));
        int count = geometry.length / 8;
        for (int mask : new int[]{0, 1, 2, 3, 0, 3, 2, 1}) {
            assertTrue(cache.update(geometry, revision, pose));
            int[] actualVertices = new int[geometry.length];
            cache.copyVertices(actualVertices, 0);
            assertArrayEquals(expectedVertices, actualVertices);
            ByteBuffer actual = ByteBuffer.allocate(SrpShaderPartData.attributeBytes(mask, count)).order(ByteOrder.nativeOrder());
            assertTrue(cache.copyAttributes(actual, mask, 0, count));
            assertAttributes(expectedAttributes, actual, count, mask);
        }
    }

    @Test
    void cachedAndRebuiltPartsMatchTheOriginalVertexAndTangentBytes() {
        Random random = new Random(90357);
        SrpShaderPartData cache = new SrpShaderPartData(encoder);
        for (boolean mirrored : new boolean[]{false, true}) {
            float[] geometry = geometry(mirrored);
            assertParity(cache, geometry, 0, new Matrix4f());
            for (int i = 0; i < 200; i++) {
                Matrix4f pose = new Matrix4f().translate(random.nextFloat(), random.nextFloat(), random.nextFloat())
                        .rotateXYZ(random.nextFloat() * 6, random.nextFloat() * 6, random.nextFloat() * 6);
                assertParity(cache, geometry, i, pose);
                pose.translate(0.00001f, 0, 0);
                assertParity(cache, geometry, i, pose);
            }
        }
    }

    @Test
    void geometryRevisionAndReplacementRefreshBothPlanesAcrossMaskSwitches() {
        SrpShaderPartData cache = new SrpShaderPartData(encoder);
        float[] geometry = geometry(false);
        Matrix4f pose = new Matrix4f();
        assertParity(cache, geometry, 1, pose);
        geometry[0] = 2;
        geometry[3] = 0.25f;
        assertParity(cache, geometry, 2, pose);
        float[] replacement = geometry.clone();
        replacement[3] = 0.75f;
        assertParity(cache, replacement, 2, pose);
        assertParity(cache, replacement, 2, pose.rotateY(0.5f));
    }

    @Test
    void partCopiesPreserveQuadBoundariesInTheCombinedBatch() {
        SrpShaderPartData first = new SrpShaderPartData(encoder), second = new SrpShaderPartData(encoder);
        assertTrue(first.update(geometry(false), 0, new Matrix4f()));
        assertTrue(second.update(geometry(true), 0, new Matrix4f().rotateY(1)));
        int[] combined = new int[128];
        first.copyVertices(combined, 0);
        second.copyVertices(combined, 64);
        ByteBuffer source = ByteBuffer.allocate(512).order(ByteOrder.nativeOrder());
        source.asIntBuffer().put(combined);
        ByteBuffer expected = ByteBuffer.allocate(192).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(source, 16, true, expected));
        ByteBuffer actual = ByteBuffer.allocateDirect(192).order(ByteOrder.nativeOrder());
        for (int mask : new int[]{3, 1, 0, 2, 3}) {
            actual.clear().limit(SrpShaderPartData.attributeBytes(mask, 16));
            assertTrue(first.copyAttributes(actual, mask, 0, 16));
            assertTrue(second.copyAttributes(actual, mask, 8, 16));
            assertAttributes(expected, actual, 16, mask);
        }
    }

    @Test
    void invalidGeometryKeepsTheExistingFallbackAndCanRecover() {
        SrpShaderPartData cache = new SrpShaderPartData(encoder);
        Matrix4f pose = new Matrix4f();
        assertFalse(cache.update(null, 0, pose));
        assertFalse(cache.update(new float[8], 0, pose));
        assertTrue(cache.update(new float[0], 0, pose));
        assertTrue(cache.copyAttributes(ByteBuffer.allocate(0), 3, 0, 0));
        float[] geometry = geometry(false);
        geometry[0] = Float.NaN;
        assertFalse(cache.update(geometry, 1, pose));
        geometry[0] = 0;
        geometry[7] = 0;
        assertTrue(cache.update(geometry, 2, pose));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(96), 3, 0, 8));
        assertTrue(cache.copyAttributes(ByteBuffer.allocate(64), 1, 0, 8));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(32), 2, 0, 8));
        geometry[7] = 1;
        assertParity(cache, geometry, 3, pose);
        assertFalse(cache.update(geometry, 3, new Matrix4f().m00(Float.NaN)));
        assertParity(cache, geometry, 3, pose);
        geometry[35] = Float.NaN;
        assertTrue(cache.update(geometry, 4, pose));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(64), 1, 0, 8));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(32), 2, 0, 8));
        geometry[35] = 0.5f;
        assertParity(cache, geometry, 5, pose);
    }
}
