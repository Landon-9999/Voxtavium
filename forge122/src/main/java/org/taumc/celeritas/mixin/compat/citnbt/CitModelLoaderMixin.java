package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.util.registry.IRegistry;
import net.minecraftforge.client.model.ModelLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.compat.citnbt.CitModels;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;

@Mixin(ModelLoader.class)
public abstract class CitModelLoaderMixin {
    @Inject(method = "setupModelRegistry", at = @At("HEAD"))
    private void celeritas$captureCitModelLoader(CallbackInfoReturnable<IRegistry<ModelResourceLocation, IBakedModel>> cir) {
        if (CitRegistry.enabled()) CitModels.loading((ModelLoader) (Object) this);
    }
}
