package org.taumc.celeritas.impl.render.terrain.compile.pipeline;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import org.taumc.celeritas.impl.world.cloned.CeleritasBlockAccess;

public final class VintageBlockRenderer {
    private VintageBlockRenderer() {
    }

    public static boolean keepCompatibilityCallsite() {
        return false;
    }

    public void renderBlock(IBlockState state, BlockPos pos, CeleritasBlockAccess blockAccess, BlockRenderLayer layer) {
    }
}
