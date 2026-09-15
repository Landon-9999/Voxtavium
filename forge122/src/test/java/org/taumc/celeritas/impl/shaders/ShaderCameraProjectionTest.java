// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.shaders;

import org.taumc.celeritas.impl.render.terrain.ShaderCameraProjection;

public final class ShaderCameraProjectionTest {
    public static void main(String[] args) {
        for (int chunks = 2; chunks <= 32; chunks++) {
            float original = chunks * 16.0F * (float) Math.sqrt(2.0);
            float corrected = ShaderCameraProjection.farPlane(original, chunks, true);
            float cloudCutoff = chunks * 16.0F + 80.0F;
            if (!(corrected > cloudCutoff)) {
                throw new AssertionError("Sky classified as terrain at " + chunks + " chunks");
            }
            equal(original, ShaderCameraProjection.farPlane(original, chunks, false));
            equal(4096.0F, ShaderCameraProjection.farPlane(4096.0F, chunks, true));
        }
        float twelveChunks = 192.0F * (float) Math.sqrt(2.0);
        if (!(twelveChunks < 272.0F)) throw new AssertionError("Missing original circle condition");
        equal(384.0F, ShaderCameraProjection.farPlane(twelveChunks, 12, true));
        for (float original : new float[]{Float.NaN, Float.POSITIVE_INFINITY, 0.0F, -1.0F}) {
            equal(original, ShaderCameraProjection.farPlane(original, 12, true));
        }
        equal(twelveChunks, ShaderCameraProjection.farPlane(twelveChunks, 0, true));
        equal(twelveChunks, ShaderCameraProjection.farPlane(twelveChunks, -1, true));
        System.out.println("PASS: 2-32 chunk sky cutoff, disabled mode, longer modded range and invalid inputs");
    }

    private static void equal(float expected, float actual) {
        if (Float.floatToIntBits(expected) != Float.floatToIntBits(actual)) {
            throw new AssertionError(expected + " != " + actual);
        }
    }
}
