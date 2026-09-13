package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmissiveTextureMaskTest {
    @Test
    void opaqueOverlayEmitsWithoutUsingLabPbrDisabledSentinel() {
        int[] pixels = {0x00FFFFFF, 0xFF112233, 0x80112233};
        EmissiveTextureMask.convertToLabPbr(pixels);
        assertArrayEquals(new int[]{0, 0xFE000000, 0x7F000000}, pixels);
    }

    @Test
    void allCoverageValuesRemainMonotonicAndLeaveMaterialChannelsNeutral() {
        int[] pixels = new int[256];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = i << 24 | 0xAABBCC;
        }
        EmissiveTextureMask.convertToLabPbr(pixels);
        int previous = 0;
        for (int pixel : pixels) {
            int emission = pixel >>> 24;
            assertTrue(emission >= previous);
            assertTrue(emission < 255);
            assertEquals(0, pixel & 0xFFFFFF);
            previous = emission;
        }
    }
}
