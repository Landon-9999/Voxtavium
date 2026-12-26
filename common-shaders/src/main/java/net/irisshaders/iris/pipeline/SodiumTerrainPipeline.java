package net.irisshaders.iris.pipeline;

import com.google.common.collect.ImmutableSet;
import com.google.common.primitives.Ints;
import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import org.lwjgl.opengl.GL30C;
import lombok.Getter;
import lombok.experimental.Accessors;
import net.irisshaders.iris.compat.sodium.impl.shader_overrides.IrisTerrainPass;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.gl.blending.BufferBlendOverride;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.gl.program.ProgramImages;
import net.irisshaders.iris.gl.program.ProgramSamplers;
import net.irisshaders.iris.gl.program.ProgramUniforms;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.pipeline.foss_transform.TransformPatcherBridge;
import net.irisshaders.iris.pipeline.transform.ShaderPrinter;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.builtin.BuiltinReplacementUniforms;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;
import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService.MINECRAFT_SHIM;

public class SodiumTerrainPipeline {
    private static final Pattern SECONDARY_SHADOW_DEPTH = Pattern.compile("\\bshadowtex1(?:HW)?\\b");
    private static final Pattern LEGACY_SHADOW = Pattern.compile("\\bshadow\\b");
	private final WorldRenderingPipeline parent;
	private final CustomUniforms customUniforms;
	private final IntFunction<ProgramSamplers> createTerrainSamplers;
	private final IntFunction<ProgramSamplers> createShadowSamplers;
	private final IntFunction<ProgramImages> createTerrainImages;
	private final IntFunction<ProgramImages> createShadowImages;

    @Getter
    @Accessors(fluent = true)
    public static final class PassInfo {
        private final Map<ShaderType, Optional<String>> sources = new EnumMap<>(ShaderType.class);
        private GlFramebuffer framebuffer;
        private BlendModeOverride blendModeOverride;
        private List<BufferBlendOverride> bufferOverrides;
        private Optional<AlphaTest> alphaTest;

        private PassInfo() {
            for (var shaderType : ShaderType.values()) {
                sources.put(shaderType, Optional.empty());
            }
        }
    }

    private final Map<IrisTerrainPass, PassInfo> passInfoMap;
    private final Map<IrisTerrainPass, Optional<ProgramSource>> gbufferProgramSource;
    private final ShadowRenderTargets shadowTargets;
    private final Int2ObjectArrayMap<GlFramebuffer> solidShadowFramebuffers = new Int2ObjectArrayMap<>();

	ProgramSet programSet;

	public SodiumTerrainPipeline(WorldRenderingPipeline parent, ProgramSet programSet, IntFunction<ProgramSamplers> createTerrainSamplers,
								 IntFunction<ProgramSamplers> createShadowSamplers, IntFunction<ProgramImages> createTerrainImages, IntFunction<ProgramImages> createShadowImages,
								 RenderTargets targets,
								 ImmutableSet<Integer> flippedAfterPrepare,
								 ImmutableSet<Integer> flippedAfterTranslucent, ShadowRenderTargets shadowTargets,
								 CustomUniforms customUniforms) {
		this.parent = Objects.requireNonNull(parent);
		this.customUniforms = customUniforms;
        this.shadowTargets = shadowTargets;

        this.gbufferProgramSource = new EnumMap<>(IrisTerrainPass.class);
        gbufferProgramSource.put(IrisTerrainPass.GBUFFER_SOLID, first(programSet.getGbuffersTerrainSolid(), programSet.getGbuffersTerrain(), programSet.getGbuffersTexturedLit(), programSet.getGbuffersTextured(), programSet.getGbuffersBasic()));
        gbufferProgramSource.put(IrisTerrainPass.GBUFFER_CUTOUT, first(programSet.getGbuffersTerrainCutout(), programSet.getGbuffersTerrain(), programSet.getGbuffersTexturedLit(), programSet.getGbuffersTextured(), programSet.getGbuffersBasic()));
        gbufferProgramSource.put(IrisTerrainPass.GBUFFER_TRANSLUCENT, first(programSet.getGbuffersWater(), gbufferProgramSource.get(IrisTerrainPass.GBUFFER_CUTOUT)));
        gbufferProgramSource.put(IrisTerrainPass.SHADOW, first(programSet.get(ProgramId.ShadowSolid), programSet.getShadow()));
        gbufferProgramSource.put(IrisTerrainPass.SHADOW_CUTOUT, first(programSet.get(ProgramId.ShadowCutout), programSet.getShadow()));
        gbufferProgramSource.put(IrisTerrainPass.SHADOW_TRANSLUCENT, first(programSet.get(ProgramId.ShadowWater), programSet.getShadow()));

        if (shadowTargets != null && !shadowTargets.isPreTranslucentDepthUsed()) {
            for (var program : gbufferProgramSource.values()) {
                if (program.isPresent() && maySamplePreTranslucentShadowDepth(program.get().getSourcesMap().values())) {
                    shadowTargets.setPreTranslucentDepthUsed();
                    break;
                }
            }
        }

		this.programSet = programSet;
        this.passInfoMap = new EnumMap<>(IrisTerrainPass.class);

        for (var pass : IrisTerrainPass.values()) {
            var passInfo = new PassInfo();
            this.passInfoMap.put(pass, passInfo);

            if (pass.isShadow()) {
                if (shadowTargets != null) {
                    var source = pass == IrisTerrainPass.SHADOW_CUTOUT ? programSet.getShadow() : gbufferProgramSource.get(pass);
                    int[] buffers = pass == IrisTerrainPass.SHADOW ? new int[0]
                            : source.filter(s -> !s.getDirectives().hasUnknownDrawBuffers())
                                    .map(s -> s.getDirectives().getDrawBuffers()).orElseGet(() -> new int[]{0, 1});
                    passInfo.framebuffer = shadowTargets.createShadowFramebuffer(ImmutableSet.of(), buffers);
                }
            } else {
                var programSource = gbufferProgramSource.get(pass);

                if (programSource != null) {
                    // embeddedt - buffers to use, I think?
                    ImmutableSet<Integer> flipped = pass == IrisTerrainPass.GBUFFER_TRANSLUCENT ? flippedAfterTranslucent : flippedAfterPrepare;
                    programSource.ifPresentOrElse(
                            sources -> passInfo.framebuffer = targets.createGbufferFramebuffer(flipped, sources.getDirectives().getDrawBuffers()),
                            () -> passInfo.framebuffer = targets.createGbufferFramebuffer(flipped, new int[] {0}));
                }
            }
        }

		this.createTerrainSamplers = createTerrainSamplers;
		this.createShadowSamplers = createShadowSamplers;
		this.createTerrainImages = createTerrainImages;
		this.createShadowImages = createShadowImages;
	}

