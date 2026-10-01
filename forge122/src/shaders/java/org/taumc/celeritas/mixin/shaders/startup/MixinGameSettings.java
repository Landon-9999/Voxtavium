package org.taumc.celeritas.mixin.shaders.startup;

import net.irisshaders.iris.IrisCommon;
import net.minecraft.client.settings.GameSettings;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameSettings.class)
public class MixinGameSettings {
    @Unique
    private static boolean celeritas$shadersInitialized;

    /** Voxtavium-authored mipmap default (LGPL-3.0-only). */
    @Redirect(method = {"<init>()V", "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V"}, at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/settings/GameSettings;mipmapLevels:I", opcode = Opcodes.PUTFIELD))
    private void celeritas$defaultMipmaps(GameSettings settings, int vanillaDefault) {
        // Only constructor initialization changes; loadOptions retains the user's saved value.
        settings.mipmapLevels = 0;
    }

    @Inject(method = "loadOptions", at = @At("HEAD"))
    private void celeritas$initializeShaders(CallbackInfo ci) {
        if (celeritas$shadersInitialized) {
            return;
        }

        celeritas$shadersInitialized = true;
        IrisCommon.onEarlyInitialize();
    }
}
