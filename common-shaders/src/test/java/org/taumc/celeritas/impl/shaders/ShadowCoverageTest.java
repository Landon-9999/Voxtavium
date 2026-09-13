// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.shadows.frustum.BoxCuller;
import net.irisshaders.iris.shadows.frustum.advanced.ReversedAdvancedShadowCullingFrustum;
import org.embeddedt.embeddium.impl.render.viewport.frustum.ShadowCoverage;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShadowCoverageTest {
    private ReversedAdvancedShadowCullingFrustum frustum(boolean caster) {
        return new ReversedAdvancedShadowCullingFrustum(new Matrix4f(), new Matrix4f(), new Vector3f(0, 1, 0),
                new BoxCuller(32), new BoxCuller(128)) {
            @Override
            protected int checkCornerVisibility(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
                return caster ? 1 : 0;
            }
        };
    }

    @Test
    void voxelOnlyRequiresFailureOfTheCasterTest() {
        assertEquals(ShadowCoverage.Category.VOXEL_ONLY, frustum(false).classifyShadowCoverage(-8, -8, -8, 8, 8, 8));
        assertEquals(ShadowCoverage.Category.CASTER, frustum(true).classifyShadowCoverage(-8, -8, -8, 8, 8, 8));
    }

    @Test
    void outsideVoxelBoxMustPassCasterTest() {
        assertEquals(ShadowCoverage.Category.OTHER, frustum(false).classifyShadowCoverage(48, -8, -8, 64, 8, 8));
        assertEquals(ShadowCoverage.Category.CASTER, frustum(true).classifyShadowCoverage(48, -8, -8, 64, 8, 8));
    }

    @Test
    void outerDistanceLimitWinsEvenForCasters() {
        assertEquals(ShadowCoverage.Category.OTHER, frustum(true).classifyShadowCoverage(129, -8, -8, 145, 8, 8));
    }

    @Test
    void intersectingVoxelBoundaryCountsConservatively() {
        assertEquals(ShadowCoverage.Category.VOXEL_ONLY, frustum(false).classifyShadowCoverage(31, -8, -8, 47, 8, 8));
        assertEquals(ShadowCoverage.Category.OTHER, frustum(false).classifyShadowCoverage(33, -8, -8, 49, 8, 8));
    }
}
