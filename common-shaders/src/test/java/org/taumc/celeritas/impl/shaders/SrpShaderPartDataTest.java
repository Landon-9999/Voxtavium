package org.taumc.celeritas.impl.shaders;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SrpShaderPartDataTest {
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
        for (int reuse = 0; reuse < 3; reuse++) {
            assertTrue(cache.update(geometry, revision, pose, true));
            int[] actualVertices = new int[geometry.length];
            cache.copyVertices(actualVertices, 0);
            assertArrayEquals(expectedVertices, actualVertices);
            ByteBuffer actualAttributes = ByteBuffer.allocate(expectedAttributes.capacity());
            assertTrue(cache.copyAttributes(actualAttributes));
            assertArrayEquals(expectedAttributes.array(), actualAttributes.array());
        }
    }

    @Test
    void cachedAndRebuiltPartsMatchTheOriginalVertexAndTangentBytes() {
        Random random = new Random(90357);
        SrpShaderPartData cache = new SrpShaderPartData();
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
    void geometryRevisionReplacementAndAttributeToggleInvalidateTheCache() {
        SrpShaderPartData cache = new SrpShaderPartData();
        float[] geometry = geometry(false);
        Matrix4f pose = new Matrix4f();
        assertParity(cache, geometry, 1, pose);
        geometry[0] = 2;
        assertParity(cache, geometry, 2, pose);
        float[] replacement = geometry.clone();
        replacement[3] = 0.75f;
        assertParity(cache, replacement, 2, pose);
        assertTrue(cache.update(replacement, 2, pose, false));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(96)));
        assertParity(cache, replacement, 2, pose);
    }

    @Test
    void partCopiesPreserveQuadBoundariesInTheCombinedBatch() {
        SrpShaderPartData first = new SrpShaderPartData(), second = new SrpShaderPartData();
        assertTrue(first.update(geometry(false), 0, new Matrix4f(), true));
        assertTrue(second.update(geometry(true), 0, new Matrix4f().rotateY(1), true));
        int[] combined = new int[128];
        first.copyVertices(combined, 0);
        second.copyVertices(combined, 64);
        ByteBuffer source = ByteBuffer.allocate(512).order(ByteOrder.nativeOrder());
        source.asIntBuffer().put(combined);
        ByteBuffer expected = ByteBuffer.allocate(192).order(ByteOrder.nativeOrder());
        assertTrue(new EntityMaterialVertexData().encode(source, 16, true, expected));
        ByteBuffer actual = ByteBuffer.allocate(192);
        assertTrue(first.copyAttributes(actual));
        assertTrue(second.copyAttributes(actual));
        assertArrayEquals(expected.array(), actual.array());
    }

    @Test
    void invalidGeometryKeepsTheExistingFallbackAndCanRecover() {
        SrpShaderPartData cache = new SrpShaderPartData();
        Matrix4f pose = new Matrix4f();
        assertFalse(cache.update(null, 0, pose, true));
        assertFalse(cache.update(new float[8], 0, pose, true));
        assertTrue(cache.update(new float[0], 0, pose, true));
        assertTrue(cache.copyAttributes(ByteBuffer.allocate(0)));
        float[] geometry = geometry(false);
        geometry[0] = Float.NaN;
        assertFalse(cache.update(geometry, 1, pose, true));
        geometry[0] = 0;
        geometry[7] = 0;
        assertTrue(cache.update(geometry, 2, pose, true));
        assertFalse(cache.copyAttributes(ByteBuffer.allocate(96)));
        geometry[7] = 1;
        assertParity(cache, geometry, 3, pose);
        assertFalse(cache.update(geometry, 3, new Matrix4f().m00(Float.NaN), true));
        assertParity(cache, geometry, 3, pose);
    }
}
