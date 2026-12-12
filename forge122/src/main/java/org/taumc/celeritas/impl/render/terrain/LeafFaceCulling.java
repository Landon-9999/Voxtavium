package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.taumc.celeritas.impl.gui.SodiumGameOptions.LeafFaceCullingMode;

public final class LeafFaceCulling {
    private LeafFaceCulling() {
    }

    public static boolean shouldCull(LeafFaceCullingMode mode, IBlockAccess world, BlockPos pos, EnumFacing side) {
        if (mode == LeafFaceCullingMode.OFF) {
            return false;
        }

        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos(pos).move(side);
        if (!isFullLeaf(world.getBlockState(neighbor), world, neighbor)) {
            return false;
        }
        if (mode == LeafFaceCullingMode.AGGRESSIVE) {
            return true;
        }

        neighbor.move(side);
        return isFullLeaf(world.getBlockState(neighbor), world, neighbor);
    }

    private static boolean isFullLeaf(IBlockState state, IBlockAccess world, BlockPos pos) {
        if (!state.isFullCube()) {
            return false;
        }
        Block block = state.getBlock();
        return block instanceof BlockLeaves || state.getMaterial() == Material.LEAVES || block.isLeaves(state, world, pos);
    }

    public static void rebuildSecondLayer(CeleritasWorldRenderer renderer, IBlockAccess world, BlockPos pos,
                                          IBlockState oldState, IBlockState newState, boolean important) {
        int dx = extraSectionOffset(pos.getX());
        int dy = extraSectionOffset(pos.getY());
        int dz = extraSectionOffset(pos.getZ());
        if ((dx | dy | dz) == 0) {
            return;
        }
        if (oldState != null && newState != null && isFullLeaf(oldState, world, pos) == isFullLeaf(newState, world, pos)) {
            return;
        }

        int x = pos.getX() >> 4;
        int y = pos.getY() >> 4;
        int z = pos.getZ() >> 4;
        if (dx != 0) renderer.scheduleRebuildForChunk(x + dx, y, z, important);
        if (dy != 0) renderer.scheduleRebuildForChunk(x, y + dy, z, important);
        if (dz != 0) renderer.scheduleRebuildForChunk(x, y, z + dz, important);
    }

    private static int extraSectionOffset(int coordinate) {
        return switch (coordinate & 15) {
            case 1 -> -1;
            case 14 -> 1;
            default -> 0;
        };
    }
}
