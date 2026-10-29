package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

@Pseudo
@Mixin(targets = "com.sabrepotato.citnbt.resources.ExternalResourcePack", remap = false)
public abstract class CitExternalResourcesMixin {
    @Redirect(method = "injectExternalResources", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/SimpleReloadableResourceManager;reloadResources(Ljava/util/List;)V", remap = true))
    private static void celeritas$reloadEnabledCitPacks(SimpleReloadableResourceManager manager, List<IResourcePack> packs) {
        Minecraft.getMinecraft().refreshResources();
    }
}
