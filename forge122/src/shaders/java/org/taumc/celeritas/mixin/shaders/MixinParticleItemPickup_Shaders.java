package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.particle.ParticleItemPickup;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ParticleItemPickup.class)
public class MixinParticleItemPickup_Shaders {
    @WrapOperation(method = "renderParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V"))
    private void celeritas$renderPickupWithParticleShader(RenderManager renderer, Entity item,
            double x, double y, double z, float yaw, float partialTicks, boolean debug, Operation<Void> original) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(current instanceof VintageIrisRenderingPipeline pipeline)) {
            original.call(renderer, item, x, y, z, yaw, partialTicks, debug);
            return;
        }
        pipeline.renderVintageItemPickup(() -> original.call(renderer, item, x, y, z, yaw, partialTicks, debug));
    }
}
