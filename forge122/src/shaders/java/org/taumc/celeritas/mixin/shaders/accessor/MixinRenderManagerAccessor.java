package org.taumc.celeritas.mixin.shaders.accessor;

import net.minecraft.client.renderer.entity.RenderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderManager.class)
public interface MixinRenderManagerAccessor {
    @Accessor("renderOutlines")
    boolean celeritas$isRenderingOutlines();
}
