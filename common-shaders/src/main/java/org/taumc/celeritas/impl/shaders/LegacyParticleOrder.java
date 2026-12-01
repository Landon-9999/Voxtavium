// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.fantastic.ParticleRenderingPhase;
import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;

import java.util.Arrays;

public final class LegacyParticleOrder {
    private LegacyParticleOrder() {
    }

    public static ParticleRenderingSettings resolve(ParticleRenderingSettings explicitOrder, boolean hasDeferred,
            boolean hasTranslucentProgram, int[] particleTargets, int[] terrainTargets) {
        if (explicitOrder != null) {
            return explicitOrder;
        }
        return hasDeferred && !hasTranslucentProgram && particleTargets != null && particleTargets.length > 1
                && Arrays.equals(particleTargets, terrainTargets) ? ParticleRenderingSettings.BEFORE : ParticleRenderingSettings.AFTER;
    }

    public static boolean rendersBucket(ParticleRenderingPhase phase, boolean depthWriting) {
        return phase == ParticleRenderingPhase.EVERYTHING
                || phase == (depthWriting ? ParticleRenderingPhase.OPAQUE : ParticleRenderingPhase.TRANSLUCENT);
    }
}
