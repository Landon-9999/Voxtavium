/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.render.frustum;

import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.joml.FrustumIntersection;

public final class JomlFrustumAdapter implements Frustum {
    private final FrustumIntersection frustum;

    public JomlFrustumAdapter(FrustumIntersection frustum) {
        this.frustum = frustum;
    }

    @Override
    public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return this.frustum.testAab(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Override
    public boolean testSphere(float x, float y, float z, float radius) {
        return this.frustum.testSphere(x, y, z, radius);
    }
}
