package org.taumc.celeritas.mixin.features.options;

import net.minecraft.client.entity.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.taumc.celeritas.CeleritasVintage;

@Mixin(AbstractClientPlayer.class)
public class MixinAbstractClientPlayer {
    @ModifyArg(method = "getFovModifier", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/ForgeHooksClient;getOffsetFOV(Lnet/minecraft/entity/player/EntityPlayer;F)F",
            remap = false), index = 1)
    private float celeritas$scaleFovEffects(float modifier) {
        return CeleritasVintage.options().quality.applyFovEffects(modifier);
    }
}
