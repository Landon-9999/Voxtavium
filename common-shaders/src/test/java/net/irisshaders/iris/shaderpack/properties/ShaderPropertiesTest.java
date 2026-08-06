package net.irisshaders.iris.shaderpack.properties;

import net.irisshaders.iris.gl.texture.TextureDefinition;
import net.irisshaders.iris.gl.texture.TextureType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ShaderPropertiesTest {
	@Test
	void parsesExactlyFourBlendFunctions() {
		assertNotNull(ShaderProperties.parseBlendMode("blend.gbuffers_terrain", "SRC_ALPHA ONE_MINUS_SRC_ALPHA ONE ZERO"));
		assertNull(ShaderProperties.parseBlendMode("blend.gbuffers_terrain", "SRC_ALPHA ONE_MINUS_SRC_ALPHA ONE"));
		assertNull(ShaderProperties.parseBlendMode("blend.gbuffers_terrain", "SRC_ALPHA ONE_MINUS_SRC_ALPHA ONE ZERO ONE"));
		assertNull(ShaderProperties.parseBlendMode("blend.gbuffers_terrain", "SRC_ALPHA INVALID ONE ZERO"));
	}

	@Test
	void rejectsMalformedBufferBlendTargets() {
		assertEquals(0, ShaderProperties.parseBufferBlendIndex("blend.gbuffers_terrain.gcolor", "gbuffers_terrain.gcolor", "off"));
		assertEquals(31, ShaderProperties.parseBufferBlendIndex("blend.gbuffers_terrain.colortex31", "gbuffers_terrain.colortex31", "off"));

		for (String pass : List.of(
			"gbuffers_terrain.",
			".colortex0",
			"gbuffers_terrain.colortex0.extra",
			"gbuffers_terrain.colortexx",
			"gbuffers_terrain.colortex32")) {
			assertNull(ShaderProperties.parseBufferBlendIndex("blend." + pass, pass, "off"));
		}
	}

	@Test
	void parsesValidRawTextures() {
		TextureDefinition.RawDefinition oneDimensional = ShaderProperties.parseRawTexture(
			"texture.composite.noise",
			"raw.bin TEXTURE_1D RGBA8 16 RGBA UNSIGNED_BYTE");
		TextureDefinition.RawDefinition twoDimensional = ShaderProperties.parseRawTexture(
			"texture.composite.noise",
			"raw.bin TEXTURE_2D RGBA8 16 8 RGBA UNSIGNED_BYTE");
		TextureDefinition.RawDefinition threeDimensional = ShaderProperties.parseRawTexture(
			"texture.composite.noise",
			"raw.bin TEXTURE_3D RGBA8 16 8 4 RGBA UNSIGNED_BYTE");

		assertNotNull(oneDimensional);
		assertNotNull(twoDimensional);
		assertNotNull(threeDimensional);
		assertEquals(TextureType.TEXTURE_1D, oneDimensional.getTarget());
		assertEquals(TextureType.TEXTURE_2D, twoDimensional.getTarget());
		assertEquals(TextureType.TEXTURE_3D, threeDimensional.getTarget());
		assertEquals(16, threeDimensional.getSizeX());
		assertEquals(8, threeDimensional.getSizeY());
		assertEquals(4, threeDimensional.getSizeZ());
	}

	@Test
	void rejectsInvalidRawTextureFieldCounts() {
		for (String value : List.of(
			"raw.bin TEXTURE_1D",
			"raw.bin TEXTURE_1D RGBA8",
			"raw.bin TEXTURE_1D RGBA8 16",
			"raw.bin TEXTURE_1D RGBA8 16 RGBA",
			"raw.bin TEXTURE_3D RGBA8 16 8 4 RGBA UNSIGNED_BYTE extra")) {
			assertNull(ShaderProperties.parseRawTexture("texture.composite.noise", value));
		}
	}

	@Test
	void rejectsInvalidRawTextureEnumsAndDimensions() {
		for (String value : List.of(
			"raw.bin INVALID RGBA8 16 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D INVALID 16 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D RGBA8 16 INVALID UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D RGBA8 16 RGBA INVALID",
			"raw.bin TEXTURE_1D RGBA8 0 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D RGBA8 -1 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D RGBA8 16385 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_1D RGBA8 999999999999 RGBA UNSIGNED_BYTE",
			"raw.bin TEXTURE_3D RGBA8 16384 16384 2 RGBA UNSIGNED_BYTE")) {
			assertNull(ShaderProperties.parseRawTexture("texture.composite.noise", value));
		}
	}
}
