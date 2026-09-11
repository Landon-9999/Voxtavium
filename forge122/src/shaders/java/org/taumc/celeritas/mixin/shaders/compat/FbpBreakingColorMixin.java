package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.taumc.celeritas.CeleritasVintage;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.particles.FBPParticleManager", remap = false)
public abstract class FbpBreakingColorMixin {
    @ModifyArgs(method = {"addBlockDestroyEffects", "func_180533_a"},
            at = @At(value = "INVOKE",
                    target = "Ldev/redstudio/fbp/particles/FBPParticleDigging;<init>(Lnet/minecraft/world/World;DDDDDDFFFFLnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/EnumFacing;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"),
            require = 0)
    private void celeritas$matchFeetParticleBrightness(Args args) {
        if (CeleritasVintage.options().advanced.useShaderParticlePrograms
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline) {
            for (int channel = 8; channel <= 10; channel++) {
                args.set(channel, (float) args.get(channel) * 0.6f);
            }
        }
    }
}
