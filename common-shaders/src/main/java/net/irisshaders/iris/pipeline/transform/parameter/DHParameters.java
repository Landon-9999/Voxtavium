package net.irisshaders.iris.pipeline.transform.parameter;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.shaderpack.texture.TextureStage;

public class DHParameters extends Parameters {
	public final boolean translucent;

	public DHParameters(Patch patch, Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap,
			boolean translucent) {
		super(patch, textureMap);
		this.translucent = translucent;
	}

	@Override
	public TextureStage getTextureStage() {
		return TextureStage.GBUFFERS_AND_SHADOW;
	}

	@Override
	public int hashCode() {
		return 31 * super.hashCode() + Boolean.hashCode(translucent);
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof DHParameters other && translucent == other.translucent && super.equals(obj);
	}

}
