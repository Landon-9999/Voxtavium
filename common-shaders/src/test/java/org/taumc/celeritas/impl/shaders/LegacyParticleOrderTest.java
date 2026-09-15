// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LegacyParticleOrderTest {
    private static final int[] MATERIAL_TARGETS = {0, 1, 2, 4};

    @Test
    void legacyMaterialParticlesPrecedeTheirLightingPass() {
        assertTrue(LegacyParticleOrder.beforeDeferred(null, true, false, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }

    @Test
    void explicitOrderTakesPriorityOverLayoutInference() {
        assertTrue(LegacyParticleOrder.beforeDeferred(ParticleRenderingSettings.BEFORE, true, true,
                new int[]{0}, MATERIAL_TARGETS));
        assertFalse(LegacyParticleOrder.beforeDeferred(ParticleRenderingSettings.AFTER, true, false,
                MATERIAL_TARGETS, MATERIAL_TARGETS));
        assertFalse(LegacyParticleOrder.beforeDeferred(ParticleRenderingSettings.MIXED, true, false,
                MATERIAL_TARGETS, MATERIAL_TARGETS));
    }

    @Test
    void dedicatedTranslucentProgramsKeepTheirExistingOrder() {
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, true, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }

    @Test
    void forwardAndDifferentTargetLayoutsAreNotMoved() {
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, false, new int[]{0}, new int[]{0}));
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, false, new int[]{0, 3}, MATERIAL_TARGETS));
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, false, new int[]{0, 2, 1, 4}, MATERIAL_TARGETS));
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, false, null, MATERIAL_TARGETS));
        assertFalse(LegacyParticleOrder.beforeDeferred(null, true, false, MATERIAL_TARGETS, null));
    }

    @Test
    void packsWithoutDeferredLightingKeepTheirExistingOrder() {
        assertFalse(LegacyParticleOrder.beforeDeferred(null, false, false, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }
}
