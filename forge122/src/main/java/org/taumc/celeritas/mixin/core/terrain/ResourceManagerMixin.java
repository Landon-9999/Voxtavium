package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

import java.util.List;

@Mixin(SimpleReloadableResourceManager.class)
public abstract class ResourceManagerMixin {
    @WrapMethod(method = "reloadResources")
    private void celeritas$reloadResources(List<IResourcePack> packs, Operation<Void> original) {
        CeleritasWorldRenderer.reloadResources((SimpleReloadableResourceManager) (Object) this, () -> original.call(packs));
    }
}