    static boolean maySamplePreTranslucentShadowDepth(Collection<String> stages) {
        boolean waterShadow = false;
        for (String source : stages) {
            if (source.contains("shadowtex1") && SECONDARY_SHADOW_DEPTH.matcher(source).find()) {
                return true;
            }
            waterShadow |= source.contains("watershadow");
        }
        if (waterShadow) {
            for (String source : stages) {
                if (LEGACY_SHADOW.matcher(source).find()) {
                    return true;
                }
            }
        }
        return false;
    }

	@SafeVarargs
	private static <T> Optional<T> first(Optional<T>... candidates) {
		for (Optional<T> candidate : candidates) {
			if (candidate.isPresent()) {
				return candidate;
			}
		}

		return Optional.empty();
	}

    private record PendingPass(String name, CompletableFuture<Map<ShaderType, String>> transformed) {}

	public void patchShaders(RenderPassConfiguration<?> configuration) {
		patchShaders(configuration, AlphaTests.ONE_TENTH_ALPHA);
	}

	public void patchShaders(RenderPassConfiguration<?> configuration, AlphaTest cutoutAlpha) {
		ShaderAttributeInputs inputs = new ShaderAttributeInputs(true, true, false, true, true);
        var textureMap = parent.getTextureMap();
        Map<IrisTerrainPass, PendingPass> transforms = new EnumMap<>(IrisTerrainPass.class);

        for (var pass : IrisTerrainPass.values()) {
            var passInfo = passInfoMap.get(pass);
            var programId = switch (pass) {
                case GBUFFER_TRANSLUCENT -> ProgramId.Water;
                case SHADOW -> ProgramId.ShadowSolid;
                case SHADOW_CUTOUT -> ProgramId.ShadowCutout;
                case SHADOW_TRANSLUCENT -> ProgramId.ShadowWater;
                default -> ProgramId.Terrain;
            };
            var programSource = gbufferProgramSource.get(pass);
            if (programSource == null) {
                IRIS_LOGGER.warn("Missing program source for pass {}", pass.name());
                continue;
            }
            programSource.ifPresentOrElse(sources -> {
                passInfo.blendModeOverride = sources.getDirectives().getBlendModeOverride().orElse(programId.getBlendModeOverride());
                passInfo.bufferOverrides = new ArrayList<>();
                sources.getDirectives().getBufferBlendOverrides().forEach(information -> {
                    int index = Ints.indexOf(sources.getDirectives().getDrawBuffers(), information.index());
                    if (index > -1) {
                        passInfo.bufferOverrides.add(new BufferBlendOverride(index, information.blendMode()));
                    }
                });

                AlphaTest defaultPassAlpha = switch (pass) {
                    case SHADOW_CUTOUT, GBUFFER_CUTOUT -> cutoutAlpha;
                    case SHADOW_TRANSLUCENT -> AlphaTests.ONE_TENTH_ALPHA;
                    default -> AlphaTest.ALWAYS;
                };

                passInfo.alphaTest = sources.getDirectives().getAlphaTestOverride().or(() -> Optional.of(defaultPassAlpha));

                AlphaTest alphaTest = passInfo.alphaTest.orElseThrow();
                var terrainPass = pass.toTerrainPass(configuration);
                transforms.put(pass, new PendingPass(sources.getName(), CompletableFuture.supplyAsync(
                        () -> TransformPatcherBridge.patchSodium(sources.getName(), sources.getSourcesMap(),
                                alphaTest, inputs, textureMap, terrainPass), TransformPatcherBridge.EXECUTOR)));

            }, () -> {
                passInfo.blendModeOverride = null;
                passInfo.bufferOverrides = Collections.emptyList();
                if (!pass.isShadow()) {
                    throw new UnsupportedOperationException("Fallback vertex/fragment shaders are no longer implemented, but are needed by pass " + pass.name());
                }
            });
        }

        transforms.forEach((pass, pending) -> {
            Map<ShaderType, String> transformed = PendingPrograms.await(pending.transformed());
            var passInfo = passInfoMap.get(pass);
            for (var type : ShaderType.values()) {
                passInfo.sources.put(type, Optional.ofNullable(transformed.get(type)));
            }
            ShaderPrinter.printProgram(pending.name() + "_sodium_" + pass.getName()).addSources(transformed).print();
        });
	}

