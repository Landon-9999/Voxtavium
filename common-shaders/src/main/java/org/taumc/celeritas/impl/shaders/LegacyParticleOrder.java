// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;

import java.util.Arrays;

public final class LegacyParticleOrder {
    private LegacyParticleOrder() {
    }

    public static boolean beforeDeferred(ParticleRenderingSettings explicitOrder, boolean hasDeferred,
            boolean hasTranslucentProgram, int[] particleTargets, int[] terrainTargets) {
        if (explicitOrder != null) {
            return explicitOrder == ParticleRenderingSettings.BEFORE;
        }
        return hasDeferred && !hasTranslucentProgram && particleTargets != null && particleTargets.length > 1
                && Arrays.equals(particleTargets, terrainTargets);
    }
}
