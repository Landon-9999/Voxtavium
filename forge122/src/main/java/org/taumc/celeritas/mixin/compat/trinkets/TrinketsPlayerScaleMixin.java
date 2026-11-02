package org.taumc.celeritas.mixin.compat.trinkets;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.trinkets.TrinketsPlayerRenderCompat;

@Pseudo
@Mixin(targets = "xzeroair.trinkets.client.races.RaceDefaultRenderer", remap = false)
public abstract class TrinketsPlayerScaleMixin {
    @ModifyExpressionValue(method = "doRenderPlayerPre", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;currentScreen:Lnet/minecraft/client/gui/GuiScreen;",
            remap = true), remap = false)
    private GuiScreen celeritas$preserveWorldPlayerScale(GuiScreen screen) {
        return TrinketsPlayerRenderCompat.screenForPlayerRender(screen);
    }
}
