package org.taumc.celeritas.impl.compat.betterfoliage;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

public final class BetterFoliageCompat {
    private BetterFoliageCompat() {
    }

    public static boolean canRenderInLayer(Block block, IBlockState state, BlockRenderLayer layer) {
        return block.canRenderInLayer(state, layer);
    }

    public static boolean renderBlock(BlockRendererDispatcher dispatcher, IBlockState state, BlockPos pos,
                                      IBlockAccess blockAccess, BufferBuilder buffer) {
        return dispatcher.renderBlock(state, pos, blockAccess, buffer);
    }
}
