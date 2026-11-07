/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.render.frustum;

import org.embeddedt.embeddium.impl.render.viewport.frustum.Frustum;
import org.embeddedt.embeddium.impl.render.viewport.frustum.SimpleFrustum;
import org.joml.FrustumIntersection;
import org.joml.Vector3d;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;

public final class JomlFrustumAdapter implements Frustum {
    private final FrustumIntersection frustum;
    private final Viewport particleViewport;

    public JomlFrustumAdapter(FrustumIntersection frustum, FrustumIntersection particleFrustum, double x, double y, double z) {
        this.frustum = frustum;
        this.particleViewport = new Viewport(new SimpleFrustum(particleFrustum), new Vector3d(x, y, z));
    }

    public Viewport getParticleViewport() {
        return this.particleViewport;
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
