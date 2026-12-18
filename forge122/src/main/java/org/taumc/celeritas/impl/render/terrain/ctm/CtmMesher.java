package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

import java.util.Arrays;

public final class CtmMesher {
    private static final class Ranges {
        private int[] starts = new int[64], ends = new int[64];
        private long[] positions = new long[64];
        private IBlockState[] states = new IBlockState[64];
        private int size, cursor;

        void record(int start, int end, BlockPos pos, IBlockState state) {
            if (size == states.length) {
                starts = Arrays.copyOf(starts, size * 2);
                ends = Arrays.copyOf(ends, size * 2);
                positions = Arrays.copyOf(positions, size * 2);
                states = Arrays.copyOf(states, size * 2);
            }
            starts[size] = start;
            ends[size] = end;
            positions[size] = pos.toLong();
            states[size++] = state;
        }

        boolean seek(int quad, CtmFilters.Sample source) {
            while (cursor < size && quad >= ends[cursor]) cursor++;
            if (cursor == size || quad < starts[cursor]) return false;
            long xyz = positions[cursor];
            if (source.state != states[cursor] || source.pos.toLong() != xyz) {
                source.pos.setPos((int) (xyz >> 38), (int) (xyz << 26 >> 52), (int) (xyz << 38 >> 38));
                source.set(states[cursor]);
            }
            return true;
        }

        void clear() {
            Arrays.fill(states, 0, size, null);
            size = cursor = 0;
        }
    }

    final ConnectedTextures rules;
    private final CtmFilters.Sample source;
    private final CtmNeighbors neighbors;
    private final Ranges[] ranges = new Ranges[BlockRenderLayer.values().length];
    private CtmQuad[] parts = new CtmQuad[8];
    private int count;

    CtmMesher(ConnectedTextures rules, IBlockAccess world) {
        this.rules = rules;
        source = new CtmFilters.Sample(world);
        neighbors = new CtmNeighbors(source);
    }

    public void record(BlockRenderLayer layer, int start, int end, IBlockState state, BlockPos pos) {
        if (end <= start || !hasCandidates(state)) return;
        int i = layer.ordinal();
        if (ranges[i] == null) ranges[i] = new Ranges();
        ranges[i].record(start / 4, end / 4, pos, state);
    }

    public void clear() {
        for (var range : ranges) if (range != null) range.clear();
        source.set(null);
        neighbors.clear();
    }

    public CtmQuad part(int index) {
        return parts[index];
    }

    private CtmQuad next() {
        if (count == parts.length) parts = Arrays.copyOf(parts, count * 2);
        if (parts[count] == null) parts[count] = new CtmQuad();
        return parts[count++];
    }

    public int apply(int layer, int index, ModelQuadFacing facing, TextureAtlasSprite sprite, Vertex[] quad) {
        if (sprite == null || facing == ModelQuadFacing.UNASSIGNED || ranges[layer] == null) return 0;
        if (!ranges[layer].seek(index, source)) return 0;
        return apply(facing, sprite, quad);
    }

    public boolean hasCandidates(IBlockState state) {
        return !rules.bySprite.isEmpty() || rules.byBlock.containsKey(state.getBlock());
    }

    public int apply(IBlockState state, BlockPos pos, ModelQuadFacing facing, TextureAtlasSprite sprite, Vertex[] quad) {
        if (sprite == null || facing == ModelQuadFacing.UNASSIGNED) return 0;
        source.pos.setPos(pos);
        source.set(state);
        return apply(facing, sprite, quad);
    }

