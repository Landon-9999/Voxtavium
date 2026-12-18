package org.taumc.celeritas.mixin.core.particle;

import net.minecraft.client.particle.Particle;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.taumc.celeritas.impl.compat.fbp.FbpFragment;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.particles.FBPParticleBlock", remap = false)
public abstract class FbpPlacementDebrisMixin {
    @Shadow public BlockPos blockPos;

    @ModifyArg(method = "spawnParticles", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/particle/ParticleManager;addEffect(Lnet/minecraft/client/particle/Particle;)V",
            remap = true), require = 0)
    private Particle celeritas$selectPlacementFragment(Particle particle) {
        if (particle instanceof FbpFragment fragment) fragment.celeritas$selectFragment(this.blockPos);
        return particle;
    }
}
