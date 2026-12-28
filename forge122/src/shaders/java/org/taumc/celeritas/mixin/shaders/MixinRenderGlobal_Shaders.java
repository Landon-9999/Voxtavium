package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.compat.dh.DistantHorizonsDeferredRenderer;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageVanillaRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPhase;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.jed.JedSkySettings;
import org.taumc.celeritas.impl.render.cloud.CloudGeometryRenderer;
import org.taumc.celeritas.impl.render.cloud.CloudTwilight;
import org.taumc.celeritas.impl.render.sky.SmoothSkyRenderer;
import org.taumc.celeritas.impl.render.sky.ShaderCloudRendering;
import org.taumc.celeritas.impl.render.sky.custom.CustomSkyRenderer;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.fml.common.Loader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.FloatBuffer;

@Mixin(RenderGlobal.class)
public class MixinRenderGlobal_Shaders {
    @Shadow
    private int cloudTickCounter;

    @Unique
    private static final VertexFormat celeritas$SELECTION_LINE_FORMAT = new VertexFormat()
            .addElement(DefaultVertexFormats.POSITION_3F).addElement(DefaultVertexFormats.COLOR_4UB)
            .addElement(DefaultVertexFormats.NORMAL_3B).addElement(DefaultVertexFormats.PADDING_1B);

    @Unique
    private VintageIrisRenderingPipeline celeritas$selectionOutlinePipeline;

    @Unique
    private boolean celeritas$skyShaderBridgeActive;

    @Unique
    private boolean celeritas$drawVanillaSky;

    @Unique
    private JedSkySettings celeritas$jedSky = JedSkySettings.NONE;

    @Unique
    private boolean celeritas$cloudShaderBridgeActive;

    @Unique
    private boolean celeritas$skyFogColorOverridden;

    @Unique
    private static final FloatBuffer celeritas$skyFogColorBuffer = GLAllocation.createDirectFloatBuffer(4);

