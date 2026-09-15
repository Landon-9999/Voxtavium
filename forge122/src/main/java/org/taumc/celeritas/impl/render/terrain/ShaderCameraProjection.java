// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.render.terrain;

public final class ShaderCameraProjection {
    private ShaderCameraProjection() {
    }

    public static float farPlane(float original, int renderDistanceChunks, boolean enabled) {
        if (!enabled || !Float.isFinite(original) || original <= 0.0F || renderDistanceChunks <= 0) {
            return original;
        }
        return Math.max(original, Math.max(173.0F, renderDistanceChunks * 32.0F));
    }
}
