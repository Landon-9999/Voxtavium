package org.taumc.celeritas.mixin.core.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.particle.Particle;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import java.nio.FloatBuffer;
import java.util.BitSet;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.fbp.VanillaPlacementHandoff;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.compat.fbp.FbpBlockTextures;
import org.taumc.celeritas.impl.compat.fbp.PlacementBlockAccess;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.particles.FBPParticleBlock", remap = false)
public abstract class FbpPlacementLightingMixin extends Particle implements VanillaPlacementHandoff.RetainedPlacement,
        FbpBlockTextures.LayeredPlacement {
    @Shadow private IBlockState blockState;
    @Shadow public BlockPos blockPos;
    @Shadow public abstract void killParticle();
    @Unique private VanillaPlacementHandoff celeritas$handoff;
    @Unique private FloatBuffer celeritas$finalModelView;
    @Unique private BitSet celeritas$oppositePassQuads;

    protected FbpPlacementLightingMixin(World world) {
        super(world, 0, 0, 0);
    }

    @Override
    public boolean celeritas$hasVanillaHandoff() {
        return this.celeritas$handoff != null;
    }

    @Override
    public BitSet celeritas$oppositePassQuads() {
        return this.celeritas$oppositePassQuads;
    }

    @Inject(method = {"renderParticle", "func_180434_a"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void celeritas$retainFinalModel(BufferBuilder buffer, Entity entity, float partialTicks,
            float rotationX, float rotationXZ, float rotationZ, float rotationYZ, float rotationXY, CallbackInfo ci) {
        if (!celeritas$usePlacementLighting()) {
            this.celeritas$handoff = null;
            return;
        }
        if (this.celeritas$handoff != null) {
            if (this.celeritas$handoff.finished()) {
                this.celeritas$handoff = null;
                this.killParticle();
            } else {
                this.celeritas$handoff.render(buffer);
            }
            ci.cancel();
        } else if (this.canCollide) {
            if (this.celeritas$finalModelView == null) this.celeritas$finalModelView = BufferUtils.createFloatBuffer(16);
            VanillaPlacementHandoff.captureModelView(this.celeritas$finalModelView);
        }
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;I)Z",
                    remap = true), remap = false, require = 0)
    private boolean celeritas$trackRestore(WorldClient world, BlockPos pos, IBlockState state, int flags,
            Operation<Boolean> original) {
        VanillaPlacementHandoff pending = celeritas$usePlacementLighting() && state == this.blockState
                ? new VanillaPlacementHandoff(world, pos, state) : null;
        boolean changed = original.call(world, pos, state, flags);
        if (changed && pending != null) this.celeritas$handoff = pending;
        return changed;
    }

    @Inject(method = {"renderParticle", "func_180434_a"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/BufferBuilder;setTranslation(DDD)V",
            ordinal = 1, remap = true), remap = false, require = 0)
    private void celeritas$applyPlacementTextures(BufferBuilder buffer, Entity entity, float partialTicks,
            float rotationX, float rotationXZ, float rotationZ, float rotationYZ, float rotationXY, CallbackInfo ci) {
        this.celeritas$oppositePassQuads = FbpBlockTextures.placement(this.world, this.blockPos, this.blockState, buffer);
    }

    @Unique
    private static boolean celeritas$usePlacementLighting() {
        return CeleritasVintage.options().advanced.useFbpPlacementLighting
                && !CeleritasShadersApi.getInstance().isShaderPackInUse();
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/BlockModelRenderer;renderModelSmooth(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/renderer/block/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/client/renderer/BufferBuilder;ZJ)Z",
                    remap = true), remap = false, require = 0)
    private boolean celeritas$selectPlacementLighting(BlockModelRenderer renderer, IBlockAccess world,
            IBakedModel model, IBlockState state, BlockPos pos, BufferBuilder buffer, boolean checkSides,
            long seed, Operation<Boolean> original) {
        if (celeritas$usePlacementLighting()) {
            if (this.celeritas$handoff != null && this.celeritas$finalModelView != null) {
                VanillaPlacementHandoff.restoreModelView(this.celeritas$finalModelView);
                buffer.setTranslation(-Particle.interpPosX, -Particle.interpPosY, -Particle.interpPosZ);
            }
            return renderer.renderModel(new PlacementBlockAccess(world, pos, state), model, state, pos, buffer, checkSides, seed);
        }
        return original.call(renderer, world, model, state, pos, buffer, checkSides, seed);
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()V",
                    ordinal = 1, remap = true), remap = false, require = 0)
    private void celeritas$interpolatePlacementLighting(Tessellator tessellator, Operation<Void> original) {
        if (!celeritas$usePlacementLighting()) {
            original.call(tessellator);
            return;
        }
        int shadeModel = GL11.glGetInteger(GL11.GL_SHADE_MODEL);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        if (this.celeritas$handoff != null) GlStateManager.depthMask(true);
        try {
            original.call(tessellator);
        } finally {
            GlStateManager.shadeModel(shadeModel);
            GlStateManager.depthMask(depthMask);
        }
    }
}
