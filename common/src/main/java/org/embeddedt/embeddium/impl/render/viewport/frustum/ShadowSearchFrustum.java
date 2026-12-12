package org.embeddedt.embeddium.impl.render.viewport.frustum;

/**
 * Optional capability of a shadow-pass {@link Frustum}: a directional light whose shadow casters may be found by a
 * receiver-driven occlusion search instead of a plain frustum scan.
 */
public interface ShadowSearchFrustum {
    boolean supportsOcclusionSearch();

    default boolean hasRequiredCoverage() {
        return false;
    }

    default double requiredCoverageRadius() {
        return Double.POSITIVE_INFINITY;
    }

    default boolean isRequiredCoverage(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return false;
    }

    float shadowLightX();

    float shadowLightY();

    float shadowLightZ();
}
