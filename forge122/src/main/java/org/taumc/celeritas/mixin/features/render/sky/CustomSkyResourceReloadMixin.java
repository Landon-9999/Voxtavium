package org.taumc.celeritas.mixin.features.render.sky;

import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.entity.VanillaEndPortalRenderer;
import org.taumc.celeritas.impl.render.sky.custom.CustomSkyResources;

import java.util.List;

@Mixin(SimpleReloadableResourceManager.class)
public abstract class CustomSkyResourceReloadMixin {
    @Inject(method = "reloadResources", at = @At("RETURN"))
    private void celeritas$reloadCustomSkies(List<IResourcePack> packs, CallbackInfo ci) {
        VanillaEndPortalRenderer.clear();
        CustomSkyResources.reload((SimpleReloadableResourceManager) (Object) this);
    }
}
