package org.taumc.celeritas.impl.render.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import org.taumc.celeritas.core.rfb.state.BatchGlState;

public final class BlockEntityLighting {
    private static TileEntity pending;

    private BlockEntityLighting() {
    }

    static void render(TileEntity entity, float partialTicks, boolean reuse) {
        pending = reuse ? entity : null;
        try {
            TileEntityRendererDispatcher.instance.render(entity, partialTicks, -1);
        } finally {
            pending = null;
        }
    }

    public static void enable(TileEntity entity, Operation<Void> original) {
        if (entity != pending) {
            original.call();
            return;
        }
        pending = null;
        var state = BatchGlState.current();
        if (state != null && state.hasStandardLights()) return;
        original.call();
        if (state != null) state.setStandardLights(true);
    }
}
