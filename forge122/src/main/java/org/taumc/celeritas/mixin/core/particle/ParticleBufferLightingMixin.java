package org.taumc.celeritas.mixin.core.particle;

import java.nio.ByteBuffer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.particle.ParticleLightCache;

@Mixin(BufferBuilder.class)
public class ParticleBufferLightingMixin {
    @Shadow private ByteBuffer byteBuffer;
    @Shadow private int vertexCount;
    @Shadow private VertexFormat vertexFormat;

    @Inject(method = "endVertex", at = @At("RETURN"))
    private void celeritas$lightParticleVertex(CallbackInfo ci) {
        this.celeritas$lightParticleVertices(this.vertexCount - 1);
    }

    @Inject(method = "addVertexData", at = @At("RETURN"))
    private void celeritas$lightParticleData(int[] data, CallbackInfo ci) {
        if (ParticleLightCache.getDynamicLight() != 0) {
            this.celeritas$lightParticleVertices(this.vertexCount - data.length / this.vertexFormat.getIntegerSize());
        }
    }

    @Inject(method = "putBulkData", at = @At("RETURN"), remap = false)
    private void celeritas$lightParticleBulkData(ByteBuffer data, CallbackInfo ci) {
        if (ParticleLightCache.getDynamicLight() != 0) {
            this.celeritas$lightParticleVertices(this.vertexCount - data.limit() / this.vertexFormat.getSize());
        }
    }

    @Inject(method = "putBrightness4", at = @At("RETURN"))
    private void celeritas$lightParticleQuad(int light0, int light1, int light2, int light3, CallbackInfo ci) {
        this.celeritas$lightParticleVertices(this.vertexCount - 4);
    }

    @Unique
    private void celeritas$lightParticleVertices(int firstVertex) {
        int dynamicLight = ParticleLightCache.getDynamicLight();
        if (dynamicLight == 0 || !this.vertexFormat.hasUvOffset(1)) {
            return;
        }
        int offset = this.vertexFormat.getUvOffsetById(1);
        for (int i = 0; i < this.vertexFormat.getElementCount(); i++) {
            if (this.vertexFormat.getOffset(i) != offset) {
                continue;
            }
            VertexFormatElement element = this.vertexFormat.getElement(i);
            if (element.getType() != VertexFormatElement.EnumType.SHORT || element.getElementCount() != 2) {
                return;
            }
            int stride = this.vertexFormat.getSize();
            for (int vertex = firstVertex; vertex < this.vertexCount; vertex++) {
                int index = vertex * stride + offset;
                if ((this.byteBuffer.getShort(index) & 0xFFFF) < dynamicLight) {
                    this.byteBuffer.putShort(index, (short) dynamicLight);
                }
            }
            return;
        }
    }
}
