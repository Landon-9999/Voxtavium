// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.vertices.VintageFastBlockEntityBuffer;
import net.minecraft.client.renderer.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shaders.FastBlockEntityIds;

import java.util.Comparator;

@Mixin(BufferBuilder.class)
public abstract class MixinBufferBuilder_FastBlockEntityIds implements VintageFastBlockEntityBuffer {
    @Shadow private int vertexCount;
    @Unique private FastBlockEntityIds celeritas$fastBlockEntityIds;

    @Override
    public FastBlockEntityIds celeritas$getFastBlockEntityIds() {
        if (this.celeritas$fastBlockEntityIds == null) {
            this.celeritas$fastBlockEntityIds = new FastBlockEntityIds();
        }
        return this.celeritas$fastBlockEntityIds;
    }

    @Inject(method = {"endVertex", "addVertexData", "putBulkData"}, at = @At("RETURN"))
    private void celeritas$captureFastIds(CallbackInfo ci) {
        if (this.celeritas$fastBlockEntityIds != null) {
            this.celeritas$fastBlockEntityIds.capture(this.vertexCount);
        }
    }

    @Inject(method = "reset", at = @At("HEAD"))
    private void celeritas$resetFastIds(CallbackInfo ci) {
        if (this.celeritas$fastBlockEntityIds != null) {
            this.celeritas$fastBlockEntityIds.reset();
        }
    }

    @Inject(method = "setVertexState", at = @At("HEAD"))
    private void celeritas$invalidateFastIds(CallbackInfo ci) {
        if (this.celeritas$fastBlockEntityIds != null) {
            this.celeritas$fastBlockEntityIds.invalidate();
        }
    }

    @WrapOperation(method = "sortVertexData", at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;sort([Ljava/lang/Object;Ljava/util/Comparator;)V", remap = false))
    private void celeritas$sortFastIds(Object[] order, Comparator<?> comparator, Operation<Void> original) {
        original.call(order, comparator);
        if (this.celeritas$fastBlockEntityIds != null) {
            this.celeritas$fastBlockEntityIds.sortQuads(order, this.vertexCount);
        }
    }
}
