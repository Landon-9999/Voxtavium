package org.taumc.celeritas.mixin.core.render;

import net.minecraft.util.EnumFacing;
import net.minecraftforge.client.model.pipeline.ForgeBlockModelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ForgeBlockModelRenderer.class, remap = false)
public abstract class ForgeBlockModelRendererMixin {
    @Unique
    private static final EnumFacing[] CELERITAS$FACINGS = EnumFacing.values();

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/EnumFacing;values()[Lnet/minecraft/util/EnumFacing;",
                    remap = true
            ),
            remap = false
    )
    private static EnumFacing[] celeritas$reuseFacings() {
        return CELERITAS$FACINGS;
    }
}
