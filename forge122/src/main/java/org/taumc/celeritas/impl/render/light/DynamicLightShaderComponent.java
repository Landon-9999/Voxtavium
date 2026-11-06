package org.taumc.celeritas.impl.render.light;

import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniform;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.taumc.celeritas.lwjgl.MemoryStack;

import java.nio.FloatBuffer;
import java.util.Collection;
import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class DynamicLightShaderComponent implements ChunkShaderComponent {
    private final GlUniformInt count;
    private final LightUniform lights;

    private DynamicLightShaderComponent(ShaderBindingContext context) {
        this.count = context.bindUniformIfPresent("celeritas_DynamicLightCount", GlUniformInt::new);
        this.lights = context.bindUniformIfPresent("celeritas_DynamicLights[0]", LightUniform::new);
    }

    @Override
    public void setup() {
        if (this.count == null || this.lights == null) {
            return;
        }

        DynamicLightFrame frame = DynamicLighting.frame();
        int lightCount = DynamicLighting.isEnabled() ? frame.getLightCount() : 0;
        this.count.setInt(lightCount);
        if (lightCount == 0) {
            return;
        }

        try (MemoryStack stack = LWJGL.stackPush()) {
            FloatBuffer data = stack.mallocFloat(lightCount * 4);
            frame.writeTo(data);
            data.flip();
            this.lights.set(data);
        }
    }

    private static final class LightUniform extends GlUniform<FloatBuffer> {
        private LightUniform(int index) {
            super(index);
        }

        @Override
        public void set(FloatBuffer value) {
            LWJGL.glUniform4fv(this.index, value);
        }
    }

    public enum Factory implements ChunkShaderComponent.Factory<DynamicLightShaderComponent> {
        INSTANCE;

        private static final List<String> DEFINES = List.of(
                "CELERITAS_DYNAMIC_LIGHTS " + DynamicLightFrame.MAX_LIGHTS,
                "CELERITAS_DYNAMIC_LIGHT_RADIUS " + DynamicLightFrame.LIGHT_RADIUS,
                "CELERITAS_DYNAMIC_LIGHT_RANGE " + (DynamicLightFrame.MAX_DISTANCE + DynamicLightFrame.LIGHT_RADIUS));

        @Override
        public DynamicLightShaderComponent create(ShaderBindingContext context) {
            return new DynamicLightShaderComponent(context);
        }

        @Override
        public Collection<String> getDefines() {
            return DEFINES;
        }
    }
}
