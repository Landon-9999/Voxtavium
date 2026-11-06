package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;

@Mixin(EntityRenderer.class)
public abstract class HandDynamicLightMixin {
    @Shadow @Final private Minecraft mc;

    @WrapOperation(method = "renderHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/ForgeHooksClient;renderFirstPersonHand(Lnet/minecraft/client/renderer/RenderGlobal;FI)Z",
            remap = false))
    private boolean celeritas$lightCustomFirstPerson(RenderGlobal renderer, float partialTicks, int pass,
            Operation<Boolean> original) {
        int previous = EntityDynamicLighting.begin(this.mc.player, partialTicks);
        try {
            EntityDynamicLighting.applyLightmap();
            return original.call(renderer, partialTicks, pass);
        } finally {
            EntityDynamicLighting.end(previous);
        }
    }

    @WrapOperation(method = "renderHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemInFirstPerson(F)V"))
    private void celeritas$lightFirstPerson(ItemRenderer renderer, float partialTicks, Operation<Void> original) {
        int previous = EntityDynamicLighting.begin(this.mc.player, partialTicks);
        try {
            original.call(renderer, partialTicks);
        } finally {
            EntityDynamicLighting.end(previous);
        }
    }
}
