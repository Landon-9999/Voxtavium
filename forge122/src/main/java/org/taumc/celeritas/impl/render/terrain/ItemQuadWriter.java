// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.color.ItemColors;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;

import java.nio.ByteOrder;
import java.util.List;

public final class ItemQuadWriter {
    private int[] vertices;
    private boolean writing;

    public boolean tryAppend(BufferBuilder buffer, List<BakedQuad> quads, int color,
                             ItemStack stack, ItemColors itemColors, boolean anaglyph) {
        int count = quads.size();
        if (this.writing || count < 2 || count > 1024
                || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN
                || buffer.getClass() != BufferBuilder.class
                || buffer.getVertexFormat() != DefaultVertexFormats.ITEM
                || DefaultVertexFormats.ITEM.getIntegerSize() != 7
                || DefaultVertexFormats.ITEM.getColorOffset() != 12) return false;
        for (int i = 0; i < count; i++) {
            BakedQuad quad = quads.get(i);
            if (quad == null || quad.getClass() != BakedQuad.class
                    || quad.getFormat() != DefaultVertexFormats.ITEM
                    || quad.getVertexData().length != 28) return false;
        }

        this.writing = true;
        try {
            int length = count * 28;
            if (this.vertices == null || this.vertices.length != length) this.vertices = new int[length];
            boolean itemTint = color == -1 && !stack.isEmpty();
            for (int i = 0; i < count; i++) {
                BakedQuad quad = quads.get(i);
                int tint = color;
                if (itemTint && quad.hasTintIndex()) {
                    tint = resolveTint(itemColors, stack, quad.getTintIndex(), anaglyph);
                }
                int start = i * 28;
                System.arraycopy(quad.getVertexData(), 0, this.vertices, start, 28);
                if (tint != -1) {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        int index = start + vertex * 7 + 3;
                        this.vertices[index] = ItemVertexColors.multiply(this.vertices[index], tint);
                    }
                }
            }
            buffer.addVertexData(this.vertices);
            return true;
        } finally {
            this.writing = false;
        }
    }

    static int resolveTint(ItemColors colors, ItemStack stack, int index, boolean anaglyph) {
        int tint = colors.colorMultiplier(stack, index);
        if (anaglyph) tint = TextureUtil.anaglyphColor(tint);
        return tint | 0xFF000000;
    }
}