	public ProgramUniforms.Builder initUniforms(int programId) {
		ProgramUniforms.Builder uniforms = ProgramUniforms.builder("<sodium shaders>", programId);

		CommonUniforms.addCommonUniforms(uniforms, this.programSet.getPack().getIdMap(), this.programSet.getPackDirectives(),
				this.parent.getFrameUpdateNotifier(), FogMode.PER_VERTEX);
		customUniforms.assignTo(uniforms);

		BuiltinReplacementUniforms.addBuiltinReplacementUniforms(uniforms);

		return uniforms;
	}

	public boolean hasShadowPass() {
		return createShadowSamplers != null;
	}

    public PassInfo getPassInfo(IrisTerrainPass pass) {
        var info = this.passInfoMap.get(pass);
        if (info == null) {
            throw new IllegalArgumentException("Unknown pass type " + pass);
        }
        return info;
    }

    public GlFramebuffer framebufferForProgram(IrisTerrainPass pass, int program) {
        var info = getPassInfo(pass);
        if (pass != IrisTerrainPass.SHADOW || shadowTargets == null) return info.framebuffer;

        var directives = gbufferProgramSource.get(pass).orElseThrow().getDirectives();
        int[] requested = directives.hasUnknownDrawBuffers() ? null : directives.getDrawBuffers();
        int limit = shadowTargets.getRenderTargetCount();
        int mask = SolidShadowOutputs.activeMask(program, info.sources.get(ShaderType.FRAGMENT).orElseThrow(),
                requested == null ? limit : requested.length);
        if (mask == 0) return info.framebuffer;
        var framebuffer = solidShadowFramebuffers.get(mask);
        if (framebuffer == null) {
            int[] buffers = SolidShadowOutputs.drawBuffers(mask, requested, limit);
            if (buffers.length == 0) return info.framebuffer;
            int read = GL_STATE_MANAGER.glGetInteger(GL30C.GL_READ_FRAMEBUFFER_BINDING);
            int draw = GL_STATE_MANAGER.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                framebuffer = shadowTargets.createShadowFramebuffer(ImmutableSet.of(), buffers);
            } finally {
                GL_STATE_MANAGER.glBindFramebuffer(GL30C.GL_READ_FRAMEBUFFER, read);
                GL_STATE_MANAGER.glBindFramebuffer(GL30C.GL_DRAW_FRAMEBUFFER, draw);
            }
            solidShadowFramebuffers.put(mask, framebuffer);
        }
        return framebuffer;
    }

	public ProgramSamplers initTerrainSamplers(int programId) {
		return createTerrainSamplers.apply(programId);
	}

	public ProgramSamplers initShadowSamplers(int programId) {
		return createShadowSamplers.apply(programId);
	}

	public ProgramImages initTerrainImages(int programId) {
		return createTerrainImages.apply(programId);
	}

	public ProgramImages initShadowImages(int programId) {
		return createShadowImages.apply(programId);
	}

	public CustomUniforms getCustomUniforms() {
		return customUniforms;
	}
}
