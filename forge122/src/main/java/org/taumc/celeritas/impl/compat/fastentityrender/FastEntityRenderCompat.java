package org.taumc.celeritas.impl.compat.fastentityrender;

public final class FastEntityRenderCompat {
    private static final boolean PRESENT = FastEntityRenderCompat.class.getClassLoader()
            .getResource("meldexun/fastentityrender/api/IModelRenderer.class") != null;

    private FastEntityRenderCompat() {
    }

    public static boolean isPresent() {
        return PRESENT;
    }
}
