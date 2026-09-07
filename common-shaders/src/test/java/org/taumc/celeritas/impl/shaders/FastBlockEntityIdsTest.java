// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;
import java.nio.IntBuffer;
import static org.junit.jupiter.api.Assertions.*;

class FastBlockEntityIdsTest {
    private int[] values(FastBlockEntityIds ids) {
        IntBuffer buffer = ids.uploadBuffer();
        int[] output = new int[buffer.remaining()];
        buffer.get(output);
        return output;
    }

    @Test
    void fluentBulkAndNestedWritesKeepTheirIds() {
        FastBlockEntityIds ids = new FastBlockEntityIds();
        ids.begin();
        ids.setCurrentId(12);
        for (int vertex = 1; vertex <= 4; vertex++) ids.capture(vertex);
        int parent = ids.setCurrentId(34);
        ids.capture(8);
        ids.setCurrentId(parent);
        ids.capture(12);
        assertArrayEquals(new int[]{12,12,12,12,34,34,34,34,12,12,12,12}, values(ids));
    }

    @Test
    void quadPermutationAndRepeatedSortingMatchGeometry() {
        FastBlockEntityIds ids = new FastBlockEntityIds();
        ids.begin();
        for (int i = 1; i <= 3; i++) {
            ids.setCurrentId(i);
            ids.capture(i * 4);
        }
        ids.sortQuads(new Integer[]{2,0,1}, 12);
        assertArrayEquals(new int[]{3,3,3,3,1,1,1,1,2,2,2,2}, values(ids));
        ids.sortQuads(new Integer[]{2,1,0}, 12);
        assertArrayEquals(new int[]{2,2,2,2,1,1,1,1,3,3,3,3}, values(ids));
    }

    @Test
    void mismatchesInvalidateRatherThanUseWrongIds() {
        FastBlockEntityIds ids = new FastBlockEntityIds();
        ids.begin();
        ids.capture(4);
        assertFalse(ids.isValid(8));
        ids.sortQuads(new Integer[]{1}, 4);
        assertFalse(ids.isValid(4));
        assertThrows(IllegalStateException.class, ids::uploadBuffer);
    }

    @Test
    void resetAndGrowthDoNotLeakPreviousBatch() {
        FastBlockEntityIds ids = new FastBlockEntityIds();
        ids.begin();
        ids.setCurrentId(555);
        ids.capture(2048);
        assertEquals(2048, values(ids).length);
        ids.reset();
        ids.capture(4);
        assertFalse(ids.isValid(4));
        ids.begin();
        ids.capture(4);
        assertArrayEquals(new int[]{0,0,0,0}, values(ids));
    }

    @Test
    void partialQuadsAndRestoredVertexStateFallBack() {
        FastBlockEntityIds ids = new FastBlockEntityIds();
        ids.begin();
        ids.capture(3);
        assertFalse(ids.isValid(3));
        ids.capture(4);
        ids.invalidate();
        assertFalse(ids.isValid(4));
    }
}
