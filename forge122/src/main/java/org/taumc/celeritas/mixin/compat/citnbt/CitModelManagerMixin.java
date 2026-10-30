package org.taumc.celeritas.mixin.compat.citnbt;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.citnbt.CitModels;

@Mixin(ModelManager.class)
public abstract class CitModelManagerMixin {
    @ModifyReturnValue(method = "getModel", at = @At("RETURN"))
    private IBakedModel celeritas$trackCitModelName(IBakedModel model, ModelResourceLocation name) {
        CitModels.loaded(name, model);
        return model;
    }
}
