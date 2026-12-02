package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloatArray;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.joml.Matrix4fc;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public interface ChunkShaderInterface {
    void setupState(TerrainRenderPass pass);
    default void restoreState() {}
    GlPrimitiveType getPrimitiveType();
    void setProjectionMatrix(Matrix4fc matrix);
    void setModelViewMatrix(Matrix4fc matrix);
    void setRegionOffset(float x, float y, float z);
    void setTextureSlot(ChunkShaderTextureSlot slot, int val);

    default GlUniformFloatArray getUniformChunkAges() {
        return null;
    }

    default void setSectionAges(long timestamp, long[] loadTimes) {
        var uniform = getUniformChunkAges();
        if (uniform == null) return;
        try (var stack = LWJGL.stackPush()) {
            var ages = stack.mallocFloat(loadTimes.length);
            for (int i = 0; i < loadTimes.length; i++) {
                ages.put(i, (timestamp - loadTimes[i]) / 1_000_000L);
            }
            uniform.set(ages);
        }
    }
}
