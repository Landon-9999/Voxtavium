package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.*;
import org.embeddedt.embeddium.impl.render.chunk.shader.*;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public abstract class ShaderChunkRenderer implements ChunkRenderer {
    private static final Logger LOGGER = LogManager.getLogger(ShaderChunkRenderer.class);

    private final Map<ChunkShaderOptions, @Nullable GlProgram<ChunkShaderInterface>> programs = new Object2ObjectOpenHashMap<>();

    protected final RenderPassConfiguration<?> renderPassConfiguration;

    protected final RenderDevice device;

    protected GlProgram<ChunkShaderInterface> activeProgram;

    private final ShaderProfile shaderProfile;
    protected final boolean enableLegacyGLPatches;

    public ShaderChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration) {
        this.device = device;
        this.renderPassConfiguration = renderPassConfiguration;
        this.shaderProfile = ShaderProfile.current();
        this.enableLegacyGLPatches = this.shaderProfile != ShaderProfile.MODERN;
        if (this.enableLegacyGLPatches) {
            LOGGER.info("Using terrain shader profile {}", this.shaderProfile);
        }
    }

    protected @Nullable GlProgram<ChunkShaderInterface> compileProgram(ChunkShaderOptions options) {
        GlProgram<ChunkShaderInterface> program = this.programs.get(options);

        if (program == null && !this.programs.containsKey(options)) {
            try {
                program = this.createShader("blocks/block_layer_opaque", options);
            } catch(Exception e) {
                LOGGER.error("There was an error creating a chunk program. Terrain will not render until this is fixed.", e);
            }
            this.programs.put(options, program);
        }

        return program;
    }

    enum ShaderProfile {
        MODERN, GLSL_130, GLSL_120;

        private static final Pattern VERSION_DIRECTIVE = Pattern.compile("^#version.*$", Pattern.MULTILINE);
        private static final Pattern VERTEX_INPUT = Pattern.compile("^in ", Pattern.MULTILINE);
        private static final Pattern VARYING = Pattern.compile("^(flat )?(?:in|out) ", Pattern.MULTILINE);
        private static final String LEGACY_PREAMBLE = String.join("\n",
                "#version 120",
                "#extension GL_EXT_gpu_shader4 : require",
                "#define LEGACY",
                "#define uint unsigned int",
                "#define texture texture2D"
        );

        static ShaderProfile current() {
            if (LWJGL.isOpenGLVersionSupported(3, 2)) return MODERN;
            return LWJGL.isOpenGLVersionSupported(3, 0) ? GLSL_130 : GLSL_120;
        }

        String source(ShaderType type, String path, ShaderConstants constants) {
            String source = ShaderParser.parseShader(ShaderLoader.getShaderSource(path), ShaderLoader::getShaderSource, constants);
            if (this == MODERN) return source;
            if (this == GLSL_130) return VERSION_DIRECTIVE.matcher(source).replaceFirst("#version 130");

            source = VERSION_DIRECTIVE.matcher(source).replaceFirst(LEGACY_PREAMBLE);
            if (type == ShaderType.VERTEX) {
                source = VERTEX_INPUT.matcher(source).replaceAll("attribute ");
            } else if (type != ShaderType.FRAGMENT) {
                throw new IllegalStateException("Cannot load non-vertex/fragment shader on old GL");
            }
            return VARYING.matcher(source).replaceAll("$1varying ");
        }
    }

    private GlShader loadShader(ShaderType type, String path, ShaderConstants constants) {
        return new GlShader(type, path, this.shaderProfile.source(type, path, constants));
    }

    protected GlProgram<ChunkShaderInterface> createShader(String path, ChunkShaderOptions options) {
        ShaderConstants constants = options.constants();

        List<GlShader> loadedShaders = new ArrayList<>();

        loadedShaders.add(loadShader(ShaderType.VERTEX,
                "sodium:" + path + ".vsh", constants));

        loadedShaders.add(loadShader(ShaderType.FRAGMENT,
                "sodium:" + path + ".fsh", constants));

        try {
            var builder = GlProgram.builder("sodium:chunk_shader");
            loadedShaders.forEach(builder::attachShader);
            int i = 0;
            for (var attr : options.pass().vertexType().getVertexFormat().getAttributes()) {
                builder.bindAttribute(attr.getName(), i++);
            }
            if (this.shaderProfile != ShaderProfile.GLSL_120) {
                builder.bindFragmentData("fragColor", ChunkShaderBindingPoints.FRAG_COLOR);
            }
            return builder.link((shader) -> new DefaultChunkShaderInterface(shader, options));
        } finally {
            loadedShaders.forEach(GlShader::delete);
        }
    }

    protected List<ChunkShaderComponent.Factory<?>> getShaderComponents() {
        var componentFactories = new ArrayList<ChunkShaderComponent.Factory<?>>(4);
        componentFactories.add(ChunkShaderFogComponent.FOG_SERVICE.getFogMode());
        return componentFactories;
    }

    protected void begin(TerrainRenderPass pass) {
        pass.startDrawing();

        ChunkShaderOptions options = new ChunkShaderOptions(getShaderComponents(), pass);

        this.activeProgram = this.compileProgram(options);

        if (this.activeProgram != null) {
            this.activeProgram.bind();
            this.activeProgram.getInterface()
                    .setupState(pass);
        }
    }

    protected void end(TerrainRenderPass pass) {
        if (this.activeProgram != null) {
            this.activeProgram.getInterface().restoreState();
            this.activeProgram.unbind();
            this.activeProgram = null;
        }


        pass.endDrawing();
    }

    @Override
    public void delete(CommandList commandList) {
        this.programs.values().stream().filter(Objects::nonNull)
                .forEach(GlProgram::delete);
    }

    @Override
    public RenderPassConfiguration<?> getRenderPassConfiguration() {
        return this.renderPassConfiguration;
    }
}
