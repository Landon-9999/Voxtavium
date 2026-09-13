// SPDX-License-Identifier: LGPL-3.0-only
package org.embeddedt.embeddium.impl.render.viewport.frustum;

public interface ShadowCoverage {
    enum Category { VOXEL_ONLY, CASTER, OTHER }

    Category classifyShadowCoverage(float minX, float minY, float minZ, float maxX, float maxY, float maxZ);
}
