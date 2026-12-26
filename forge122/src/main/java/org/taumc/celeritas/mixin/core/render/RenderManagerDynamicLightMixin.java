package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;
import org.taumc.celeritas.impl.render.skin.EntityTextures;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(RenderManager.class)
public abstract class RenderManagerDynamicLightMixin {
    @Unique
    private final SmoothEntityLight celeritas$entityLight = new SmoothEntityLight();

    @ModifyExpressionValue(method = {"renderEntityStatic", "renderMultipass"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;isBurning()Z"), require = 2)
    private boolean celeritas$preserveFullbrightBurningEntity(boolean burning, @Local(argsOnly = true) Entity entity) {
        if (burning) SmoothEntityLight.recordEyeLight(entity, -1);
        return burning;
    }

    @WrapOperation(method = "renderEntityStatic", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/OpenGlHelper;setLightmapTextureCoords(IFF)V"))
    private void celeritas$smoothEntityLightmap(int unit, float blockLight, float skyLight, Operation<Void> original,
            @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) float partialTicks) {
        this.celeritas$applySmoothLightmap(unit, blockLight, skyLight, original, entity, partialTicks, false);
    }

    @WrapOperation(method = "renderMultipass", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/OpenGlHelper;setLightmapTextureCoords(IFF)V"))
    private void celeritas$reuseEntityLightmap(int unit, float blockLight, float skyLight, Operation<Void> original,
            @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) float partialTicks) {
        this.celeritas$applySmoothLightmap(unit, blockLight, skyLight, original, entity, partialTicks, true);
    }

    @Unique
    private void celeritas$applySmoothLightmap(int unit, float blockLight, float skyLight, Operation<Void> original,
            Entity entity, float partialTicks, boolean multipass) {
        if (celeritas$useSmoothEntityLighting()
                && this.celeritas$entityLight.sampleEntity(entity, partialTicks, blockLight, skyLight, multipass)) {
            blockLight = this.celeritas$entityLight.blockLight();
            skyLight = this.celeritas$entityLight.skyLight();
        }
        original.call(unit, blockLight, skyLight);
    }

    @Unique
    private static boolean celeritas$useSmoothEntityLighting() {
        return CeleritasVintage.options().quality.smoothEntityLighting
                && !ShadowRenderingState.areShadowsCurrentlyBeingRendered();
    }

    @WrapMethod(method = "renderEntityStatic")
    private void celeritas$lightEntity(Entity entity, float partialTicks, boolean hideDebugBox, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        boolean smooth = celeritas$useSmoothEntityLighting();
        boolean restoreLightmap = previous > 0 || EntityDynamicLighting.isActive() || smooth;
        Entity previousCaptureEntity = SmoothEntityLight.capturedEntity();
        int previousEyeLight = SmoothEntityLight.capturedEyeLight();
        if (smooth) SmoothEntityLight.setBrightnessCapture(entity, -1);
        try {
            original.call(entity, partialTicks, hideDebugBox);
        } finally {
            if (smooth) SmoothEntityLight.setBrightnessCapture(previousCaptureEntity, previousEyeLight);
            EntityDynamicLighting.end(previous);
            if (restoreLightmap && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }

    @WrapOperation(method = "renderEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/Render;doRender(Lnet/minecraft/entity/Entity;DDDFF)V"))
    private void celeritas$excludeNestedEntityModels(Render<Entity> renderer, Entity entity,
            double x, double y, double z, float yaw, float partialTicks, Operation<Void> original) {
        boolean tileModel = EmissiveTextures.setRenderingTileModel(false);
        if (!tileModel && !EntityTextures.enabled()) {
            original.call(renderer, entity, x, y, z, yaw, partialTicks);
            return;
        }
        Entity previous = EntityTextures.setCurrent(entity);
        float lightX = OpenGlHelper.lastBrightnessX;
        float lightY = OpenGlHelper.lastBrightnessY;
        try {
            original.call(renderer, entity, x, y, z, yaw, partialTicks);
        } finally {
            EntityTextures.setCurrent(previous);
            EmissiveTextures.setRenderingTileModel(tileModel);
            if (EntityTextures.hasBrightnessOverrides()
                    && (lightX != OpenGlHelper.lastBrightnessX || lightY != OpenGlHelper.lastBrightnessY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
            }
        }
    }

    @WrapMethod(method = "renderMultipass")
    private void celeritas$lightMultipass(Entity entity, float partialTicks, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        boolean smooth = celeritas$useSmoothEntityLighting();
        boolean restoreLightmap = previous > 0 || EntityDynamicLighting.isActive() || smooth;
        Entity previousCaptureEntity = SmoothEntityLight.capturedEntity();
        int previousEyeLight = SmoothEntityLight.capturedEyeLight();
        if (smooth) SmoothEntityLight.setBrightnessCapture(entity, -1);
        boolean tileModel = EmissiveTextures.setRenderingTileModel(false);
        Entity previousEntity = EntityTextures.setCurrent(EntityTextures.enabled() ? entity : null);
        restoreLightmap |= EntityTextures.hasBrightnessOverrides();
        try {
            original.call(entity, partialTicks);
        } finally {
            EntityTextures.setCurrent(previousEntity);
            EmissiveTextures.setRenderingTileModel(tileModel);
            if (smooth) SmoothEntityLight.setBrightnessCapture(previousCaptureEntity, previousEyeLight);
            EntityDynamicLighting.end(previous);
            if (restoreLightmap && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }
}
