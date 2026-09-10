// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

public final class SpawnerPreviewGlint {
    private static final ThreadLocal<Boolean> SUPPRESSED = new ThreadLocal<>();

    public static boolean isSuppressed() {
        return SUPPRESSED.get() == Boolean.TRUE;
    }

    public static boolean begin() {
        boolean previous = isSuppressed();
        SUPPRESSED.set(Boolean.TRUE);
        return previous;
    }

    public static void end(boolean previous) {
        if (!previous) SUPPRESSED.remove();
    }
}
