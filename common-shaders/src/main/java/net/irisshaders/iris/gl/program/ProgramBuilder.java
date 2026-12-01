package net.irisshaders.iris.gl.program;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;
import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;

import com.google.common.collect.ImmutableSet;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.image.ImageHolder;
import net.irisshaders.iris.gl.sampler.GlSampler;
import net.irisshaders.iris.gl.sampler.SamplerHolder;
import net.irisshaders.iris.gl.shader.ProgramCreator;
import net.irisshaders.iris.gl.state.ValueUpdateNotifier;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;
import net.irisshaders.iris.gl.texture.TextureType;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.jetbrains.annotations.Nullable;

public class ProgramBuilder extends ProgramUniforms.Builder implements SamplerHolder, ImageHolder {
	private final int program;
	private final ProgramSamplers.Builder samplers;
	private final ProgramImages.Builder images;

	private ProgramBuilder(String name, int program, ImmutableSet<Integer> reservedTextureUnits) {
		super(name, program);

		this.program = program;
		this.samplers = ProgramSamplers.builder(program, reservedTextureUnits);
		this.images = ProgramImages.builder(program);
	}

	public static ProgramBuilder begin(String name, @Nullable String vertexSource, @Nullable String geometrySource,
									   @Nullable String fragmentSource, ImmutableSet<Integer> reservedTextureUnits) {
		return finish(submit(name, vertexSource, geometrySource, fragmentSource), reservedTextureUnits);
	}

	public static ProgramBuilder begin(String name, @Nullable String vertexSource, @Nullable String controlSource,
									   @Nullable String evaluationSource, @Nullable String geometrySource,
									   @Nullable String fragmentSource, ImmutableSet<Integer> reservedTextureUnits) {
		return finish(submit(name, vertexSource, controlSource, evaluationSource, geometrySource, fragmentSource), reservedTextureUnits);
	}

	public static ProgramBuilder beginCompute(String name, @Nullable String source, ImmutableSet<Integer> reservedTextureUnits) {
		return finish(submitCompute(name, source), reservedTextureUnits);
	}

	public static ProgramCreator.Submitted submit(String name, @Nullable String vertexSource, @Nullable String geometrySource,
												 @Nullable String fragmentSource) {
		return submit(name, vertexSource, null, null, geometrySource, fragmentSource);
	}

	private static ProgramCreator.Submitted submit(String name, @Nullable String vertexSource, @Nullable String controlSource,
												   @Nullable String evaluationSource, @Nullable String geometrySource,
												   @Nullable String fragmentSource) {
		RENDER_SYSTEM.assertOnRenderThread();

		List<GlShader.Deferred> shaders = new ArrayList<>(evaluationSource == null ? 3 : 5);
		try {
			shaders.add(buildShader(ShaderType.VERTEX, name + ".vsh", vertexSource));
			if (controlSource != null) {
				shaders.add(buildShader(ShaderType.TESS_CTRL, name + ".tcs", controlSource));
			}
			if (evaluationSource != null) {
				shaders.add(buildShader(ShaderType.TESS_EVALUATE, name + ".tes", evaluationSource));
			}
			if (geometrySource != null) {
				shaders.add(buildShader(ShaderType.GEOMETRY, name + ".gsh", geometrySource));
			}
			shaders.add(buildShader(ShaderType.FRAGMENT, name + ".fsh", fragmentSource));
		} catch (RuntimeException | Error e) {
			deleteShaders(shaders, e);
			throw e;
		}

		return ProgramCreator.submit(name, shaders);
	}

	public static ProgramCreator.Submitted submitCompute(String name, @Nullable String source) {
		RENDER_SYSTEM.assertOnRenderThread();

		if (!IrisRenderSystem.supportsCompute()) {
			throw new IllegalStateException("This PC does not support compute shaders, but it's attempting to be used???");
		}

		List<GlShader.Deferred> shaders = new ArrayList<>(1);
		try {
			shaders.add(buildShader(ShaderType.COMPUTE, name + ".csh", source));
		} catch (RuntimeException | Error e) {
			deleteShaders(shaders, e);
			throw e;
		}

		return ProgramCreator.submit(name, shaders);
	}

	public static ProgramBuilder finish(ProgramCreator.Submitted program, ImmutableSet<Integer> reservedTextureUnits) {
		RENDER_SYSTEM.assertOnRenderThread();
		int programId = program.finish();
		try {
			return new ProgramBuilder(program.getName(), programId, reservedTextureUnits);
		} catch (RuntimeException | Error e) {
			try {
				GL_STATE_MANAGER.glDeleteProgram(programId);
			} catch (RuntimeException | Error cleanupFailure) {
				e.addSuppressed(cleanupFailure);
			}
			throw e;
		}
	}

	private static GlShader.Deferred buildShader(ShaderType shaderType, String name, @Nullable String source) {
		try {
			return GlShader.compileDeferred(shaderType, name, source);
		} catch (RuntimeException e) {
			throw new RuntimeException("Failed to compile " + shaderType + " shader for program " + name, e);
		}
	}

	private static void deleteShaders(List<GlShader.Deferred> shaders, Throwable failure) {
		for (GlShader.Deferred shader : shaders) {
			try {
				shader.delete();
			} catch (RuntimeException | Error cleanupFailure) {
				failure.addSuppressed(cleanupFailure);
			}
		}
	}

	public void bindAttributeLocation(int index, String name) {
		IrisRenderSystem.bindAttributeLocation(program, index, name);
	}

	public Program build() {
		return new Program(program, super.buildUniforms(), this.samplers.build(), this.images.build());
	}

	public ComputeProgram buildCompute() {
		return new ComputeProgram(program, super.buildUniforms(), this.samplers.build(), this.images.build());
	}

	@Override
	public void addExternalSampler(int textureUnit, String... names) {
		samplers.addExternalSampler(textureUnit, names);
	}

	@Override
	public boolean hasSampler(String name) {
		return samplers.hasSampler(name);
	}

	@Override
	public boolean isShadowSampler(String name) {
		return samplers.isShadowSampler(name);
	}

	@Override
	public boolean addDefaultSampler(IntSupplier sampler, String... names) {
		return samplers.addDefaultSampler(sampler, names);
	}

	@Override
	public boolean addDefaultSampler(TextureType type, IntSupplier texture, ValueUpdateNotifier notifier, GlSampler sampler, String... names) {
		return samplers.addDefaultSampler(type, texture, notifier, sampler, names);
	}

	@Override
	public boolean addDynamicSampler(IntSupplier sampler, String... names) {
		return samplers.addDynamicSampler(sampler, names);
	}

	@Override
	public boolean addDynamicSampler(TextureType type, IntSupplier texture, GlSampler sampler, String... names) {
		return samplers.addDynamicSampler(type, texture, sampler, names);
	}

	public boolean addDynamicSampler(IntSupplier sampler, ValueUpdateNotifier notifier, String... names) {
		return samplers.addDynamicSampler(sampler, notifier, names);
	}

	@Override
	public boolean addDynamicSampler(TextureType type, IntSupplier texture, ValueUpdateNotifier notifier, GlSampler sampler, String... names) {
		return samplers.addDynamicSampler(type, texture, notifier, sampler, names);
	}

	@Override
	public boolean hasImage(String name) {
		return images.hasImage(name);
	}

	@Override
	public void addTextureImage(IntSupplier textureID, InternalTextureFormat internalFormat, String name) {
		images.addTextureImage(textureID, internalFormat, name);
	}
}
