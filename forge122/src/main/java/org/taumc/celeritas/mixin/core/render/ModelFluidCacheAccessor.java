package org.taumc.celeritas.mixin.core.render;

import com.google.common.cache.LoadingCache;
import net.minecraft.client.renderer.block.model.IBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraftforge.client.model.ModelFluid$CachingBakedFluid", remap = false)
public interface ModelFluidCacheAccessor {
    @Accessor("modelCache")
    LoadingCache<Long, IBakedModel> getModelCache();
}
