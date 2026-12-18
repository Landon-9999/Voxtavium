package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import org.taumc.celeritas.impl.compat.fluidlogged.FluidloggedCompat;

import java.util.List;

final class CtmNeighbors {
    private final CtmFilters.Sample source;
    private final CtmFilters.Sample neighbor;
    private final BlockPos.MutableBlockPos outside = new BlockPos.MutableBlockPos();
    EnumFacing face;
    private EnumFacing right, down;

    CtmNeighbors(CtmFilters.Sample source) {
        this.source = source;
        neighbor = new CtmFilters.Sample(source.world);
    }

    void clear() {
        neighbor.set(null);
    }

    void orient(EnumFacing face, Vertex[] quad) {
        this.face = face;
        var start = quad[0];
        boolean firstU = Math.abs(quad[1].u - start.u) > Math.abs(quad[3].u - start.u);
        var endU = firstU ? quad[1] : quad[3];
        var endV = firstU ? quad[3] : quad[1];
        right = direction(start, endU, endU.u - start.u);
        down = direction(start, endV, endV.v - start.v);
    }

    private static EnumFacing direction(Vertex a, Vertex b, float delta) {
        float sign = delta < 0 ? -1 : 1;
        return EnumFacing.getFacingFromVector((b.x - a.x) * sign, (b.y - a.y) * sign, (b.z - a.z) * sign);
    }

    private int coordinate(EnumFacing axis) {
        var pos = source.pos;
        int value = pos.getX() * axis.getXOffset() + pos.getY() * axis.getYOffset() + pos.getZ() * axis.getZOffset();
        return axis.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE ? value - 1 : value;
    }

    int select(CtmRule rule, TextureAtlasSprite sprite) {
        return switch (rule.method) {
            case FIXED -> 0;
            case RANDOM -> rule.random(source.pos, face);
            case REPEAT -> rule.repeat(coordinate(right), coordinate(down));
            case TOP -> face.getAxis() != EnumFacing.Axis.Y && connected(rule, sprite, EnumFacing.UP, null) ? 0 : -1;
            case HORIZONTAL -> CtmLayout.horizontal(sides(rule, sprite, 3));
            case VERTICAL -> CtmLayout.vertical(sides(rule, sprite, 12));
            case HORIZONTAL_VERTICAL -> CtmLayout.horizontalVertical(sides(rule, sprite, 15));
            case VERTICAL_HORIZONTAL -> CtmLayout.verticalHorizontal(sides(rule, sprite, 15));
            case CTM -> CtmLayout.ctm(mask(rule, sprite));
            case OVERLAY, CTM_COMPACT -> mask(rule, sprite);
        };
    }

    private EnumFacing side(int i) {
        return switch (i) {
            case 0 -> right.getOpposite();
            case 1 -> right;
            case 2 -> down.getOpposite();
            default -> down;
        };
    }

    private int sides(CtmRule rule, TextureAtlasSprite sprite, int wanted) {
        int mask = 0;
        for (int i = 0; i < 4; i++) {
            if ((wanted & (1 << i)) != 0 && connected(rule, sprite, side(i), null)) mask |= 1 << i;
        }
        return mask;
    }

    private int mask(CtmRule rule, TextureAtlasSprite sprite) {
        int mask = sides(rule, sprite, 15);
        boolean edgeOverlay = rule.method == CtmRule.Method.OVERLAY;
        for (int i = 0; i < 4; i++) {
            int horizontal = i & 1, vertical = 2 + (i >> 1);
            int adjacent = (1 << horizontal) | (1 << vertical);
            if ((mask & adjacent) != (edgeOverlay ? 0 : adjacent)) continue;
            if (!connected(rule, sprite, side(horizontal), side(vertical))) continue;
            if (edgeOverlay && !host(rule, sprite, side(horizontal)) && !host(rule, sprite, side(vertical))) continue;
            mask |= 16 << i;
        }
        return mask;
    }

    private void readNeighbor() {
        IBlockState other = source.world.getBlockState(neighbor.pos);
        if (FluidloggedCompat.IS_LOADED) {
            other = FluidloggedCompat.getCtmNeighbor(source.world, neighbor.pos, source.state, other);
        }
        neighbor.set(other);
    }

    private boolean host(CtmRule rule, TextureAtlasSprite sprite, EnumFacing side) {
        neighbor.pos.setPos(source.pos).move(side);
        readNeighbor();
        return rule.filters.matches(neighbor, face)
                && (rule.matchTiles.isEmpty() || hasTile(rule, sprite, true));
    }

    private boolean connected(CtmRule rule, TextureAtlasSprite sprite, EnumFacing first, EnumFacing second) {
        neighbor.pos.setPos(source.pos).move(first);
        if (second != null) neighbor.pos.move(second);
        readNeighbor();
        if (rule.method == CtmRule.Method.OVERLAY) {
            if (!neighbor.state.isFullCube() || neighbor.state == source.state) return false;
            if (source.world.getBlockState(outside.setPos(neighbor.pos).move(face)).isOpaqueCube()) return false;
        }
        if (rule.filters.hasConnectBlocks() || !rule.connectTiles.isEmpty()) {
            if (!rule.filters.connects(neighbor)) return false;
            if (!rule.connectTiles.isEmpty() && !hasTile(rule, sprite, false)) return false;
        } else if (rule.method != CtmRule.Method.OVERLAY && !same(rule, sprite)) {
            return false;
        }
        if (rule.innerSeams) {
            neighbor.pos.move(face);
            readNeighbor();
            if (same(rule, sprite)) return false;
        }
        return true;
    }

    private boolean same(CtmRule rule, TextureAtlasSprite sprite) {
        IBlockState state = source.state, other = neighbor.state;
        if (other == state && rule.connect != CtmRule.Connect.TILE) return true;
        return switch (rule.connect) {
            case STATE -> false;
            case BLOCK -> other.getBlock() == state.getBlock()
                    && other.getBlock().getMetaFromState(other) == state.getBlock().getMetaFromState(state);
            case MATERIAL -> other.getMaterial() == state.getMaterial();
            case TILE -> hasTile(rule, sprite, false);
        };
    }

    private boolean hasTile(CtmRule rule, TextureAtlasSprite sprite, boolean host) {
        if (neighbor.state.getRenderType() != EnumBlockRenderType.MODEL) return false;
        var actual = neighbor.actual();
        var model = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(actual);
        var extended = actual.getBlock().getExtendedState(actual, source.world, neighbor.pos);
        long seed = MathHelper.getPositionRandom(neighbor.pos);
        var previous = MinecraftForgeClient.getRenderLayer();
        ForgeHooksClient.setRenderLayer(actual.getBlock().getRenderLayer());
        try {
            return contains(model.getQuads(extended, face, seed), rule, sprite, host)
                    || contains(model.getQuads(extended, null, seed), rule, sprite, host);
        } finally {
            ForgeHooksClient.setRenderLayer(previous);
        }
    }

    private boolean contains(List<BakedQuad> quads, CtmRule rule, TextureAtlasSprite sprite, boolean host) {
        var names = host ? rule.matchTiles : rule.connectTiles;
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            if (quad.getFace() != face) continue;
            TextureAtlasSprite tile = quad.getSprite();
            if (tile != null && (names.isEmpty() ? tile == sprite : names.contains(tile.getIconName()))) return true;
        }
        return false;
    }
}
