package org.taumc.celeritas.mixin.shaders.accessor;

import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.shader.Framebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderGlobal.class)
public interface MixinRenderGlobalOutlineFramebufferAccessor {
    @Accessor("entityOutlineFramebuffer")
    Framebuffer celeritas$getEntityOutlineFramebuffer();
}
