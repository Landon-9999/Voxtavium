// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.foss_transform.CompositeTransformer;
import net.irisshaders.iris.pipeline.foss_transform.CompTransformer;
import net.irisshaders.iris.pipeline.foss_transform.ShaderTransformer;
import net.irisshaders.iris.pipeline.foss_transform.TransformPatcherBridge;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.parameter.TextureStageParameters;
import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.taumc.glsl.ShaderParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ShaderSourceTransformerTest {
    @Test
    void prependAndAppendWorkForEmptyMain() {
        for (String body : List.of("void main() {}", "void main(void) { /* empty */ }", "void main() { // empty\n}")) {
            var parsed = ShaderParser.parseShader("#version 430 compatibility\n" + body);
            var transformer = new ShaderSourceTransformer(parsed.full());
            transformer.prependMain("float first = 1.0;");
            transformer.appendMain("first += 2.0;");
            transformer.rename("first", "value");
            String output = parsed.full().getText();
            assertTrue(output.contains("floatvalue=1.0;;value+=2.0;"), output);
            assertTrue(transformer.hasVariable("value"));
        }
    }

    @Test
    void leavesExistingStatementsAndOtherFunctionsAlone() {
        for (String body : List.of("void helper(){} void main(){return;}", "void helper(){}", "void main();")) {
            var parsed = ShaderParser.parseShader("#version 430 compatibility\n" + body);
            String original = parsed.full().getText();
            new ShaderSourceTransformer(parsed.full());
            assertEquals(original, parsed.full().getText());
        }
    }

    @Test
    void repeatedConstructionDoesNotAddMoreEmptyStatements() {
        var parsed = ShaderParser.parseShader("#version 430 compatibility\nvoid helper(){} void main(){}");
        new ShaderSourceTransformer(parsed.full());
        String once = parsed.full().getText();
        new ShaderSourceTransformer(parsed.full());
        assertEquals(once, parsed.full().getText());
        assertTrue(once.contains("voidhelper(){}voidmain(){;}"), once);
    }

    @Test
    void alphaAndBlockEntityInsertionAcceptEmptyMain() {
        String source = "#version 430 compatibility\nvoid main(){}";
        String alpha = TransformPatcherBridge.patchAlphaTest(source, new AlphaTest(AlphaTestFunction.NEVER, 0.0f));
        assertTrue(alpha.contains("discard"), alpha);
        String block = FastBlockEntityShaderPatcher.patch(source, FastBlockEntityShaderPatcher.Stage.VERTEX, false);
        assertTrue(block.replaceAll("\\s+", "").contains("celeritas_vertexBlockEntityId=celeritas_BlockEntityId;"), block);
    }

    @Test
    void compositeVertexFogInsertionAcceptsEmptyMain(@TempDir Path directory) throws Exception {
        String source = "#version 430 compatibility\nvoid main(){}";
        String output = patchCompositeVertex(source);
        assertTrue(output.replaceAll("\\s+", "").contains("iris_FogFragCoord=0.0f;"), output);
        assertFalse(output.contains("gl_Position"), output);
        Path vertex = directory.resolve("prepare2.vert");
        Files.writeString(vertex, output);
        validateShader(vertex);
    }

    @Test
    void installedGlimmerPrepareVertexTransforms(@TempDir Path directory) throws Exception {
        String pack = System.getenv("CELERITAS_TEST_GLIMMER_PACK");
        assumeTrue(pack != null);
        try (ZipFile zip = new ZipFile(pack)) {
            String source = JcppProcessor.glslPreprocessSource(include(zip, "shaders/world0/prepare2.vsh"), List.of());
            String output = patchCompositeVertex(source);
            assertTrue(output.replaceAll("\\s+", "").contains("iris_FogFragCoord=0.0f;"), output);
            Path vertex = directory.resolve("glimmer-prepare2.vert");
            Files.writeString(vertex, output);
            validateShader(vertex);
        }
    }

    @Test
    void missingVaryingKeepsTypeAndNameSeparate(@TempDir Path directory) throws Exception {
        for (String qualifier : List.of("", "centroid ", "flat ")) {
            var vertex = ShaderParser.parseShader("#version 330 core\nvoid main(){gl_Position=vec4(0);}");
            var fragment = ShaderParser.parseShader("#version 330 core\n" + qualifier
                    + "in vec2 pos; out vec4 color; void main(){color=vec4(pos,0,1);}");
            var vertexTransformer = new ShaderSourceTransformer(vertex.full());
            var fragmentTransformer = new ShaderSourceTransformer(fragment.full());
            CompTransformer.transformGrouped(Map.of(ShaderType.VERTEX, vertexTransformer,
                    ShaderType.FRAGMENT, fragmentTransformer), true);
            assertNotNull(vertexTransformer.findQualifiers(org.taumc.glsl.grammar.GLSLLexer.OUT).get("pos"));
            Path vertexFile = directory.resolve("missing.vert");
            Path fragmentFile = directory.resolve("missing.frag");
            Files.writeString(vertexFile, ShaderTransformer.getFormattedShader(vertex.full(), "#version 330 core\n"));
            Files.writeString(fragmentFile, ShaderTransformer.getFormattedShader(fragment.full(), "#version 330 core\n"));
            validateShader(vertexFile, fragmentFile);
        }
    }

    @Test
    void installedRedHatCompositeTransformsAndLinks(@TempDir Path directory) throws Exception {
        String pack = System.getenv("CELERITAS_TEST_REDHAT_PACK");
        assumeTrue(pack != null);
        try (ZipFile zip = new ZipFile(pack)) {
            String vertex = JcppProcessor.glslPreprocessSource(include(zip, "shaders/composite.vsh"), List.of());
            String fragment = JcppProcessor.glslPreprocessSource(include(zip, "shaders/composite.fsh"), List.of());
            var parameters = new TextureStageParameters(Patch.COMPOSITE, TextureStage.COMPOSITE_AND_FINAL, new Object2ObjectOpenHashMap<>());
            var transform = ShaderTransformer.class.getDeclaredMethod("transformInternal", String.class, Map.class,
                    Patch.class, net.irisshaders.iris.pipeline.transform.parameter.Parameters.class);
            transform.setAccessible(true);
            var output = (Map<?, ?>) transform.invoke(null, "redhat-composite", Map.of(ShaderType.VERTEX, vertex,
                    ShaderType.FRAGMENT, fragment), Patch.COMPOSITE, parameters);
            Path vertexFile = directory.resolve("redhat.vert");
            Path fragmentFile = directory.resolve("redhat.frag");
            Files.writeString(vertexFile, (String) output.get(ShaderType.VERTEX));
            Files.writeString(fragmentFile, (String) output.get(ShaderType.FRAGMENT));
            validateShader(vertexFile, fragmentFile);
        }
    }

    @Test
    void legacyProgramsAcceptPreProfileVersionHeaders(@TempDir Path directory) throws Exception {
        for (String version : List.of("120 compatibility", "130 compatibility", "140 compatibility",
                "150 compatibility", "330 compatibility", "330 core")) {
            String vertex = "#version " + version
                    + "\nout vec2 uv; void main(){uv=vec2(0.5);gl_Position=vec4(0,0,0,1);}";
            String fragment = "#version " + version
                    + "\nin vec2 uv; out vec4 color; void main(){color=vec4(uv,0,1);}";
            Path vertexFile = directory.resolve("legacy.vert");
            Path fragmentFile = directory.resolve("legacy.frag");
            Files.writeString(vertexFile, TransformPatcherBridge.normalizeLegacyShaderSource(vertex, ShaderType.VERTEX, true));
            Files.writeString(fragmentFile, TransformPatcherBridge.normalizeLegacyShaderSource(fragment, ShaderType.FRAGMENT, true));
            validateShader(vertexFile, fragmentFile);
        }
    }

    @Test
    void legacyShadowProgramsLinkAssignedUndeclaredOutputsAcrossStages(@TempDir Path directory) throws Exception {
        String vertex = "#version 150 compatibility\n"
                + "void main(){uv.xy=gl_MultiTexCoord0.xy;gl_Position=gl_Vertex;}";
        String fragment = "#version 150 compatibility\n"
                + "in vec2 uv; void main(){gl_FragColor=vec4(uv,0,1);}";
        for (boolean geometry : List.of(false, true)) {
            String geometrySource = geometry ? "#version 150 compatibility\n"
                    + "layout(points) in; layout(points,max_vertices=1) out;"
                    + "in vec2 uv[]; void main(){result.xy=uv[0];gl_Position=gl_in[0].gl_Position;EmitVertex();EndPrimitive();}"
                    : null;
            var stages = TransformPatcherBridge.patchLegacyShadowProgram(vertex, geometrySource,
                    geometry ? fragment.replace("uv", "result") : fragment);
            List<Path> files = new ArrayList<>();
            for (var entry : stages.entrySet()) {
                if (entry.getValue() == null) {
                    continue;
                }
                String extension = switch (entry.getKey()) {
                    case VERTEX -> "vert";
                    case GEOM -> "geom";
                    case FRAGMENT -> "frag";
                    default -> throw new AssertionError(entry.getKey());
                };
                Path file = directory.resolve("assigned." + extension);
                Files.writeString(file, entry.getValue());
                files.add(file);
            }
            validateShader(files.toArray(Path[]::new));
        }
    }

    @Test
    void legacyEntityOutlineRunsPackCoverageBeforeReplacingOnlyPrimaryRgb(@TempDir Path directory) throws Exception {
        for (String primary : List.of("gl_FragColor", "gl_FragData[0]", "mask", "soleOutput")) {
            String header = "#version 120\n";
            String declarations = "";
            String secondaryWrite = "";
            switch (primary) {
                case "gl_FragData[0]" -> secondaryWrite = "gl_FragData[1]=vec4(0.5);";
                case "mask" -> {
                    header = "#version 330 core\n";
                    declarations = "layout(location=2) out vec4 extra; layout(location=0) out vec4 mask;";
                    secondaryWrite = "extra=vec4(0.5);";
                }
                case "soleOutput" -> {
                    header = "#version 150\n";
                    declarations = "out vec4 soleOutput;";
                }
            }
            String body = "{vec4 texel=texture2D(diffuse,vec2(0.5));if(texel.a<0.25)discard;"
                    + primary + "=texel;" + secondaryWrite + "if(texel.a<0.5)return;" + primary + ".a=1.0;}";
            String patched = TransformPatcherBridge.patchLegacyEntityOutlineFragment(header + declarations
                    + "uniform sampler2D diffuse;void main(void)" + body);
            assertTrue(patched.contains("void celeritas_outline_fragment(void)" + body), patched);
            assertTrue(patched.replaceAll("\\s+", "").endsWith("voidmain(){celeritas_outline_fragment();"
                    + primary + ".rgb=gl_TextureEnvColor[0].rgb;}"), patched);
            assertTrue(patched.startsWith(switch (primary) {
                case "mask" -> "#version 330 compatibility\n";
                case "soleOutput" -> "#version 150 compatibility\n";
                default -> header;
            }), patched);
            Path file = directory.resolve("outline.frag");
            Files.writeString(file, patched);
            validateShader(file);
        }
    }

    @Test
    void legacyEntityOutlineRejectsMissingOrAmbiguousPrimaryOutput() {
        for (String fragment : List.of(
                "out vec4 a,b; void main(){a=b=vec4(1);}",
                "out vec4 a; out vec4 b; void main(){a=b=vec4(1);}",
                "layout(location=1) out vec4 a; void main(){a=vec4(1);}",
                "layout(location=0) out ivec4 a; void main(){a=ivec4(1);}",
                "layout(location=0) out vec4 a[2]; void main(){a[0]=vec4(1);}",
                "void main(){/* gl_FragData[0] and gl_FragColor */ gl_FragData[1]=vec4(1);}",
                "void main(){discard;}")) {
            assertThrows(IllegalArgumentException.class, () -> TransformPatcherBridge.patchLegacyEntityOutlineFragment(
                    "#version 330 compatibility\n" + fragment), fragment);
        }
    }

    @Test
    void legacySkyUsesTheGbufferNoiseVolumeWithoutReplacingOrdinaryNoise(@TempDir Path directory) throws Exception {
        var textures = Map.of(
                new Tri<>("noisetex", TextureType.TEXTURE_3D, TextureStage.GBUFFERS_AND_SHADOW), "customtex0",
                new Tri<>("noisetex", TextureType.TEXTURE_3D, TextureStage.DEFERRED), "customtex1");
        String vertex = "#version 330 core\nin vec3 vaPosition; uniform sampler3D noisetex; "
                + "void main(){gl_Position=vec4(vaPosition,1.0)+texture(noisetex,vaPosition);}";
        String fragment = "#version 330 core\nuniform sampler3D noisetex; out vec4 color; "
                + "void main(){color=texture(noisetex,vec3(0.5));}";
        Path vsh = directory.resolve("sky.vert");
        Path fsh = directory.resolve("sky.frag");
        Files.writeString(vsh, TransformPatcherBridge.patchLegacyFixedFunctionInputs(vertex, ShaderType.VERTEX, false, textures));
        Files.writeString(fsh, TransformPatcherBridge.patchLegacyFixedFunctionInputs(fragment, ShaderType.FRAGMENT, false, textures));
        String reflection = validateShader(vsh, fsh);
        assertTrue(reflection.contains("customtex0: offset -1, type 8b5f"), reflection);
        assertFalse(reflection.contains("customtex1:"), reflection);
        assertFalse(reflection.contains("noisetex:"), reflection);

        String ordinary = fragment.replace("sampler3D", "sampler2D").replace("vec3", "vec2");
        Files.writeString(fsh, TransformPatcherBridge.patchLegacyFixedFunctionInputs(ordinary, ShaderType.FRAGMENT, false, textures));
        reflection = validateShader(fsh);
        assertTrue(reflection.contains("noisetex: offset -1, type 8b5e"), reflection);
    }

    @Test
    void legacyLineColorReplacementPreservesOtherInputs(@TempDir Path directory) throws Exception {
        for (String declaration : List.of(
                "in vec4 vaColor; in vec4 offset;",
                "layout(location=4) in vec4 vaColor; in vec4 offset;",
                "in vec4 vaColor, offset;",
                "attribute vec4 vaColor; attribute vec4 offset;")) {
            String source = "#version 400 compatibility\n" + declaration
                    + "flat out vec4 tint; void main(){tint=vaColor;gl_Position=gl_Vertex+offset;}";
            Path vertex = directory.resolve("line.vert");
            Path fragment = directory.resolve("line.frag");
            Files.writeString(vertex, TransformPatcherBridge.patchLegacyFixedFunctionInputs(source, ShaderType.VERTEX, false, Map.of()));
            Files.writeString(fragment, "#version 400 compatibility\n"
                    + "flat in vec4 tint;void main(){gl_FragColor=tint;}");
            validateShader(vertex, fragment);
        }
    }

    @Test
    void legacyLineEndpointsLinkWithExplicitOrImplicitPackInputs(@TempDir Path directory) throws Exception {
        for (String declarations : List.of("", "in vec3 vaNormal, vaPosition; in ivec2 vaUV2; in vec4 vaColor;"
                + "uniform mat4 modelViewMatrix, projectionMatrix;")) {
            String vertex = "#version 400 core\n" + declarations
                    + "flat out vec4 tint; void main(){tint=vaColor+vec4(vaUV2,0,0);"
                    + "gl_Position=projectionMatrix*modelViewMatrix*vec4(vaPosition+vaNormal*(gl_VertexID&1),1);}";
            Path vsh = directory.resolve("outline.vert");
            Path fsh = directory.resolve("outline.frag");
            Files.writeString(vsh, TransformPatcherBridge.patchLegacyFixedFunctionInputs(vertex, ShaderType.VERTEX, false, Map.of()));
            Files.writeString(fsh, TransformPatcherBridge.patchLegacyFixedFunctionInputs(
                    "#version 400 core\nflat in vec4 tint;out vec4 color;void main(){color=tint;}", ShaderType.FRAGMENT, false, Map.of()));
            validateShader(vsh, fsh);
        }
    }

    private static String validateShader(Path... files) throws Exception {
        Process validator;
        try {
            List<String> command = new ArrayList<>(List.of("glslangValidator", "-l", "-q"));
            for (Path file : files) {
                command.add(file.toString());
            }
            validator = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException unavailable) {
            return org.junit.jupiter.api.Assumptions.abort("glslangValidator is not installed");
        }
        String output = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, validator.waitFor(), output);
        return output;
    }

    private static String patchCompositeVertex(String source) {
        var parsed = ShaderParser.parseShader(source);
        var transformer = new ShaderSourceTransformer(parsed.full());
        var parameters = new TextureStageParameters(Patch.COMPOSITE, TextureStage.PREPARE, new Object2ObjectOpenHashMap<>());
        parameters.type = ShaderType.VERTEX;
        CompositeTransformer.patchComposite(transformer, parameters);
        String extensions = ShaderTransformer.getFormattedShader(parsed.pre(), "")
                .replaceFirst("#version[^\\r\\n]*", "").trim();
        return ShaderTransformer.getFormattedShader(parsed.full(), "#version 430 core\n" + extensions);
    }

    private static String include(ZipFile zip, String path) throws Exception {
        String source = new String(zip.getInputStream(zip.getEntry(path)).readAllBytes(), StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("(?m)^\\s*#include\\s+\"([^\"]+)\"").matcher(source);
        StringBuilder expanded = new StringBuilder();
        while (matcher.find()) {
            String included = matcher.group(1);
            String resolved = included.startsWith("/") ? "shaders" + included
                    : path.substring(0, path.lastIndexOf('/') + 1) + included;
            matcher.appendReplacement(expanded, Matcher.quoteReplacement(include(zip, resolved)));
        }
        matcher.appendTail(expanded);
        return expanded.toString();
    }
}
