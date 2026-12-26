package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.RegionRenderCacheBuilder;
import net.minecraft.util.BlockRenderLayer;
import org.apache.logging.log4j.LogManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashSet;
import java.util.Set;

@Mixin(RegionRenderCacheBuilder.class)
public abstract class RegionRenderCacheBuilderMixin {
    @Shadow @Final private BufferBuilder[] worldRenderers;
    @Unique private static final Set<StackTraceElement> celeritas$warnedCallers = new HashSet<>();
    @Unique private static long celeritas$totalAllocatedBytes;

    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/client/renderer/BufferBuilder"), require = 4, allow = 4)
    private BufferBuilder celeritas$deferBufferAllocation(int bufferSize, Operation<BufferBuilder> original) {
        return null;
    }

    @ModifyReturnValue(method = "getWorldRendererByLayer", at = @At("RETURN"))
    private BufferBuilder celeritas$getLayerBuffer(BufferBuilder builder, @Local(argsOnly = true) BlockRenderLayer layer) {
        return builder != null ? builder : this.celeritas$allocateBuffer(layer.ordinal());
    }

    @ModifyReturnValue(method = "getWorldRendererByLayerId", at = @At("RETURN"))
    private BufferBuilder celeritas$getLayerBufferById(BufferBuilder builder, @Local(argsOnly = true) int layer) {
        return builder != null ? builder : this.celeritas$allocateBuffer(layer);
    }

    @Unique
    private BufferBuilder celeritas$allocateBuffer(int layer) {
        int bufferSize;
        if (layer == BlockRenderLayer.SOLID.ordinal()) {
            bufferSize = 2097152;
        } else if (layer == BlockRenderLayer.TRANSLUCENT.ordinal()) {
            bufferSize = 262144;
        } else {
            bufferSize = 131072;
        }

        BufferBuilder builder = new BufferBuilder(bufferSize);
        this.worldRenderers[layer] = builder;
        celeritas$recordAllocation(layer, builder.getByteBuffer().capacity());
        return builder;
    }

    @Unique
    private static void celeritas$recordAllocation(int layer, int bytes) {
        Throwable trace = new Throwable("Vanilla chunk buffer allocation");
        for (StackTraceElement caller : trace.getStackTrace()) {
            if (caller.getClassName().equals(RegionRenderCacheBuilder.class.getName())) continue;

            long total;
            synchronized (celeritas$warnedCallers) {
                celeritas$totalAllocatedBytes += bytes;
                if (!celeritas$warnedCallers.add(caller)) return;
                total = celeritas$totalAllocatedBytes;
            }

            LogManager.getLogger("Voxtavium").warn(
                    "Vanilla chunk buffer allocated for {} by {}: {} KiB ({} KiB allocated this session). Further warnings from this call site are suppressed.",
                    BlockRenderLayer.values()[layer].name(), caller, bytes / 1024, total / 1024, trace);
            return;
        }
    }
}
