package org.taumc.celeritas.mixin.shaders.compat;

import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.entityculling.EntityCullingTileEntityFilter;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;

import java.util.ArrayDeque;
import java.util.Deque;

@Pseudo
@Mixin(targets = "meldexun.renderlib.renderer.entity.EntityRenderer", remap = false)
public abstract class EntityCullingRenderLibMixin {
    @Unique
    private static final int celeritas$MODERN_ENTITY_MATERIAL_RANGE_START = 50000;

    @Unique
    private static final int celeritas$MODERN_ENTITY_MATERIAL_RANGE_END = 50128;

    @Unique
    private static final NamespacedId celeritas$CHICKEN_ENTITY_ID = new NamespacedId("minecraft", "chicken");

    @Unique
    private final Deque<Integer> celeritas$entityIdStack = new ArrayDeque<>();

    @Unique
    private final Deque<Boolean> celeritas$entityBridgeFrames = new ArrayDeque<>();

    @Unique
    private boolean celeritas$renderCurrentPass = true;

    @Unique
    private VintageIrisRenderingPipeline celeritas$entityPipeline;

    @Unique
    private boolean celeritas$entityShaderActive;

    @Unique
    private boolean celeritas$entityFallbackActive;

    @Unique
    private int celeritas$entityBridgeDepth;

    @Unique
    private boolean celeritas$shadowEntityBatchStatePrepared;

    @Inject(method = "renderEntities(F)V", at = @At("HEAD"), remap = false, require = 0)
    private void celeritas$beginShadowEntityBatch(float partialTicks, CallbackInfo ci) {
        this.celeritas$shadowEntityBatchStatePrepared = false;
    }

    @Inject(method = "preRenderEntity", at = @At("HEAD"), remap = false, require = 0)
    private void celeritas$prepareEntityShaderBridge(Entity entity, CallbackInfo ci) {
        this.celeritas$renderCurrentPass = true;
        this.celeritas$entityBridgeFrames.addLast(false);
    }

