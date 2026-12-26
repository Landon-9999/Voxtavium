// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

import java.nio.ByteOrder;

public final class ItemVertexColors {
    private int[] scratch;

    public boolean tryAppend(BufferBuilder buffer, BakedQuad quad, int tint) {
        if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN
                || buffer.getClass() != BufferBuilder.class || quad.getClass() != BakedQuad.class
                || buffer.getVertexFormat() != DefaultVertexFormats.ITEM
                || quad.getFormat() != DefaultVertexFormats.ITEM
                || !quad.getFormat().hasColor()) {
            return false;
        }

        int[] data = quad.getVertexData();
        int stride = quad.getFormat().getIntegerSize();
        int offset = quad.getFormat().getColorOffset() / Integer.BYTES;
        if (data.length != stride * 4) {
            return false;
        }
        if (tint == -1) {
            buffer.addVertexData(data);
            return true;
        }

        if (this.scratch == null || this.scratch.length != data.length) {
            this.scratch = new int[data.length];
        }
        System.arraycopy(data, 0, this.scratch, 0, data.length);
        for (int vertex = 0; vertex < 4; vertex++) {
            int index = vertex * stride + offset;
            this.scratch[index] = multiply(data[index], tint);
        }
        buffer.addVertexData(this.scratch);
        return true;
    }

    static int multiply(int color, int tint) {
        int red = (tint >>> 16) & 255;
        int green = (tint >>> 8) & 255;
        int blue = tint & 255;
        int alpha = tint >>> 24;
        return ((color & 255) * red / 255)
                | ((((color >>> 8) & 255) * green / 255) << 8)
                | ((((color >>> 16) & 255) * blue / 255) << 16)
                | (((color >>> 24) * alpha / 255) << 24);
    }
}
