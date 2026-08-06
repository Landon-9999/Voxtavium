package org.taumc.celeritas.impl.render.fluid;

import com.google.common.cache.LoadingCache;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.model.BakedModelWrapper;

import javax.annotation.Nullable;
import java.util.List;

public final class CeleritasFluidBakedModel extends BakedModelWrapper<IBakedModel> {
    private final LoadingCache<Long, IBakedModel> modelCache;

    public CeleritasFluidBakedModel(IBakedModel originalModel, LoadingCache<Long, IBakedModel> modelCache) {
        super(originalModel);
        this.modelCache = modelCache;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable IBlockState state, @Nullable EnumFacing side, long rand) {
        if (side == null || !(state instanceof CeleritasFluidExtendedBlockState)) {
            return super.getQuads(state, side, rand);
        }

        CeleritasFluidExtendedBlockState fluidState = (CeleritasFluidExtendedBlockState)state;
        Object cachedModel = fluidState.getCachedFluidModel(this);
        if (cachedModel == null) {
            cachedModel = this.modelCache.getUnchecked(fluidState.getFluidModelKey());
            fluidState.setCachedFluidModel(this, cachedModel);
        }
        return ((IBakedModel)cachedModel).getQuads(state, side, rand);
    }
}
