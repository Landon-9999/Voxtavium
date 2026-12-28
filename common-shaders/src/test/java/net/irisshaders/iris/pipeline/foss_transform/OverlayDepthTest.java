package net.irisshaders.iris.pipeline.foss_transform;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import net.irisshaders.iris.pipeline.transform.parameter.SodiumParameters;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.VanillaLikeChunkVertex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

class OverlayDepthTest {
    private static final String CORE = "#version 430 core\n";
    private static final String VERTEX = CORE + """
            uniform mat4 modelViewMatrix, projectionMatrix;
            in vec3 vaPosition;
            void main() {
                gl_Position = projectionMatrix * modelViewMatrix * vec4(vaPosition, 1.0);
                if (gl_VertexID == 0) return;
                gl_Position.y += 0.01;
            }
            """;
    private static final String CONTROL = CORE + """
            layout(vertices=3) out;
            void main() {
                gl_out[gl_InvocationID].gl_Position = gl_in[gl_InvocationID].gl_Position;
                gl_TessLevelOuter[gl_InvocationID] = 1.0;
                gl_TessLevelInner[0] = 1.0;
            }
            """;
    private static final String EVALUATION = CORE + """
            layout(triangles) in;
            void main() {
                gl_Position = gl_in[0].gl_Position * gl_TessCoord.x + gl_in[1].gl_Position * gl_TessCoord.y
                        + gl_in[2].gl_Position * gl_TessCoord.z;
                if (gl_TessCoord.x < 0.5) return;
                gl_Position.w += 0.1;
            }
            """;
    private static final String GEOMETRY = CORE + """
            layout(triangles) in;
            layout(triangle_strip, max_vertices=3) out;
            void main() {
                for (int i = 0; i < 3; i++) {
                    gl_Position = gl_in[i].gl_Position;
                    if (i == 0) EmitStreamVertex(0); else EmitVertex();
                }
                EndPrimitive();
            }
            """;
    private static final String FRAGMENT = CORE + "out vec4 color; void main() { color = vec4(1.0); }";

    @Test
    void linksWhenThePackOmitsTheProjectionOrUsesLegacyMatrices(@TempDir Path directory) throws Exception {
        link(directory, Map.of(ShaderType.VERTEX, CORE + "in vec3 vaPosition; void main(){gl_Position=vec4(vaPosition,1.0);}",
                ShaderType.FRAGMENT, FRAGMENT));
        link(directory, Map.of(ShaderType.VERTEX, "#version 120\nvoid main(){gl_Position=ftransform();}",
                ShaderType.FRAGMENT, "#version 120\nvoid main(){gl_FragColor=vec4(1.0);}"));
    }

    @Test
    void readingDepthForShadowsDoesNotEnableDepthReplacement(@TempDir Path directory) throws Exception {
        String fragment = CORE + """
                out vec4 color;
                float shadow(float depth) { return step(0.1, depth); }
                void main() { color = vec4(shadow(gl_FragDepth)); }
                """;
        link(directory, Map.of(ShaderType.VERTEX, VERTEX, ShaderType.FRAGMENT, fragment));
        String spirv = validate(List.of("glslangValidator", "-G", "--spirv-dis", "--auto-map-locations",
                "-o", directory.resolve("terrain.spv").toString(), directory.resolve("terrain.frag").toString()));
        assertTrue(spirv.contains("OpExecutionMode"), spirv);
        assertFalse(spirv.contains("DepthReplacing"), spirv);
    }

    @Test
    void linksAtEachFinalPositionAndDepthStage(@TempDir Path directory) throws Exception {
        var stages = new EnumMap<ShaderType, String>(ShaderType.class);
        stages.put(ShaderType.VERTEX, VERTEX);
        stages.put(ShaderType.FRAGMENT, FRAGMENT);
        link(directory, stages);
        stages.put(ShaderType.TESS_CTRL, CONTROL);
        stages.put(ShaderType.TESS_EVALUATE, EVALUATION);
        link(directory, stages);
        stages.put(ShaderType.GEOM, GEOMETRY);
        link(directory, stages);
        for (String declaration : List.of("layout(depth_greater) out float gl_FragDepth;",
                "layout(depth_unchanged) out float gl_FragDepth;", "layout(early_fragment_tests) in;")) {
            stages.put(ShaderType.FRAGMENT, CORE + declaration + """
                    out vec4 color;
                    void main() {
                        color = vec4(1.0);
                        gl_FragDepth = gl_FragCoord.z;
                        if (gl_FragCoord.y > 0.5) return;
                        color.r = 0.0;
                    }
                    """);
            link(directory, stages);
        }
    }

    private static void link(Path directory, Map<ShaderType, String> stages) throws Exception {
        var parameters = new SodiumParameters(Patch.SODIUM, new Object2ObjectOpenHashMap<>(), AlphaTest.ALWAYS,
                new ShaderAttributeInputs(true, true, false, true, true), new VanillaLikeChunkVertex());
        var transform = ShaderTransformer.class.getDeclaredMethod("transformInternal", String.class, Map.class,
                Patch.class, Parameters.class);
        transform.setAccessible(true);
        var output = (Map<?, ?>) transform.invoke(null, "gbuffers_terrain", stages, Patch.SODIUM, parameters);
        var command = new ArrayList<>(List.of("glslangValidator", "-l"));
        for (var stage : stages.keySet()) {
            String extension = switch (stage) {
                case VERTEX -> "vert";
                case TESS_CTRL -> "tesc";
                case TESS_EVALUATE -> "tese";
                case GEOM -> "geom";
                case FRAGMENT -> "frag";
                default -> throw new AssertionError(stage);
            };
            command.add(Files.writeString(directory.resolve("terrain." + extension), (String) output.get(stage)).toString());
        }
        validate(command);
    }

    private static String validate(List<String> command) throws Exception {
        Process validator;
        try {
            validator = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException unavailable) {
            return abort("glslangValidator is not installed");
        }
        String output = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, validator.waitFor(), output);
        return output;
    }
}
