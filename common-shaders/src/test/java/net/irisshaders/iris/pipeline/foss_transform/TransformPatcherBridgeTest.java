package net.irisshaders.iris.pipeline.foss_transform;

import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TransformPatcherBridgeTest {
    @Test
    void commentsDoNotTurnSamplingFunctionsIntoVariables() {
        for (String trivia : new String[]{" /* texture */ ", " // texture\n", "/* first */\n/* second */"}) {
            String source = "#version 430 compatibility\nuniform sampler2D texture;"
                    + "void main(){gl_FragColor=texture" + trivia + "(texture,vec2(0.5));}";
            String expected = "#version 430 compatibility\nuniform sampler2D iris_renamed_texture;"
                    + "void main(){gl_FragColor=texture" + trivia + "(iris_renamed_texture,vec2(0.5));}";
            assertEquals(expected, TransformPatcherBridge.patchTextureSampler(source));
        }
        String source = "#version 430 compatibility\nuniform sampler2D gtexture;"
                + "void main(){gl_FragColor=texture /* sample */ (gtexture,vec2(0.5));}";
        assertEquals(source, TransformPatcherBridge.patchTextureSampler(source));
    }

    @Test
    void textureSamplerRenamePreservesSamplingFunctionsAndLegacyCalls() {
        String source = "#version 430 compatibility\nuniform sampler2D texture;"
                + "void main(){gl_FragColor=texture(texture,vec2(0))+texture2D(texture,vec2(0));}";
        String patched = TransformPatcherBridge.patchTextureSampler(source).replaceAll("\\s+", "");
        assertTrue(patched.contains("uniformsampler2Diris_renamed_texture;"));
        assertTrue(patched.contains("texture(iris_renamed_texture,vec2(0))"));
        assertTrue(patched.contains("texture2D(iris_renamed_texture,vec2(0))"));
        assertEquals(patched, TransformPatcherBridge.patchTextureSampler(patched));
    }

    @Test
    void ordinarySamplerAndTextureFunctionsStayUnchanged() {
        String source = "#version 430 compatibility\nuniform sampler2D gtexture;"
                + "void main(){gl_FragColor=texture(gtexture,vec2(0));}";
        assertEquals(source, TransformPatcherBridge.patchTextureSampler(source));
    }

    @Test
    void unconditionalAlphaTestsKeepTheirSemantics() {
        String source = "#version 330 compatibility\nvoid main(){gl_FragDepth=0.5;}";
        assertEquals(source, TransformPatcherBridge.patchAlphaTest(source, AlphaTest.ALWAYS));
        assertTrue(TransformPatcherBridge.patchAlphaTest(source,
                new AlphaTest(AlphaTestFunction.NEVER, 0.0f)).contains("discard"));
    }

    private String patch(String body) {
        return TransformPatcherBridge.patchAlphaTest("#version 330 compatibility\n" + body,
                AlphaTests.ONE_TENTH_ALPHA).replaceAll("\\s+", "");
    }

    @Test
    void namedShadowOutputDoesNotIntroduceLegacyOutput() {
        String patched = patch("layout(location=1) out vec4 other; layout(location=0) out vec4 shadowcolor0_out;"
                + "void main(){shadowcolor0_out=vec4(1.0);other=vec4(0.0);}");
        assertFalse(patched.contains("shadowcolor0_out.a"));
        assertFalse(patched.contains("discard"));
        assertFalse(patched.contains("gl_FragData"));
        assertFalse(patched.contains("gl_FragColor"));
    }

    @Test
    void legacyOutputsKeepTheirExistingForm() {
        for (String output : new String[]{"gl_FragColor", "gl_FragData[0]"}) {
            String patched = patch("void main(){" + output + "=vec4(1.0);}");
            assertTrue(patched.contains(output + ".a"));
            assertTrue(patched.contains("discard"));
        }
        assertFalse(patch("void main(){gl_FragColor=vec4(1.0);}").contains("gl_FragData"));
    }

    @Test
    void namedOutputsKeepPackOwnedAlphaSemantics() {
        for (String body : new String[]{
                "layout(location=0) out vec4 gbuffer;void main(){gbuffer=vec4(1.0,1.0,1.0,0.0);}",
                "layout(location=0) out vec3 shadowcolor0_out;void main(){shadowcolor0_out=vec3(0.0);}",
                "layout(location=0) out vec4 colors[2];void main(){colors[0]=vec4(1.0);}",
                "out vec4 color;void main(){color=vec4(1.0);}"}) {
            String source = "#version 330 compatibility\n" + body;
            assertEquals(source, TransformPatcherBridge.patchAlphaTest(source, AlphaTests.ONE_TENTH_ALPHA));
        }
    }

    @Test
    void absentOrAmbiguousAlphaDoesNotCreateAnOutput() {
        for (String body : new String[]{"void main(){gl_FragDepth=0.5;}",
                "layout(location=1) out vec4 color;void main(){color=vec4(1.0);}",
                "out vec4 first,second;void main(){first=second=vec4(1.0);}",
                "layout(location=0) out float color;void main(){color=1.0;}"}) {
            String source = "#version 330 compatibility\n" + body;
            assertEquals(source, TransformPatcherBridge.patchAlphaTest(source, AlphaTests.ONE_TENTH_ALPHA));
        }
    }
}