    @Redirect(method = "preRenderEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;shouldRenderInPass(I)Z", remap = true),
            remap = false, require = 0)
    private boolean celeritas$captureCurrentRenderPass(Entity entity, int pass) {
        return this.celeritas$renderCurrentPass = entity.shouldRenderInPass(pass);
    }

    @Redirect(method = "renderEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntityStatic(Lnet/minecraft/entity/Entity;FZ)V",
            remap = true), remap = false, require = 0)
    private void celeritas$renderEntityInCurrentPass(RenderManager renderManager, Entity entity,
            float partialTicks, boolean hideDebugBox) {
        if (this.celeritas$renderCurrentPass) {
            renderManager.renderEntityStatic(entity, partialTicks, hideDebugBox);
        }
    }

    @Redirect(method = "renderEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderMultipass(Lnet/minecraft/entity/Entity;F)V",
            remap = true), remap = false, require = 0)
    private void celeritas$renderMultipassEntityInCurrentPass(RenderManager renderManager, Entity entity,
            float partialTicks) {
        if (this.celeritas$renderCurrentPass) {
            renderManager.renderMultipass(entity, partialTicks);
        }
    }

    @Inject(method = "preRenderEntity", at = @At("RETURN"), remap = false, require = 0)
    private void celeritas$beginEntityShaderBridge(Entity entity, CallbackInfo ci) {
        if (!this.celeritas$renderCurrentPass || this.celeritas$entityBridgeFrames.isEmpty()) {
            return;
        }

        if (this.celeritas$startEntityShaderBridge(entity)) {
            this.celeritas$entityBridgeFrames.removeLast();
            this.celeritas$entityBridgeFrames.addLast(true);
        }
    }

    @Unique
    private boolean celeritas$startEntityShaderBridge(Entity entity) {
        if (this.celeritas$isOutlinePass()) {
            return false;
        }

        if (CommonShadowRenderer.ACTIVE) {
            boolean cacheBatchState = CeleritasVintage.options().advanced.useEntityShaderStateCache;
            this.celeritas$prepareShadowEntityRenderState(
                    !cacheBatchState || !this.celeritas$shadowEntityBatchStatePrepared);
            this.celeritas$shadowEntityBatchStatePrepared = true;
        }

        if (this.celeritas$entityBridgeDepth > 0) {
            this.celeritas$entityBridgeDepth++;
            if (this.celeritas$entityShaderActive) {
                this.celeritas$bindEntityShaderState(entity);
            }
            return true;
        }

        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(pipeline instanceof VintageIrisRenderingPipeline vintagePipeline)) {
            return false;
        }

        this.celeritas$entityPipeline = vintagePipeline;
        this.celeritas$entityShaderActive = vintagePipeline.beginVintageEntityRendering();
        this.celeritas$entityFallbackActive = !this.celeritas$entityShaderActive
                && vintagePipeline.beginVintageEntityFallbackRendering();
        if (!this.celeritas$entityShaderActive && !this.celeritas$entityFallbackActive) {
            this.celeritas$entityPipeline = null;
            return false;
        }

        this.celeritas$entityBridgeDepth = 1;
        if (this.celeritas$entityShaderActive) {
            this.celeritas$bindEntityShaderState(entity);
        }
        return true;
    }

    @Unique
    private void celeritas$prepareShadowEntityRenderState(boolean resetVertexInputs) {
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.disableBlend();
        GlStateManager.disableFog();
        GlStateManager.disableLighting();
        GlStateManager.disableColorMaterial();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);

        if (resetVertexInputs) {
            GL30.glBindVertexArray(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);

            OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);

            for (int attribute = 0; attribute < 16; attribute++) {
                GL20.glDisableVertexAttribArray(attribute);
            }
        }

        GL30.glVertexAttribI3i(11, 0, 0, 0);

        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.enableTexture2D();
        GlStateManager.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
        GlStateManager.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Inject(method = "postRenderEntity", at = @At("HEAD"), remap = false, require = 0)
    private void celeritas$endEntityShaderBridge(CallbackInfo ci) {
        boolean bridgeStarted = !this.celeritas$entityBridgeFrames.isEmpty()
                && this.celeritas$entityBridgeFrames.removeLast();
        this.celeritas$renderCurrentPass = true;
        if (bridgeStarted) {
            this.celeritas$stopEntityShaderBridge();
        }
    }

    @Inject(method = "renderEntities(F)V", at = @At("RETURN"), remap = false, require = 0)
    private void celeritas$finishShadowEntityBatch(float partialTicks, CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE) {
            this.celeritas$prepareShadowEntityRenderState(true);
        }
        this.celeritas$shadowEntityBatchStatePrepared = false;
    }

    @Unique
    private void celeritas$stopEntityShaderBridge() {
        if (this.celeritas$entityBridgeDepth <= 0 || this.celeritas$entityPipeline == null) {
            return;
        }

        if (this.celeritas$entityShaderActive) {
            this.celeritas$entityIdStack.removeLast();
        }
        this.celeritas$entityBridgeDepth--;
        if (this.celeritas$entityBridgeDepth > 0) {
            if (this.celeritas$entityShaderActive) {
                this.celeritas$bindEntityShaderState(this.celeritas$entityIdStack.getLast());
            }
            return;
        }

        if (this.celeritas$entityShaderActive) {
            CapturedRenderingState.INSTANCE.setCurrentEntity(0);
            CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
            this.celeritas$entityPipeline.resetVintageEntityUniformsBeforeEnd();
            this.celeritas$entityPipeline.endVintageEntityRendering();
        } else if (this.celeritas$entityFallbackActive) {
            this.celeritas$entityPipeline.endVintageEntityFallbackRendering();
        }

        this.celeritas$entityPipeline = null;
        this.celeritas$entityShaderActive = false;
        this.celeritas$entityFallbackActive = false;
    }

    @Unique
    private void celeritas$bindEntityShaderState(Entity entity) {
        int entityId = this.celeritas$getEntityShaderId(entity);
        this.celeritas$entityIdStack.addLast(entityId);
        this.celeritas$bindEntityShaderState(entityId);
    }

    @Unique
    private void celeritas$bindEntityShaderState(int entityId) {
        CapturedRenderingState.INSTANCE.setCurrentEntity(entityId);
        CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
        this.celeritas$entityPipeline.updateVintageEntityUniformsAfterBind();
        GL30.glVertexAttribI3i(11, entityId, 0, 0);
    }

    @Inject(method = "isOcclusionCulled", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$keepShadowCasters(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (CommonShadowRenderer.ACTIVE && EntityCullingTileEntityFilter.isShaderCompatibilityEnabled()) {
            cir.setReturnValue(!EntityCullingTileEntityFilter.shouldRenderEntityShadow(entity));
        }
    }

    @Inject(method = "setCanBeOcclusionCulled", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$preserveCameraCullingStateDuringShadow(Entity entity, boolean canBeCulled,
            CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE && EntityCullingTileEntityFilter.isShaderCompatibilityEnabled()) {
            EntityCullingTileEntityFilter.recordShadowEligibility(entity, canBeCulled);
            ci.cancel();
        } else if (!canBeCulled
                && entity != Minecraft.getMinecraft().getRenderViewEntity()
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline
                && EntityCullingTileEntityFilter.commitCombinedEligibility(entity, false)) {
            ci.cancel();
        }
    }

    @Inject(method = "isRenderEntityOutlines", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$skipShadowEntityOutlines(CallbackInfoReturnable<Boolean> cir) {
        if (CommonShadowRenderer.ACTIVE) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private boolean celeritas$isOutlinePass() {
        return ((MixinRenderManagerAccessor) Minecraft.getMinecraft().getRenderManager())
                .celeritas$isRenderingOutlines();
    }

    @Unique
    private int celeritas$getEntityShaderId(Entity entity) {
        Object2IntFunction<NamespacedId> entityIds = WorldRenderingSettings.INSTANCE.getEntityIds();
        ResourceLocation location = EntityList.getKey(entity);
        if (location == null) {
            return this.celeritas$getUnknownEntityShaderId(entityIds);
        }

        NamespacedId id = new NamespacedId(location.getNamespace(), location.getPath());
        int shaderId = this.celeritas$getMappedEntityShaderId(entityIds, id);
        if (shaderId >= 0) {
            return shaderId;
        }

        NamespacedId modernAlias = this.celeritas$getModernEntityAlias(id);
        if (modernAlias != null) {
            shaderId = this.celeritas$getMappedEntityShaderId(entityIds, modernAlias);
            if (shaderId >= 0) {
                return shaderId;
            }
        }

        return this.celeritas$getUnknownEntityShaderId(entityIds);
    }

    @Unique
    private int celeritas$getMappedEntityShaderId(Object2IntFunction<NamespacedId> entityIds, NamespacedId id) {
        return entityIds != null && entityIds.containsKey(id) ? entityIds.getInt(id) : -1;
    }

    @Unique
    private int celeritas$getUnknownEntityShaderId(Object2IntFunction<NamespacedId> entityIds) {
        return this.celeritas$usesModernEntityMaterialRange(entityIds)
                ? celeritas$MODERN_ENTITY_MATERIAL_RANGE_END
                : 0;
    }

    @Unique
    private boolean celeritas$usesModernEntityMaterialRange(Object2IntFunction<NamespacedId> entityIds) {
        int chickenId = this.celeritas$getMappedEntityShaderId(entityIds, celeritas$CHICKEN_ENTITY_ID);
        return chickenId >= celeritas$MODERN_ENTITY_MATERIAL_RANGE_START
                && chickenId < celeritas$MODERN_ENTITY_MATERIAL_RANGE_END;
    }

    @Unique
    private NamespacedId celeritas$getModernEntityAlias(NamespacedId id) {
        if (!"minecraft".equals(id.getNamespace())) {
            return null;
        }

        return switch (id.getName()) {
            case "ender_crystal" -> new NamespacedId("minecraft", "end_crystal");
            case "villager_golem" -> new NamespacedId("minecraft", "iron_golem");
            case "xp_orb" -> new NamespacedId("minecraft", "experience_orb");
            case "commandblock_minecart" -> new NamespacedId("minecraft", "command_block_minecart");
            case "zombie_pigman" -> new NamespacedId("minecraft", "zombified_piglin");
            case "snowman" -> new NamespacedId("minecraft", "snow_golem");
            case "evocation_illager" -> new NamespacedId("minecraft", "evoker");
            case "vindication_illager" -> new NamespacedId("minecraft", "vindicator");
            case "illusion_illager" -> new NamespacedId("minecraft", "illusioner");
            case "eye_of_ender_signal" -> new NamespacedId("minecraft", "eye_of_ender");
            case "fireworks_rocket" -> new NamespacedId("minecraft", "firework_rocket");
            default -> null;
        };
    }
}
