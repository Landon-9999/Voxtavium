package org.taumc.celeritas.mixin.shaders;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderLightningBolt;
import net.minecraft.entity.effect.EntityLightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;

@Mixin(RenderLightningBolt.class)
public class MixinRenderLightningBolt_Shaders {
    @Unique
    private static final NamespacedId celeritas$LIGHTNING_BOLT_ID = new NamespacedId("minecraft", "lightning_bolt");

    @Unique
    private VintageIrisRenderingPipeline celeritas$lightningPipeline;

    @Unique
    private int celeritas$previousEntityId;

    @Inject(method = "doRender(Lnet/minecraft/entity/effect/EntityLightningBolt;DDDFF)V", at = @At("HEAD"))
    private void celeritas$beginLightningShaderBridge(EntityLightningBolt entity, double x, double y, double z,
            float entityYaw, float partialTicks, CallbackInfo ci) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(pipeline instanceof VintageIrisRenderingPipeline vintagePipeline)
                || ((MixinRenderManagerAccessor) Minecraft.getMinecraft().getRenderManager()).celeritas$isRenderingOutlines()) {
            return;
        }

        Object2IntFunction<NamespacedId> entityIds = WorldRenderingSettings.INSTANCE.getEntityIds();
        this.celeritas$previousEntityId = CapturedRenderingState.INSTANCE.getCurrentRenderedEntity();
        CapturedRenderingState.INSTANCE.setCurrentEntity(
                entityIds == null ? 0 : entityIds.getInt(celeritas$LIGHTNING_BOLT_ID));
        if (vintagePipeline.beginVintageLightningRendering()) {
            this.celeritas$lightningPipeline = vintagePipeline;
        } else {
            CapturedRenderingState.INSTANCE.setCurrentEntity(this.celeritas$previousEntityId);
        }
    }

    @Inject(method = "doRender(Lnet/minecraft/entity/effect/EntityLightningBolt;DDDFF)V", at = @At("RETURN"))
    private void celeritas$endLightningShaderBridge(EntityLightningBolt entity, double x, double y, double z,
            float entityYaw, float partialTicks, CallbackInfo ci) {
        if (this.celeritas$lightningPipeline == null) {
            return;
        }

        CapturedRenderingState.INSTANCE.setCurrentEntity(this.celeritas$previousEntityId);
        this.celeritas$lightningPipeline.endVintageLightningRendering();
        this.celeritas$lightningPipeline = null;
    }
}
