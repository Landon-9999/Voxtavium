package org.taumc.celeritas.mixin.core.particle;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.particle.ParticleDigging;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.compat.fbp.FbpBlockTextures;
import org.taumc.celeritas.impl.compat.fbp.FbpEmissiveBatch;
import org.taumc.celeritas.impl.compat.fbp.FbpFragment;
import org.taumc.celeritas.impl.extensions.SpriteExtension;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.particles.FBPParticleDigging", remap = false)
public abstract class FbpDiggingTexturesMixin extends ParticleDigging implements FbpFragment {
    @Shadow @Final private IBlockState blockState;
    @Shadow @Final private EnumFacing facing;

    protected FbpDiggingTexturesMixin(World world, IBlockState state) {
        super(world, 0, 0, 0, 0, 0, 0, state);
    }

    @Inject(method = "setBlockPos(Lnet/minecraft/util/math/BlockPos;)Ldev/redstudio/fbp/particles/FBPParticleDigging;",
            at = @At("RETURN"), require = 0)
    private void celeritas$selectDiggingFragment(BlockPos pos, CallbackInfoReturnable<?> cir) {
        this.celeritas$selectFragment(pos);
    }

    @Override
    public void celeritas$selectFragment(BlockPos pos) {
        if (!(this.world instanceof FbpBlockTextures.Owner owner) || this.particleTexture == null) return;
        EnumFacing face = this.facing;
        if (face == null) {
            face = EnumFacing.getFacingFromVector((float) (this.posX - pos.getX() - 0.5),
                    (float) (this.posY - pos.getY() - 0.5), (float) (this.posZ - pos.getZ() - 0.5));
        }
        this.particleTexture = owner.celeritas$fbpTextures().fragment(this.world, pos, this.blockState, face,
                this.particleTexture, this.particleTextureJitterX, this.particleTextureJitterY);
    }

    @ModifyReturnValue(method = {"getBrightnessForRender", "func_189214_a"}, at = @At("RETURN"), require = 0)
    private int celeritas$emissiveLight(int light) {
        return FbpEmissiveBatch.emitting ? 0xf000f0 : light;
    }

    @Inject(method = {"renderParticle", "func_180434_a"}, at = @At("RETURN"), require = 0)
    private void celeritas$renderEmissive(BufferBuilder buffer, Entity entity, float partialTicks, float rotationX,
            float rotationXZ, float rotationZ, float rotationYZ, float rotationXY, CallbackInfo ci) {
        if (FbpEmissiveBatch.emitting || this.particleTexture == null) return;
        var base = this.particleTexture;
        var overlay = ((SpriteExtension) base).celeritas$getEmissiveOverlay();
        if (overlay == null || CeleritasShadersApi.getInstance().isShaderPackInUse()) return;
        float red = this.particleRed, green = this.particleGreen, blue = this.particleBlue;
        FbpEmissiveBatch.emitting = true;
        this.particleTexture = overlay.sprite();
        this.particleRed = this.particleGreen = this.particleBlue = 1;
        try {
            this.renderParticle(buffer, entity, partialTicks, rotationX, rotationXZ, rotationZ, rotationYZ, rotationXY);
        } finally {
            this.particleTexture = base;
            this.particleRed = red;
            this.particleGreen = green;
            this.particleBlue = blue;
            FbpEmissiveBatch.emitting = false;
        }
    }
}
