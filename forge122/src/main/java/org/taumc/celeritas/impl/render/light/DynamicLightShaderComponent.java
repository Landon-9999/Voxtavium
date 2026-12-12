package org.taumc.celeritas.impl.render.light;

import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniform;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformBlock;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.taumc.celeritas.lwjgl.MemoryStack;

import java.nio.FloatBuffer;
import java.util.Collection;
import java.util.List;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class DynamicLightShaderComponent implements ChunkShaderComponent {
    private static final int LIGHT_BUFFER_BINDING = 1;
    private final GlUniformInt count;
    private final GlUniformFloat rangeSquared;
    private final GlUniformBlock block;
    private final LightUniform lights;
    private final Factory owner;
    private long uploadedVersion = Long.MIN_VALUE;

    private DynamicLightShaderComponent(ShaderBindingContext context, Factory owner) {
        this.owner = owner;
        this.count = context.bindUniformIfPresent("celeritas_DynamicLightCount", GlUniformInt::new);
        this.rangeSquared = this.count != null
                ? context.bindUniform("celeritas_DynamicLightRangeSquared", GlUniformFloat::new) : null;
        this.block = this.count != null && owner.uniformBuffers
                ? context.bindUniformBlock("celeritas_DynamicLightData", LIGHT_BUFFER_BINDING) : null;
        this.lights = this.count != null && !owner.uniformBuffers
                ? context.bindUniform("celeritas_DynamicLights[0]", LightUniform::new) : null;
    }

    @Override
    public void setup() {
        if (this.count == null) {
            return;
        }

        DynamicLightFrame frame = DynamicLighting.frame();
        long version = frame.getVersion();
        if (this.uploadedVersion != version) {
            this.count.setInt(frame.getLightCount());
            this.rangeSquared.setFloat(Math.nextUp((float) frame.getReceiverDistanceSquared()));
            if (this.lights != null) {
                try (MemoryStack stack = LWJGL.stackPush()) {
                    FloatBuffer data = stack.mallocFloat(frame.dataSize());
                    frame.writeTo(data);
                    this.lights.set(data.flip());
                }
            }
            this.uploadedVersion = version;
        }
        if (this.block != null) this.owner.bind(this.block, frame, version);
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

    public static final class Factory implements ChunkShaderComponent.Factory<DynamicLightShaderComponent> {
        private static final int LEGACY_LIGHT_LIMIT = 32;
        private static final int BUFFER_BYTES = DynamicLightFrame.maxVectors(DynamicLightFrame.MAX_LIGHTS) * 4 * Float.BYTES;
        private static final int RESERVED_VERTEX_UNIFORM_COMPONENTS = 384 * 4;
        private static final int REQUIRED_VERTEX_UNIFORM_COMPONENTS =
                BUFFER_BYTES / Float.BYTES + RESERVED_VERTEX_UNIFORM_COMPONENTS;
        private static final List<String> BUFFER_DEFINES = defines(DynamicLightFrame.MAX_LIGHTS, true);
        private static final List<String> DIRECT_DEFINES = defines(DynamicLightFrame.MAX_LIGHTS, false);
        private static final List<String> LEGACY_DEFINES = defines(LEGACY_LIGHT_LIMIT, false);
        private final boolean uniformBuffers;
        private final int lightLimit;
        private GlMutableBuffer buffer;
        private long uploadedVersion = Long.MIN_VALUE;
        private boolean stateCaptured;
        private int previousUniformBuffer;
        private int previousBinding;
        private long previousOffset;
        private long previousSize;

        public Factory(boolean supportsUniformBuffers, int vertexUniformComponents) {
            this.lightLimit = supportsUniformBuffers ? DynamicLightFrame.MAX_LIGHTS : LEGACY_LIGHT_LIMIT;
            this.uniformBuffers = supportsUniformBuffers
                    && vertexUniformComponents < REQUIRED_VERTEX_UNIFORM_COMPONENTS;
        }

        public int getLightLimit() {
            return this.lightLimit;
        }

        private static List<String> defines(int limit, boolean uniformBuffers) {
            return List.of(
                    "CELERITAS_DYNAMIC_LIGHT_VECTORS " + DynamicLightFrame.maxVectors(limit),
                    "CELERITAS_LIGHT_LEAF_SIZE " + DynamicLightFrame.LEAF_SIZE,
                    "CELERITAS_DYNAMIC_LIGHTS_UBO " + (uniformBuffers ? 1 : 0));
        }

        private void bind(GlUniformBlock block, DynamicLightFrame frame, long version) {
            this.previousUniformBuffer = GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
            this.previousBinding = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, LIGHT_BUFFER_BINDING);
            this.previousOffset = this.previousBinding == 0 ? 0
                    : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, LIGHT_BUFFER_BINDING);
            this.previousSize = this.previousBinding == 0 ? 0
                    : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, LIGHT_BUFFER_BINDING);
            this.stateCaptured = true;

            if (this.buffer == null) this.buffer = new GlMutableBuffer();
            block.bindBuffer(this.buffer);
            if (this.uploadedVersion == version) return;
            LWJGL.glBufferData(GL31C.GL_UNIFORM_BUFFER, BUFFER_BYTES, GL15C.GL_STREAM_DRAW);
            this.buffer.setSize(BUFFER_BYTES);
            try (MemoryStack stack = LWJGL.stackPush()) {
                FloatBuffer data = stack.mallocFloat(frame.dataSize());
                frame.writeTo(data);
                GL15C.glBufferSubData(GL31C.GL_UNIFORM_BUFFER, 0, data.flip());
            }
            this.uploadedVersion = version;
        }

        public void restoreState() {
            if (!this.stateCaptured) {
                return;
            }
            if (this.previousBinding != 0 && this.previousSize > 0) {
                GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, LIGHT_BUFFER_BINDING,
                        this.previousBinding, this.previousOffset, this.previousSize);
            } else {
                LWJGL.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, LIGHT_BUFFER_BINDING, this.previousBinding);
            }
            LWJGL.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, this.previousUniformBuffer);
            this.stateCaptured = false;
        }

        public void delete() {
            this.restoreState();
            if (this.buffer != null) {
                this.buffer.delete();
                this.buffer = null;
                this.uploadedVersion = Long.MIN_VALUE;
            }
        }

        @Override
        public DynamicLightShaderComponent create(ShaderBindingContext context) {
            return new DynamicLightShaderComponent(context, this);
        }

        @Override
        public Collection<String> getDefines() {
            if (this.uniformBuffers) {
                return BUFFER_DEFINES;
            }
            return this.lightLimit == LEGACY_LIGHT_LIMIT ? LEGACY_DEFINES : DIRECT_DEFINES;
        }
    }
}
