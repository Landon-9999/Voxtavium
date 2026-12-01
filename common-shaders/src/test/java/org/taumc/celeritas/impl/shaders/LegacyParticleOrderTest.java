// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.fantastic.ParticleRenderingPhase;
import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings.*;

class LegacyParticleOrderTest {
    private static final int[] MATERIAL_TARGETS = {0, 1, 2, 4};

    @Test
    void legacyMaterialParticlesPrecedeTheirLightingPass() {
        assertEquals(BEFORE, LegacyParticleOrder.resolve(null, true, false, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }

    @Test
    void explicitOrderTakesPriorityOverLayoutInference() {
        for (ParticleRenderingSettings order : ParticleRenderingSettings.values()) {
            assertEquals(order, LegacyParticleOrder.resolve(order, true, false, MATERIAL_TARGETS, MATERIAL_TARGETS));
            assertEquals(order, LegacyParticleOrder.resolve(order, false, true, new int[]{0}, null));
        }
    }

    @Test
    void mixedPassesDrawEachDepthBucketOnce() {
        assertTrue(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.OPAQUE, true));
        assertFalse(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.OPAQUE, false));
        assertFalse(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.TRANSLUCENT, true));
        assertTrue(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.TRANSLUCENT, false));
        assertTrue(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.EVERYTHING, true));
        assertTrue(LegacyParticleOrder.rendersBucket(ParticleRenderingPhase.EVERYTHING, false));
    }

    @Test
    void dedicatedTranslucentProgramsKeepTheirExistingOrder() {
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, true, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }

    @Test
    void forwardAndDifferentTargetLayoutsAreNotMoved() {
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, false, new int[]{0}, new int[]{0}));
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, false, new int[]{0, 3}, MATERIAL_TARGETS));
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, false, new int[]{0, 2, 1, 4}, MATERIAL_TARGETS));
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, false, null, MATERIAL_TARGETS));
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, true, false, MATERIAL_TARGETS, null));
    }

    @Test
    void packsWithoutDeferredLightingKeepTheirExistingOrder() {
        assertEquals(AFTER, LegacyParticleOrder.resolve(null, false, false, MATERIAL_TARGETS, MATERIAL_TARGETS));
    }
}
