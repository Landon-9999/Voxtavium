package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;

public final class DistantHorizonsShadowCullingFrustum implements IDhApiShadowCullingFrustum {
    @Override
    public void update(int width, int height, DhApiMat4f viewProjection) {
    }

    @Override
    public boolean intersects(int minX, int minY, int maxX, int maxY) {
        return true;
    }
}
