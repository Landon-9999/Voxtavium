package org.taumc.celeritas.impl.compat.trinkets;

import net.minecraft.client.gui.GuiScreen;

public final class TrinketsPlayerRenderCompat {
    private static boolean renderingWorldEntity;

    private TrinketsPlayerRenderCompat() {
    }

    public static boolean beginWorldRender() {
        boolean previous = renderingWorldEntity;
        renderingWorldEntity = true;
        return previous;
    }

    public static void endWorldRender(boolean previous) {
        renderingWorldEntity = previous;
    }

    public static GuiScreen screenForPlayerRender(GuiScreen screen) {
        return renderingWorldEntity ? null : screen;
    }
}
