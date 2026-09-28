package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;

public final class DistantHorizonsShadowCullingFrustum implements IDhApiShadowCullingFrustum {
    private Viewport viewport;
    private int minY;
    private int maxY;

    public void setViewport(Viewport viewport) {
        this.viewport = viewport;
    }

    @Override
    public void update(int worldMinY, int worldMaxY, DhApiMat4f viewProjection) {
        this.minY = worldMinY;
        this.maxY = worldMaxY;
    }

    @Override
    public boolean intersects(int minX, int minZ, int width, int detailLevel) {
        return viewport == null || viewport.isBoxVisible((double) minX, minY, minZ,
                (double) minX + width, maxY, (double) minZ + width);
    }
}