    private int apply(ModelQuadFacing facing, TextureAtlasSprite sprite, Vertex[] quad) {
        CtmRule[] block = rules.byBlock.getOrDefault(source.state.getBlock(), ConnectedTextures.NONE);
        CtmRule[] tile = rules.bySprite.getOrDefault(sprite, ConnectedTextures.NONE);
        if (block.length + tile.length == 0) return 0;
        EnumFacing face = switch (facing) {
            case POS_X -> EnumFacing.EAST;
            case POS_Y -> EnumFacing.UP;
            case POS_Z -> EnumFacing.SOUTH;
            case NEG_X -> EnumFacing.WEST;
            case NEG_Y -> EnumFacing.DOWN;
            case NEG_Z -> EnumFacing.NORTH;
            default -> throw new IllegalStateException();
        };
        neighbors.orient(face, quad);
        count = 0;
        TextureAtlasSprite base = sprite;
        boolean selected = false;
        CtmRule compact = null;
        int compactMask = 0;
        for (int i = 0; i < tile.length + block.length; i++) {
            CtmRule rule = i < tile.length ? tile[i] : block[i - tile.length];
            if (selected && rule.overlayLayer == null) continue;
            if (!rule.filters.matches(source, face)) continue;
            int choice = neighbors.select(rule, sprite);
            if (choice < 0) continue;
            if (rule.overlayLayer != null) {
                if (rule.method == CtmRule.Method.OVERLAY) {
                    for (int part = 0; part < 4; part++) {
                        int slot = CtmLayout.overlay(choice, part);
                        if (slot < 0) break;
                        overlay(rule, slot, sprite, quad);
                    }
                } else overlay(rule, choice, sprite, quad);
                continue;
            }
            if (rule.method == CtmRule.Method.CTM_COMPACT) {
                int override = rule.compactOverrides[CtmLayout.ctm(choice)];
                if (override < 0) {
                    compact = rule;
                    compactMask = choice;
                    selected = true;
                    continue;
                }
                choice = override;
            }
            if (rule.skip[choice]) continue;
            if (rule.tiles[choice] != null) base = rule.tiles[choice];
            selected = true;
        }
        if (compact != null) {
            compact(compact, compactMask, sprite, quad);
        } else {
            if (base != sprite) base = chained(base, sprite);
            if (count == 0 && base == sprite) return 0;
            next().remap(quad, sprite, base, -1, face, null, -1);
        }
        return count;
    }

    private TextureAtlasSprite chained(TextureAtlasSprite first, TextureAtlasSprite original) {
        TextureAtlasSprite current = first;
        for (int pass = 0; pass < 3; pass++) {
            CtmRule[] matches = rules.bySprite.get(current);
            if (matches == null) break;
            TextureAtlasSprite previous = current;
            for (var rule : matches) {
                if (rule.overlayLayer != null || rule.method == CtmRule.Method.CTM_COMPACT
                        || !rule.filters.matches(source, neighbors.face)) continue;
                int index = neighbors.select(rule, current);
                if (index < 0 || rule.skip[index]) continue;
                if (rule.tiles[index] != null) current = rule.tiles[index];
                break;
            }
            if (current == previous || current == original) break;
        }
        return current;
    }

    private void overlay(CtmRule rule, int slot, TextureAtlasSprite sprite, Vertex[] quad) {
        TextureAtlasSprite tile = rule.tiles[slot];
        if (tile == null) return;
        int tint = -1;
        if (rule.tintIndex >= 0) {
            var state = rule.filters.tintBlock() == null ? source.state : rule.filters.tintBlock();
            tint = Minecraft.getMinecraft().getBlockColors().colorMultiplier(state, source.world, source.pos, rule.tintIndex);
        }
        next().remap(quad, sprite, tile, -1, neighbors.face, rule.overlayLayer, tint);
    }

    private void compact(CtmRule rule, int mask, TextureAtlasSprite sprite, Vertex[] quad) {
        float midU = (sprite.getMinU() + sprite.getMaxU()) * 0.5f;
        float midV = (sprite.getMinV() + sprite.getMaxV()) * 0.5f;
        float u0 = Math.min(quad[0].u, quad[2].u), u1 = Math.max(quad[0].u, quad[2].u);
        float v0 = Math.min(quad[0].v, quad[2].v), v1 = Math.max(quad[0].v, quad[2].v);
        boolean rectangle = u1 > u0 && v1 > v0;
        for (int i = 0; i < 4; i++) {
            var a = quad[i];
            var b = quad[(i + 1) & 3];
            rectangle &= (a.u == b.u) != (a.v == b.v);
        }
        if (!rectangle) {
            next().remap(quad, sprite, sprite, -1, neighbors.face, null, -1);
            return;
        }
        boolean uniform = mask == 0 || mask == 3 || mask == 12 || mask == 15 || mask == 255;
        for (int i = 0; i < 4; i++) {
            if (!uniform && (((i & 1) == 0 ? u0 >= midU : u1 <= midU) || ((i & 2) == 0 ? v0 >= midV : v1 <= midV))) continue;
            TextureAtlasSprite tile = rule.tiles[CtmLayout.compact(mask, i)];
            if (tile == null) tile = sprite;
            next().remap(quad, sprite, tile, uniform ? -1 : i, neighbors.face, null, -1);
            if (uniform) break;
        }
    }
}
