package org.taumc.celeritas.mixin.shaders;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderDragon;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;

@Mixin(RenderDragon.class)
public class MixinRenderDragon_Shaders {
    @Unique
    private static final NamespacedId celeritas$CRYSTAL_BEAM_ID = new NamespacedId("minecraft", "end_crystal_beam");

    @Unique
    private static VintageIrisRenderingPipeline celeritas$crystalBeamPipeline;

    @Unique
    private static int celeritas$previousEntityId;

    @Unique
    private static VintageIrisRenderingPipeline celeritas$getVintagePipeline() {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline instanceof VintageIrisRenderingPipeline) {
            return (VintageIrisRenderingPipeline) pipeline;
        }

        return null;
    }

    @Inject(method = "renderCrystalBeams", at = @At("HEAD"))
    private static void celeritas$beginCrystalBeamShaderBridge(double x, double y, double z, float partialTicks,
            double crystalX, double crystalY, double crystalZ, int ticksExisted, double cameraX, double cameraY, double cameraZ,
            CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = celeritas$getVintagePipeline();
        if (pipeline == null || ((MixinRenderManagerAccessor) Minecraft.getMinecraft().getRenderManager()).celeritas$isRenderingOutlines()) {
            return;
        }

        Object2IntFunction<NamespacedId> entityIds = WorldRenderingSettings.INSTANCE.getEntityIds();
        int beamId = entityIds == null ? 0 : entityIds.getInt(celeritas$CRYSTAL_BEAM_ID);
        celeritas$previousEntityId = CapturedRenderingState.INSTANCE.getCurrentRenderedEntity();
        CapturedRenderingState.INSTANCE.setCurrentEntity(beamId);
        if (pipeline.beginVintageCrystalBeamRendering()) {
            celeritas$crystalBeamPipeline = pipeline;
            GL30.glVertexAttribI3i(11, beamId, 0, 0);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            Minecraft.getMinecraft().getTextureManager().bindTexture(RenderDragon.ENDERCRYSTAL_BEAM_TEXTURES);
        } else {
            CapturedRenderingState.INSTANCE.setCurrentEntity(celeritas$previousEntityId);
        }
    }

    @Inject(method = "renderCrystalBeams", at = @At("RETURN"))
    private static void celeritas$endCrystalBeamShaderBridge(double x, double y, double z, float partialTicks,
            double crystalX, double crystalY, double crystalZ, int ticksExisted, double cameraX, double cameraY, double cameraZ,
            CallbackInfo ci) {
        if (celeritas$crystalBeamPipeline == null) {
            return;
        }

        CapturedRenderingState.INSTANCE.setCurrentEntity(celeritas$previousEntityId);
        GL30.glVertexAttribI3i(11, celeritas$previousEntityId, 0, 0);
        try {
            celeritas$crystalBeamPipeline.endVintageCrystalBeamRendering();
        } finally {
            celeritas$crystalBeamPipeline = null;
        }
    }
}
