package org.taumc.celeritas.impl.compat.fbp;

import net.minecraft.client.renderer.BufferBuilder;

public final class FbpEmissiveBatch {
    public static boolean emitting;
    private static BufferBuilder base;
    private static BufferBuilder overlay;

    private FbpEmissiveBatch() {
    }

    public static BufferBuilder select(BufferBuilder buffer) {
        if (!emitting) return buffer;
        if (base == null) {
            if (overlay == null) overlay = new BufferBuilder(4096);
            overlay.begin(buffer.getDrawMode(), buffer.getVertexFormat());
            base = buffer;
        }
        return overlay;
    }

    public static BufferBuilder finish(BufferBuilder buffer) {
        if (buffer != base) return null;
        base = null;
        overlay.finishDrawing();
        return overlay;
    }
}