    @Inject(method = "renderSky(FI)V", at = @At("HEAD"))
    private void celeritas$beginSkyShaderBridge(float partialTicks, int pass, CallbackInfo ci) {
        CustomSkyRenderer.beginFrame(Minecraft.getMinecraft().world, partialTicks);
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        this.celeritas$skyShaderBridgeActive = pipeline instanceof VintageIrisRenderingPipeline
                && ((VintageIrisRenderingPipeline) pipeline).beginVintageSkyRendering();
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldProvider;getSkyRenderer()Lnet/minecraftforge/client/IRenderHandler;",
            remap = false))
    private IRenderHandler celeritas$preferPackSky(IRenderHandler renderer) {
        if (renderer != null && !CustomSkyRenderer.hasLayers()) return renderer;
        if (renderer != this.celeritas$jedSky.renderer()) {
            this.celeritas$jedSky = JedSkySettings.read(renderer);
        }
        return this.celeritas$jedSky.endSky() ? renderer : null;
    }

    @WrapWithCondition(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/IRenderHandler;render(FLnet/minecraft/client/multiplayer/WorldClient;Lnet/minecraft/client/Minecraft;)V",
            remap = false))
    private boolean celeritas$renderProviderSky(IRenderHandler renderer, float partialTicks, WorldClient world, Minecraft mc) {
        if (!CustomSkyRenderer.hasLayers() || !this.celeritas$jedSky.endSky()) return true;
        this.celeritas$renderStandaloneSky();
        return false;
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;disableTexture2D()V", ordinal = 0,
            shift = At.Shift.AFTER))
    private void celeritas$beginStandardSkyShaderPhase(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        boolean shaderSky = this.celeritas$skyShaderBridgeActive && pipeline != null;
        boolean renderSky = pipeline == null || pipeline.shouldRenderSky();
        boolean smooth = this.celeritas$useSmoothSky();
        this.celeritas$drawVanillaSky = renderSky && !smooth;
        if (shaderSky) {
            pipeline.setVintageSkyPhase(WorldRenderingPhase.SKY);
        }

        if (renderSky && (smooth || (shaderSky && pipeline.hasDedicatedSkyProgram()))) {
            this.celeritas$renderSkyBackdrop(partialTicks, pass, shaderSky);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/vertex/VertexBuffer;drawArrays(I)V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GlStateManager;disableTexture2D()V", ordinal = 0),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;calcSunriseSunsetColors(FF)[F")))
    private void celeritas$replaceUpperSkyVbo(VertexBuffer vertexBuffer, int mode) {
        if (this.celeritas$drawVanillaSky) {
            vertexBuffer.drawArrays(mode);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GlStateManager;disableTexture2D()V", ordinal = 0),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;calcSunriseSunsetColors(FF)[F")))
    private void celeritas$replaceUpperSkyList(int list) {
        if (this.celeritas$drawVanillaSky) {
            GlStateManager.callList(list);
        }
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;disableFog()V", ordinal = 0,
            shift = At.Shift.AFTER))
    private void celeritas$restoreSkyFogColor(float partialTicks, int pass, CallbackInfo ci) {
        if (this.celeritas$skyFogColorOverridden) {
            Minecraft minecraft = Minecraft.getMinecraft();
            this.celeritas$setSkyFogColor(minecraft.entityRenderer.fogColorRed,
                    minecraft.entityRenderer.fogColorGreen,
                    minecraft.entityRenderer.fogColorBlue);
            this.celeritas$skyFogColorOverridden = false;
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/vertex/VertexBuffer;drawArrays(I)V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/entity/EntityPlayerSP;getPositionEyes(F)Lnet/minecraft/util/math/Vec3d;"),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;isSkyColored()Z")))
    private void celeritas$suppressLowerSkyVbo(VertexBuffer vertexBuffer, int mode) {
        if (this.celeritas$drawVanillaSky) {
            vertexBuffer.drawArrays(mode);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/entity/EntityPlayerSP;getPositionEyes(F)Lnet/minecraft/util/math/Vec3d;"),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;isSkyColored()Z")))
    private void celeritas$suppressConditionalLowerSkyList(int list) {
        if (this.celeritas$drawVanillaSky) {
            GlStateManager.callList(list);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/entity/EntityPlayerSP;getPositionEyes(F)Lnet/minecraft/util/math/Vec3d;"),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;isSkyColored()Z")))
    private void celeritas$suppressVanillaVoidBox(Tessellator tessellator) {
        if (this.celeritas$drawVanillaSky) {
            tessellator.draw();
        } else {
            this.celeritas$discardTessellator(tessellator);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;isSkyColored()Z"),
            to = @At("TAIL")))
    private void celeritas$suppressLowerSkyList(int list) {
        if (this.celeritas$drawVanillaSky) {
            GlStateManager.callList(list);
        }
    }

    @WrapOperation(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldProvider;calcSunriseSunsetColors(FF)[F"))
    private float[] celeritas$sunsetColors(net.minecraft.world.WorldProvider provider, float angle,
            float partialTicks, Operation<float[]> original, @Local(argsOnly = true) int pass) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (pipeline != null && !pipeline.shouldRenderSky()) return null;
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.beginVintageSunsetRendering();
        }
        float[] colors = original.call(provider, angle, partialTicks);
        if (pipeline == null && this.celeritas$useSmoothSky()) {
            boolean drawHorizonFog = CeleritasVintage.options().quality.terrainFog;
            if (colors != null) SmoothSkyRenderer.renderTwilight(colors, angle, pass, drawHorizonFog);
            if (drawHorizonFog) {
                var renderer = Minecraft.getMinecraft().entityRenderer;
                SmoothSkyRenderer.renderHorizonFog(renderer.fogColorRed, renderer.fogColorGreen, renderer.fogColorBlue);
            }
            return null;
        }
        return colors;
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;enableTexture2D()V", ordinal = 0,
            shift = At.Shift.AFTER))
    private void celeritas$beginTexturedSkyShaderBridge(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        boolean shaderSky = this.celeritas$skyShaderBridgeActive && pipeline != null;
        boolean customSky = CustomSkyRenderer.hasLayers();
        if (shaderSky) {
            pipeline.beginVintageSkyTexturedRendering(customSky
                    ? WorldRenderingPhase.CUSTOM_SKY : WorldRenderingPhase.SKY);
        }
        if (customSky) {
            try {
                CustomSkyRenderer.render(false);
            } finally {
                if (shaderSky) pipeline.setVintageSkyPhase(WorldRenderingPhase.SKY);
            }
        }
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldProvider;isSurfaceWorld()Z"))
    private boolean celeritas$renderNonSurfaceSky(boolean surface) {
        if (!surface) this.celeritas$renderStandaloneSky();
        return surface;
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;renderSkyEnd()V"))
    private void celeritas$beginTexturedEndSky(float partialTicks, int pass, CallbackInfo ci) {
        if (!this.celeritas$skyShaderBridgeActive) return;
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (pipeline != null) pipeline.beginVintageSkyTexturedRendering(WorldRenderingPhase.SKY);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;renderSkyEnd()V", shift = At.Shift.AFTER))
    private void celeritas$renderCustomEndSky(float partialTicks, int pass, CallbackInfo ci) {
        this.celeritas$renderStandaloneSky();
    }

    @Unique
    private void celeritas$renderStandaloneSky() {
        if (!CustomSkyRenderer.hasLayers()) return;
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        boolean shaderSky = this.celeritas$skyShaderBridgeActive && pipeline != null;
        if (shaderSky) pipeline.beginVintageSkyTexturedRendering(WorldRenderingPhase.CUSTOM_SKY);
        try {
            CustomSkyRenderer.render(true);
        } finally {
            if (shaderSky) pipeline.setVintageSkyPhase(WorldRenderingPhase.SKY);
        }
    }

    @Inject(method = "setWorldAndLoadRenderers", at = @At("HEAD"))
    private void celeritas$clearCustomSky(WorldClient world, CallbackInfo ci) {
        CustomSkyRenderer.clear();
        this.celeritas$jedSky = JedSkySettings.NONE;
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private ResourceLocation celeritas$customSunTexture(ResourceLocation original) {
        return CustomSkyRenderer.celestialTexture(original, false);
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;MOON_PHASES_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private ResourceLocation celeritas$customMoonTexture(ResourceLocation original) {
        return CustomSkyRenderer.celestialTexture(original, true);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V", ordinal = 0,
            shift = At.Shift.AFTER), slice = @Slice(
            from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GlStateManager;enableTexture2D()V", ordinal = 0),
            to = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;")))
    private void celeritas$applySunPathRotation(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            GlStateManager.rotate(pipeline.getSunPathRotation(), 0.0F, 0.0F, 1.0F);
        }
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private void celeritas$beginSunShaderPhase(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.setVintageSkyPhase(WorldRenderingPhase.SUN);
        }
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;MOON_PHASES_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private void celeritas$beginMoonShaderPhase(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.setVintageSkyPhase(WorldRenderingPhase.MOON);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"), slice = @Slice(
            from = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;"),
            to = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;MOON_PHASES_TEXTURES:Lnet/minecraft/util/ResourceLocation;")))
    private void celeritas$renderSunFromPackDirective(Tessellator tessellator) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!this.celeritas$jedSky.disableSun() && (pipeline == null || pipeline.shouldRenderSun())) {
            CustomSkyRenderer.drawCelestial(tessellator, false);
        } else {
            this.celeritas$discardTessellator(tessellator);
        }
    }

    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"), slice = @Slice(
            from = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;MOON_PHASES_TEXTURES:Lnet/minecraft/util/ResourceLocation;"),
            to = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/WorldClient;getStarBrightness(F)F")))
    private void celeritas$renderMoonFromPackDirective(Tessellator tessellator) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!this.celeritas$jedSky.disableMoon() && (pipeline == null || pipeline.shouldRenderMoon())) {
            CustomSkyRenderer.drawCelestial(tessellator, true);
        } else {
            this.celeritas$discardTessellator(tessellator);
        }
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/WorldClient;getStarBrightness(F)F"))
    private float celeritas$starBrightness(float brightness) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.beginVintageSkyBasicRendering(WorldRenderingPhase.STARS);
        }
        if (this.celeritas$jedSky.disableStars() || CustomSkyRenderer.hidesVanillaStars()) return 0.0F;
        return pipeline == null || pipeline.shouldRenderStars() ? brightness : 0.0F;
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/entity/EntityPlayerSP;getPositionEyes(F)Lnet/minecraft/util/math/Vec3d;"))
    private void celeritas$beginVoidShaderPhase(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.setVintageSkyPhase(WorldRenderingPhase.VOID);
        }
    }

    @Inject(method = "renderSky(FI)V", at = @At("RETURN"))
    private void celeritas$endSkyShaderBridge(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$skyShaderBridgeActive && pipeline != null) {
            pipeline.endVintageSkyRendering();
        } else if (pipeline == null) {
            Minecraft minecraft = Minecraft.getMinecraft();
            GlStateManager.clearColor(minecraft.entityRenderer.fogColorRed,
                    minecraft.entityRenderer.fogColorGreen,
                    minecraft.entityRenderer.fogColorBlue,
                    1.0F);
        }
        if (this.celeritas$useSmoothSky()) {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
        this.celeritas$skyShaderBridgeActive = false;
    }

    @Inject(method = "deleteAllDisplayLists", at = @At("RETURN"))
    private void celeritas$destroyCachedEnvironmentGeometry(CallbackInfo ci) {
        CloudGeometryRenderer.destroy();
        SmoothSkyRenderer.destroy();
    }

    @Inject(method = "onResourceManagerReload", at = @At("RETURN"))
    private void celeritas$reloadCloudTexture(CallbackInfo ci) {
        CloudGeometryRenderer.reloadCloudTexture();
    }

    @ModifyExpressionValue(method = {"renderClouds", "renderCloudsFancy"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldProvider;getCloudHeight()F"), require = 2)
    private float celeritas$adjustCloudHeight(float height) {
        return CeleritasVintage.options().quality.getCloudHeight(height);
    }

    @ModifyExpressionValue(method = {"renderClouds", "renderCloudsFancy"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/WorldClient;getCloudColour(F)Lnet/minecraft/util/math/Vec3d;"), require = 2)
    private Vec3d celeritas$tintTwilightClouds(Vec3d base, float partialTicks) {
        return CloudTwilight.ambient(base, partialTicks);
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void celeritas$beginCloudShaderBridge(float partialTicks, int pass, double x, double y, double z,
            CallbackInfo ci) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (ShaderCloudRendering.shouldSuppressVanilla(pipeline)) {
            this.celeritas$cloudShaderBridgeActive = false;
            ci.cancel();
            return;
        }

        this.celeritas$cloudShaderBridgeActive = pipeline instanceof VintageIrisRenderingPipeline
                && ((VintageIrisRenderingPipeline) pipeline).beginVintageCloudRendering();
    }

    @Inject(method = "renderClouds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;renderCloudsFancy(FIDDD)V"), cancellable = true)
    private void celeritas$renderCachedFancyClouds(float partialTicks, int pass, double x, double y, double z,
            CallbackInfo ci) {
        this.celeritas$renderCachedClouds(true, partialTicks, pass, x, y, z, ci);
    }

    @Inject(method = "renderClouds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;disableCull()V", ordinal = 0), cancellable = true)
    private void celeritas$renderCachedFastClouds(float partialTicks, int pass, double x, double y, double z,
            CallbackInfo ci) {
        this.celeritas$renderCachedClouds(false, partialTicks, pass, x, y, z, ci);
    }

    @Unique
    private void celeritas$renderCachedClouds(boolean fancy, float partialTicks, int pass, double x, double y, double z,
            CallbackInfo ci) {
        if (!CeleritasVintage.options().quality.useFastCloudCache) return;

        boolean shaders = this.celeritas$cloudShaderBridgeActive;
        if (!shaders && !(IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageVanillaRenderingPipeline)) {
            return;
        }
        if (!shaders && !fancy) {
            CloudGeometryRenderer.renderFast(partialTicks, pass, x, y, z, this.cloudTickCounter);
        } else if (!CloudGeometryRenderer.renderCloudMesh(fancy, shaders, partialTicks, pass, x, y, z, this.cloudTickCounter)) {
            if (shaders) return;
            CloudGeometryRenderer.renderFancy(partialTicks, pass, x, y, z, this.cloudTickCounter);
        }
        this.celeritas$finishCloudShaderBridge();
        ci.cancel();
    }

    @WrapOperation(method = {"renderClouds", "renderCloudsFancy"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"), require = 2)
    private void celeritas$drawCloudsWithSkyLight(Tessellator tessellator, Operation<Void> original) {
        if (!this.celeritas$cloudShaderBridgeActive) {
            original.call(tessellator);
            return;
        }

        float blockLight = OpenGlHelper.lastBrightnessX;
        float skyLight = OpenGlHelper.lastBrightnessY;
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 0.0F, 240.0F);
        try {
            original.call(tessellator);
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, blockLight, skyLight);
        }
    }

    @Inject(method = "renderClouds", at = @At("RETURN"))
    private void celeritas$endCloudShaderBridge(float partialTicks, int pass, double x, double y, double z,
            CallbackInfo ci) {
        this.celeritas$finishCloudShaderBridge();
    }

    @Unique
    private void celeritas$finishCloudShaderBridge() {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        if (this.celeritas$cloudShaderBridgeActive && pipeline != null) {
            pipeline.endVintageCloudRendering();
        }
        this.celeritas$cloudShaderBridgeActive = false;
    }

    @Unique
    private VintageIrisRenderingPipeline celeritas$getVintagePipeline() {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        return pipeline instanceof VintageIrisRenderingPipeline ? (VintageIrisRenderingPipeline) pipeline : null;
    }

    @Unique
    private void celeritas$renderSkyBackdrop(float partialTicks, int pass, boolean shaderSky) {
        Minecraft minecraft = Minecraft.getMinecraft();
        Vec3d skyColor = minecraft.world.getSkyColor(minecraft.getRenderViewEntity(), partialTicks);
        float red = (float) skyColor.x;
        float green = (float) skyColor.y;
        float blue = (float) skyColor.z;

        if (pass != 2) {
            float transformedRed = (red * 30.0F + green * 59.0F + blue * 11.0F) / 100.0F;
            float transformedGreen = (red * 30.0F + green * 70.0F) / 100.0F;
            float transformedBlue = (red * 30.0F + blue * 70.0F) / 100.0F;
            red = transformedRed;
            green = transformedGreen;
            blue = transformedBlue;
        }

        if (shaderSky) {
            SmoothSkyRenderer.renderShaderSky(red, green, blue);
            return;
        }

        this.celeritas$clearVanillaSky(red, green, blue);
        this.celeritas$setSkyFogColor(red, green, blue);
        this.celeritas$skyFogColorOverridden = true;
    }

    @Unique
    private void celeritas$clearVanillaSky(float red, float green, float blue) {
        GlStateManager.clearColor(red, green, blue, 1.0F);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT);
        GlStateManager.disableFog();
    }

    @Unique
    private boolean celeritas$useSmoothSky() {
        return CeleritasVintage.options().quality.useSmoothSky;
    }

    @Unique
    private void celeritas$setSkyFogColor(float red, float green, float blue) {
        celeritas$skyFogColorBuffer.clear();
        celeritas$skyFogColorBuffer.put(red).put(green).put(blue).put(1.0F);
        celeritas$skyFogColorBuffer.flip();
        GlStateManager.glFog(GL11.GL_FOG_COLOR, celeritas$skyFogColorBuffer);
    }

    @Unique
    private void celeritas$discardTessellator(Tessellator tessellator) {
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.finishDrawing();
        buffer.reset();
    }

    @Inject(method = "renderBlockLayer", at = @At("HEAD"))
    private void iris$beginTranslucentStage(BlockRenderLayer blockLayerIn, double partialTicks, int pass, Entity entityIn,
            CallbackInfoReturnable<Integer> cir) {
        if (blockLayerIn != BlockRenderLayer.TRANSLUCENT) {
            return;
        }

        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline == null) {
            return;
        }

        pipeline.beginTranslucents();
        if (pipeline instanceof VintageIrisRenderingPipeline
                && Loader.isModLoaded("distanthorizons")
                && !ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            DistantHorizonsDeferredRenderer.render();
        }
    }

    @WrapOperation(method = "drawBlockDamageTexture", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"))
    private void celeritas$drawBlockDamage(Tessellator tessellator, Operation<Void> original) {
        VintageIrisRenderingPipeline pipeline = this.celeritas$getVintagePipeline();
        boolean active = pipeline != null && tessellator.getBuffer().getVertexCount() > 0
                && !ShadowRenderingState.areShadowsCurrentlyBeingRendered() && pipeline.beginVintageDamagedBlockRendering();
        try {
            original.call(tessellator);
        } finally {
            if (active) pipeline.endVintageDamagedBlockRendering();
        }
    }

    @Inject(method = "drawSelectionBox", at = @At("HEAD"))
    private void celeritas$beginSelectionOutlineShaderBridge(EntityPlayer player, RayTraceResult movingObjectPositionIn,
            int execute, float partialTicks, CallbackInfo ci) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        this.celeritas$selectionOutlinePipeline = pipeline instanceof VintageIrisRenderingPipeline vintage
                && vintage.beginVintageLineRendering() ? vintage : null;
    }

    @WrapWithCondition(method = "drawSelectionBox", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;drawSelectionBoundingBox(Lnet/minecraft/util/math/AxisAlignedBB;FFFF)V"))
    private boolean celeritas$drawSelectionEdges(AxisAlignedBB box, float red, float green, float blue, float alpha) {
        if (this.celeritas$selectionOutlinePipeline == null) {
            return true;
        }
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        boolean expanded = this.celeritas$selectionOutlinePipeline.usesExpandedSelectionLines();
        buffer.begin(expanded ? GL11.GL_TRIANGLES : GL11.GL_LINES,
                expanded ? celeritas$SELECTION_LINE_FORMAT : DefaultVertexFormats.POSITION_COLOR);
        for (int corner = 0; corner < 4; corner++) {
            double x = (corner & 1) == 0 ? box.minX : box.maxX;
            double y = (corner & 1) == 0 ? box.minY : box.maxY;
            double z = (corner & 2) == 0 ? box.minZ : box.maxZ;
            celeritas$selectionEdge(buffer, expanded, box.minX, y, z, box.maxX, y, z, 1, 0, 0, red, green, blue, alpha);
            celeritas$selectionEdge(buffer, expanded, x, box.minY, z, x, box.maxY, z, 0, 1, 0, red, green, blue, alpha);
            y = (corner & 2) == 0 ? box.minY : box.maxY;
            celeritas$selectionEdge(buffer, expanded, x, y, box.minZ, x, y, box.maxZ, 0, 0, 1, red, green, blue, alpha);
        }
        if (expanded) {
            GL11.glPushAttrib(GL11.GL_POLYGON_BIT);
            try {
                GL11.glDisable(GL11.GL_CULL_FACE);
                tessellator.draw();
            } finally {
                GL11.glPopAttrib();
            }
        } else {
            tessellator.draw();
        }
        return false;
    }

    @Unique
    private static void celeritas$selectionEdge(BufferBuilder buffer, boolean expanded,
            double x0, double y0, double z0, double x1, double y1, double z1,
            float nx, float ny, float nz, float red, float green, float blue, float alpha) {
        if (!expanded) {
            buffer.pos(x0, y0, z0).color(red, green, blue, alpha).endVertex();
            buffer.pos(x1, y1, z1).color(red, green, blue, alpha).endVertex();
            return;
        }
        buffer.pos(x0, y0, z0).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
        buffer.pos(x0, y0, z0).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
        buffer.pos(x1, y1, z1).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
        buffer.pos(x1, y1, z1).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
        buffer.pos(x1, y1, z1).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
        buffer.pos(x0, y0, z0).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
    }

    @Inject(method = "drawSelectionBox", at = @At("RETURN"))
    private void celeritas$endSelectionOutlineShaderBridge(EntityPlayer player, RayTraceResult movingObjectPositionIn,
            int execute, float partialTicks, CallbackInfo ci) {
        if (this.celeritas$selectionOutlinePipeline != null) {
            this.celeritas$selectionOutlinePipeline.endVintageLineRendering();
            this.celeritas$selectionOutlinePipeline = null;
        }
    }
}
