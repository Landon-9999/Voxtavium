// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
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
                    ShaderType.FRAGMENT, fragmentTransformer), null);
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

    private static void validateShader(Path... files) throws Exception {
        Process validator;
        try {
            List<String> command = new ArrayList<>(List.of("glslangValidator", "-l"));
            for (Path file : files) {
                command.add(file.toString());
            }
            validator = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException unavailable) {
            assumeTrue(false, "glslangValidator is not installed");
            return;
        }
        String errors = new String(validator.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, validator.waitFor(), errors);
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
