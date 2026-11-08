package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;
import org.taumc.celeritas.impl.compat.citnbt.CitAnimations;
import java.util.List;

@Mixin(SimpleReloadableResourceManager.class)
public abstract class CitResourceReloadMixin {
    @ModifyVariable(method = "reloadResources", at = @At("HEAD"), argsOnly = true)
    private List<IResourcePack> celeritas$loadCitPacks(List<IResourcePack> packs) {
        return CitResources.prepare(packs);
    }

    @Inject(method = "reloadResources", at = @At("RETURN"))
    private void celeritas$reloadCitAnimations(List<IResourcePack> packs, CallbackInfo ci) {
        if (CitRegistry.enabled()) {
            CitAnimations.reload((SimpleReloadableResourceManager) (Object) this,
                    Minecraft.getMinecraft().getTextureManager());
        }
    }

    @Inject(method = "registerReloadListener", at = @At("RETURN"))
    private void celeritas$initializeCitAnimations(IResourceManagerReloadListener listener, CallbackInfo ci) {
        if (CitRegistry.enabled() && listener instanceof TextureManager textures) {
            CitAnimations.reload((SimpleReloadableResourceManager) (Object) this, textures);
        }
    }
}
