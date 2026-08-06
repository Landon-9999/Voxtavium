package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.util.NativeBufferWriter;

import java.nio.IntBuffer;

@Mixin(BufferBuilder.class)
public abstract class BufferBuilderColorMixin {
    @Redirect(
            method = "putColorRGBA(IIII)V",
            at = @At(value = "INVOKE", target = "Ljava/nio/IntBuffer;put(II)Ljava/nio/IntBuffer;")
    )
    private IntBuffer celeritas$writePackedColor(IntBuffer buffer, int index, int color) {
        return celeritas$writeColor(buffer, index, color);
    }

    @Redirect(
            method = "putColorRGBA(IIIII)V",
            at = @At(value = "INVOKE", target = "Ljava/nio/IntBuffer;put(II)Ljava/nio/IntBuffer;"),
            remap = false
    )
    private IntBuffer celeritas$writePackedColorWithAlpha(IntBuffer buffer, int index, int color) {
        return celeritas$writeColor(buffer, index, color);
    }

    @Unique
    private IntBuffer celeritas$writeColor(IntBuffer buffer, int index, int color) {
        if (CeleritasVintage.options().performance.useDirectQuadColorWrites
                && NativeBufferWriter.tryPutInt(buffer, index, color)) {
            return buffer;
        }

        return buffer.put(index, color);
    }
}
