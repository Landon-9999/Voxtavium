package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.renderer.block.model.ModelBakery;
import net.minecraftforge.client.model.ModelLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitModels;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;

@Mixin(ModelBakery.class)
public abstract class CitModelLoaderMixin {
    @Inject(method = "registerVariantNames", at = @At("RETURN"))
    private void celeritas$captureCitModelLoader(CallbackInfo ci) {
        if (CitRegistry.enabled() && (Object) this instanceof ModelLoader loader) CitModels.loading(loader);
    }
}
