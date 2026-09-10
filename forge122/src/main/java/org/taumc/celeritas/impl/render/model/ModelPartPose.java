// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import org.joml.Matrix4f;

public final class ModelPartPose {
    private ModelPartPose() {
    }

    public static void compose(Matrix4f target, float ox, float oy, float oz,
                               float px, float py, float pz, float rx, float ry, float rz, float scale) {
        target.translate(ox, oy, oz).translate(px * scale, py * scale, pz * scale);
        if (rz != 0) target.rotateZ(radians(rz));
        if (ry != 0) target.rotateY(radians(ry));
        if (rx != 0) target.rotateX(radians(rx));
    }

    private static float radians(float angle) {
        return (float) Math.toRadians(angle * 57.295776F);
    }
}
