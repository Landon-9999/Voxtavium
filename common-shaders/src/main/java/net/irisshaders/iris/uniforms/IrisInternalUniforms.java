package net.irisshaders.iris.uniforms;

import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;
import static net.irisshaders.iris.gl.uniform.UniformUpdateFrequency.ONCE;
import static net.irisshaders.iris.gl.uniform.UniformUpdateFrequency.PER_FRAME;

import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.uniform.DynamicUniformHolder;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/**
 * Internal Iris uniforms that are not directly accessible by shaders.
 */
public class IrisInternalUniforms {
	private IrisInternalUniforms() {
		// no construction
	}

	public static void addFogUniforms(DynamicUniformHolder uniforms, FogMode fogMode) {
		addInternalUniforms(uniforms, null);
	}

	static void addInternalUniforms(DynamicUniformHolder uniforms, @Nullable AlphaTest fixedAlphaTest) {
		Vector4f fogColorVector = new Vector4f();

		uniforms
			.uniform4f(PER_FRAME, "iris_FogColor", () -> {
				float[] fogColor = RENDER_SYSTEM.getShaderFogColor();
				return fogColorVector.set(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
			});

		uniforms.uniform1f(PER_FRAME, "iris_FogStart", RENDER_SYSTEM::getShaderFogStart)
			.uniform1f(PER_FRAME, "iris_FogEnd", RENDER_SYSTEM::getShaderFogEnd);

		uniforms.uniform1f("iris_FogDensity", () -> {
			// ensure that the minimum value is 0.0
			return Math.max(0.0F, CapturedRenderingState.INSTANCE.getFogDensity());
		}, notifier -> {
		});

		if (fixedAlphaTest != null) {
			uniforms.uniform1f(ONCE, "iris_currentAlphaTest", fixedAlphaTest::reference);
			uniforms.uniform1f(ONCE, "alphaTestRef", fixedAlphaTest::reference);
			return;
		}

		uniforms.uniform1f("iris_currentAlphaTest", CapturedRenderingState.INSTANCE::getCurrentAlphaTest, notifier -> {
		});

		// Optifine compatibility
		uniforms.uniform1f("alphaTestRef", CapturedRenderingState.INSTANCE::getCurrentAlphaTest, notifier -> {
		});
	}
}
