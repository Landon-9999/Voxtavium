package net.irisshaders.iris.shaderpack.preprocessor;

import net.irisshaders.iris.helpers.StringPair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JcppProcessorTest {
    @Test
    void restoresOnlyActiveDirectivesWithUnicodeAndNulls() {
        String source = "\u0000#version 330 core\u0000\n"
                + "// 雪 λ 😀 #unrelated\n"
                + "#if USE_EXTENSION\n"
                + "#extension GL_ARB_explicit_attrib_location : enable\u0000\n"
                + "#else\n"
                + "#extension GL_ARB_gpu_shader5 : enable\n"
                + "#endif\n"
                + "void main(){gl_Position=vec4(1.0);}\u0000\u0000";

        for (boolean enabled : List.of(false, true)) {
            String output = JcppProcessor.glslPreprocessSource(source,
                    List.of(new StringPair("USE_EXTENSION", enabled ? "1" : "0")));
            List<String> directives = output.lines().map(String::trim)
                    .filter(line -> line.startsWith("#"))
                    .map(line -> line.replaceAll("\\s+", " ")).toList();

            assertEquals(List.of("#version 330 core", enabled
                    ? "#extension GL_ARB_explicit_attrib_location : enable"
                    : "#extension GL_ARB_gpu_shader5 : enable"), directives);
            assertTrue(output.indexOf("#extension") < output.indexOf("void main"), output);
            assertTrue(output.contains("雪 λ 😀 #unrelated"), output);
            assertTrue(output.contains("gl_Position=vec4(1.0);"), output);
            assertFalse(output.contains("\u0000"), output);
        }
    }

    @Test
    void removesNullsBeforeExpandingOrdinaryMacros() {
        String source = "\u0000#def\u0000ine POSITION vec4(1.0)\n"
                + "// 雪 #other\n"
                + "void main(){gl_Position=POS\u0000ITION;}\u0000";

        String output = JcppProcessor.glslPreprocessSource(source, List.of());

        assertTrue(output.contains("gl_Position=vec4(1.0);"), output);
        assertTrue(output.contains("雪 #other"), output);
        assertFalse(output.contains("POSITION"), output);
        assertFalse(output.contains("\u0000"), output);
    }
}
