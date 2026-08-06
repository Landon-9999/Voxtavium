package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Render.class)
public class MixinRender_Shaders {
    @Redirect(
            method = "doRenderShadowAndFire",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/RenderManager;isRenderShadow()Z"
            )
    )
    private boolean celeritas$shouldRenderVanillaEntityShadow(RenderManager renderManager) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        return renderManager.isRenderShadow()
                && (pipeline == null || !pipeline.shouldDisableVanillaEntityShadows());
    }
}
