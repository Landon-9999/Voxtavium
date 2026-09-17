// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.SimpleBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.model.BakedItemModel;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

public final class ItemGlintGeometryCache {
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_QUADS = 1024;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final List<VertexFormatElement> GPU_FORMAT = List.of(DefaultVertexFormats.POSITION_3F,
            DefaultVertexFormats.COLOR_4UB, DefaultVertexFormats.TEX_2F,
            DefaultVertexFormats.NORMAL_3B, DefaultVertexFormats.PADDING_1B);
    private static final EnumFacing[] FACES = {EnumFacing.DOWN, EnumFacing.UP, EnumFacing.NORTH,
            EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST, null};
    private final LinkedHashMap<IBakedModel, Entry> entries = new LinkedHashMap<>(16, 0.75F, true);
    private int retainedBytes;

    public Entry find(IBakedModel model, int color, boolean fastColors) {
        Entry entry = this.entries.get(model);
        if (entry == null) return null;
        if (entry.color != color || entry.fastColors != fastColors || !entry.matches(model)) {
            this.entries.remove(model);
            this.retainedBytes -= entry.bytes;
            entry.deleteGpuGeometry();
            return null;
        }
        return entry;
    }

    public Entry store(IBakedModel model, int color, boolean fastColors, BufferBuilder.State geometry) {
        if ((model.getClass() != SimpleBakedModel.class && model.getClass() != BakedItemModel.class)
                || !geometry.getVertexFormat().equals(DefaultVertexFormats.ITEM)
                || DefaultVertexFormats.ITEM.getIntegerSize() != 7) return null;
        int count = 0;
        for (EnumFacing face : FACES) {
            List<BakedQuad> quads = model.getQuads(null, face, 0L);
            if (quads == null || quads.size() > MAX_QUADS - count) return null;
            count += quads.size();
        }
        if (count == 0 || geometry.getRawBuffer().length != count * 28) return null;
        BakedQuad[][] quads = new BakedQuad[FACES.length][];
        int[][] data = new int[count][];
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[count];
        int index = 0;
        for (int face = 0; face < FACES.length; face++) {
            List<BakedQuad> list = model.getQuads(null, FACES[face], 0L);
            quads[face] = list.toArray(new BakedQuad[0]);
            for (BakedQuad quad : quads[face]) {
                if (quad == null || quad.getClass() != BakedQuad.class
                        || quad.getFormat() != DefaultVertexFormats.ITEM
                        || quad.getVertexData().length != 28) return null;
                data[index] = quad.getVertexData().clone();
                sprites[index++] = quad.getSprite();
            }
        }
        Entry entry = new Entry(geometry, color, fastColors, quads, data, sprites);
        Entry old = this.entries.remove(model);
        if (old != null) {
            this.retainedBytes -= old.bytes;
            old.deleteGpuGeometry();
        }
        while (!this.entries.isEmpty()
                && (this.entries.size() >= MAX_ENTRIES || this.retainedBytes + entry.bytes > MAX_BYTES)) {
            var iterator = this.entries.entrySet().iterator();
            Entry evicted = iterator.next().getValue();
            this.retainedBytes -= evicted.bytes;
            evicted.deleteGpuGeometry();
            iterator.remove();
        }
        this.entries.put(model, entry);
        this.retainedBytes += entry.bytes;
        return entry;
    }

    public void clear() {
        for (Entry entry : this.entries.values()) entry.deleteGpuGeometry();
        this.entries.clear();
        this.retainedBytes = 0;
    }

    public static final class Entry {
        private final BufferBuilder.State geometry;
        private final int color;
        private final boolean fastColors;
        private final BakedQuad[][] quads;
        private final int[][] data;
        private final TextureAtlasSprite[] sprites;
        private final int bytes;
        private RetainedItemGlint gpuGeometry;

        private Entry(BufferBuilder.State geometry, int color, boolean fastColors,
                      BakedQuad[][] quads, int[][] data, TextureAtlasSprite[] sprites) {
            this.geometry = geometry;
            this.color = color;
            this.fastColors = fastColors;
            this.quads = quads;
            this.data = data;
            this.sprites = sprites;
            this.bytes = geometry.getRawBuffer().length * Integer.BYTES * 2;
        }

        private boolean matches(IBakedModel model) {
            int index = 0;
            if (!this.geometry.getVertexFormat().equals(DefaultVertexFormats.ITEM)) return false;
            for (int face = 0; face < FACES.length; face++) {
                List<BakedQuad> current = model.getQuads(null, FACES[face], 0L);
                if (current == null || current.size() != this.quads[face].length) return false;
                for (int q = 0; q < current.size(); q++) {
                    BakedQuad quad = current.get(q);
                    if (quad != this.quads[face][q] || quad.getFormat() != DefaultVertexFormats.ITEM
                            || quad.getSprite() != this.sprites[index]
                            || !Arrays.equals(quad.getVertexData(), this.data[index])) return false;
                    index++;
                }
            }
            return true;
        }

        public BufferBuilder.State geometry() {
            return this.geometry;
        }

        public boolean drawGpuGeometry() {
            if (!this.geometry.getVertexFormat().getElements().equals(GPU_FORMAT)
                    || !RetainedItemGlint.canDraw()) return false;
            if (this.gpuGeometry == null) {
                this.gpuGeometry = new RetainedItemGlint(this.geometry.getRawBuffer());
            }
            this.gpuGeometry.draw();
            return true;
        }

        private void deleteGpuGeometry() {
            if (this.gpuGeometry != null) {
                this.gpuGeometry.delete();
                this.gpuGeometry = null;
            }
        }

        public TextureAtlasSprite[] sprites() {
            return this.sprites;
        }
    }
}
