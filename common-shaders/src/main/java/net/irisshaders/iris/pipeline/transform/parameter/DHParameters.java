package net.irisshaders.iris.pipeline.transform.parameter;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.shaderpack.texture.TextureStage;

public class DHParameters extends Parameters {
	public final boolean normalizeLegacyWaterTint;

	public DHParameters(Patch patch, Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap,
			boolean normalizeLegacyWaterTint) {
		super(patch, textureMap);
		this.normalizeLegacyWaterTint = normalizeLegacyWaterTint;
	}

	@Override
	public TextureStage getTextureStage() {
		return TextureStage.GBUFFERS_AND_SHADOW;
	}

	@Override
	public int hashCode() {
		return 31 * super.hashCode() + Boolean.hashCode(normalizeLegacyWaterTint);
	}

	@Override
	public boolean equals(Object obj) {
		return super.equals(obj)
			&& normalizeLegacyWaterTint == ((DHParameters) obj).normalizeLegacyWaterTint;
	}

}
