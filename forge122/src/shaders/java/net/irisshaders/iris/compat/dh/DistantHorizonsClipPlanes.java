// SPDX-License-Identifier: LGPL-3.0-or-later

package net.irisshaders.iris.compat.dh;

import java.util.function.DoubleSupplier;

public final class DistantHorizonsClipPlanes {
    private int frame;
    private Planes planes;

    public Planes get(int frame, DoubleSupplier near, DoubleSupplier far) {
        if (planes == null || this.frame != frame) {
            planes = new Planes((float) near.getAsDouble(), (float) far.getAsDouble());
            this.frame = frame;
        }
        return planes;
    }

    public void clear() {
        planes = null;
    }

    public record Planes(float near, float far) {
    }
}
