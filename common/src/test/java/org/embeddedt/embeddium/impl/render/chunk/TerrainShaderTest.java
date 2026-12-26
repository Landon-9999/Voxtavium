package org.embeddedt.embeddium.impl.render.chunk;

import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.ShaderChunkRenderer.ShaderProfile;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TerrainShaderTest {
    @Test
    void glsl130LinksBothVertexFormatsWithDirectLights(@TempDir Path directory) throws Exception {
        var defines = ShaderConstants.builder()
                .add("USE_FRAGMENT_DISCARD").add("USE_CHUNK_FADE").add("CELERITAS_BLOCK_EMISSIVES")
                .add("USE_FOG").add("USE_FOG_EXP2")
                .add("CELERITAS_DYNAMIC_LIGHT_VECTORS", "54")
                .add("CELERITAS_LIGHT_LEAF_SIZE", "8")
                .add("CELERITAS_DYNAMIC_LIGHTS_UBO", "0");
        link(directory, ShaderProfile.GLSL_130, defines.build());
        link(directory, ShaderProfile.GLSL_130, defines.addAll(new CompactChunkVertex().getDefines()).build());
    }

    @Test
    void modernCutoutLinksWithBufferedLights(@TempDir Path directory) throws Exception {
        link(directory, ShaderProfile.MODERN, ShaderConstants.builder()
                .add("USE_FRAGMENT_DISCARD")
                .add("CELERITAS_DYNAMIC_LIGHT_VECTORS", "894")
                .add("CELERITAS_LIGHT_LEAF_SIZE", "8")
                .add("CELERITAS_DYNAMIC_LIGHTS_UBO", "1").build());
    }

    private static void link(Path directory, ShaderProfile profile, ShaderConstants constants) throws Exception {
        String path = "sodium:blocks/block_layer_opaque.";
        Path vertex = Files.writeString(directory.resolve("terrain.vert"), profile.source(ShaderType.VERTEX, path + "vsh", constants));
        Path fragment = Files.writeString(directory.resolve("terrain.frag"), profile.source(ShaderType.FRAGMENT, path + "fsh", constants));
        Process validator;
        try {
            validator = new ProcessBuilder("glslangValidator", "-l", vertex.toString(), fragment.toString())
                    .redirectErrorStream(true).start();
        } catch (IOException unavailable) {
            assumeTrue(false, "glslangValidator is not installed");
            return;
        }
        String errors = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, validator.waitFor(), errors);
    }
}
