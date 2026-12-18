package org.taumc.celeritas.impl.compat.fluidlogged;

import git.jbredwards.fluidlogged_api.api.block.IFluidloggable;
import git.jbredwards.fluidlogged_api.api.util.FluidState;
import git.jbredwards.fluidlogged_api.api.util.FluidloggedUtils;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.impl.render.terrain.BlockRenderToggle;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;
import org.taumc.celeritas.impl.world.cloned.CeleritasBlockAccess;

public class FluidloggedCompat {
    /**
     * The mod ID of Fluidlogged API.
     */
    public static final String MODID = "fluidlogged_api";
    public static final boolean IS_LOADED = Loader.isModLoaded(MODID);

    public static FluidState getEmptyFluidState() {
        return FluidState.EMPTY;
    }

    private static FluidState renderableFluid(IBlockAccess world, BlockPos pos, IBlockState state) {
        FluidState fluid = FluidState.get(world, pos);
        if (fluid != FluidState.EMPTY && state.getBlock() instanceof IFluidloggable host
                && !host.shouldFluidRender(world, pos, state, fluid)) return FluidState.EMPTY;
        return fluid;
    }

    public static IBlockState getCtmNeighbor(IBlockAccess world, BlockPos pos, IBlockState source, IBlockState other) {
        if (!FluidloggedUtils.isFluid(source) || FluidloggedUtils.isFluid(other)) return other;
        FluidState fluid = renderableFluid(world, pos, other);
        return fluid == FluidState.EMPTY || BlockRenderToggle.isDisabled(fluid.getState().getBlock()) ? other : fluid.getState();
    }

    public static void renderFluidState(CeleritasBlockAccess blockAccess, BlockPos pos, IBlockState state, VintageChunkBuildContext context, BlockRendererDispatcher dispatcher) {
        FluidState fluidState = renderableFluid(blockAccess, pos, state);
        if (fluidState != FluidState.EMPTY) {
            IBlockState renderState = fluidState.getState().getActualState(blockAccess, pos);
            var block = renderState.getBlock();
            if (BlockRenderToggle.isDisabled(block)) {
                return;
            }

            for (BlockRenderLayer layer : VintageChunkBuildContext.LAYERS) {
                if (block.canRenderInLayer(renderState, layer)) {
                    ForgeHooksClient.setRenderLayer(layer);
                    var buffer = context.getBufferForLayer(layer);
                    int startVertex = context.trackQuads() ? buffer.getVertexCount() : 0;
                    dispatcher.renderBlock(renderState, pos, blockAccess, buffer);
                    if (context.trackQuads()) {
                        context.recordRenderedQuads(layer, startVertex, buffer.getVertexCount(), renderState, pos);
                    }
                }
            }
        }
    }
}
