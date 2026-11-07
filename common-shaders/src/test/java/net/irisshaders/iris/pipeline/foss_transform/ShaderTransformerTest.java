package net.irisshaders.iris.pipeline.foss_transform;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.parameter.TextureStageParameters;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.junit.jupiter.api.Test;
import org.taumc.celeritas.impl.shaders.ShaderSourceTransformer;
import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.grammar.GLSLLexer;
import org.taumc.glsl.grammar.GLSLParser;

import static org.junit.jupiter.api.Assertions.*;

class ShaderTransformerTest {
    @Test
    void reservedWordsRespectVersionAndIdentifierBoundaries() {
        String input = "sample sample_count xsample sample2 _sample sample_ texture textureSize texture2D";

        assertEquals("iris_renamed_sample sample_count xsample sample2 _sample sample_ "
                        + "iris_renamed_texture textureSize texture2D",
                ShaderTransformer.renameReservedWords(input, 399));
        assertEquals("sample sample_count xsample sample2 _sample sample_ "
                        + "iris_renamed_texture textureSize texture2D",
                ShaderTransformer.renameReservedWords(input, 400));
    }

    @Test
    void textureCallsSkipMixedCommentsWhileVariablesAndDivisionStillRename() {
        for (String newline : new String[]{"\n", "\r", "\r\n"}) {
            String trivia = "\t/* 雪 texture */ // texture" + newline + " /* texture */ \f";
            String input = "texture/2.0 + texture" + trivia + "(texture,uv); // texture";
            String expected = "iris_renamed_texture/2.0 + texture" + trivia
                    + "(iris_renamed_texture,uv); // texture";

            assertEquals(expected, ShaderTransformer.replaceTexture(input));
        }
    }

    @Test
    void commentAfterSamplerDeclarationCannotConsumeALaterCall() {
        String input = "uniform sampler2D texture /* variable */; "
                + "void main(){color=texture /* call */ (texture,uv);}";
        String expected = "uniform sampler2D iris_renamed_texture /* variable */; "
                + "void main(){color=texture /* call */ (iris_renamed_texture,uv);}";

        assertEquals(expected, ShaderTransformer.replaceTexture(input));
    }

    @Test
    void storageUpgradeIncludesMutatedDeclarationsAndUsesStageDirection() {
        for (ShaderType stage : new ShaderType[]{ShaderType.VERTEX, ShaderType.FRAGMENT}) {
            String source = "#version 120\nuniform float scale; varying vec2 uv; "
                    + (stage == ShaderType.VERTEX ? "attribute vec3 position; " : "")
                    + "void main(){}";
            var parsed = ShaderParser.parseShader(source);
            var transformer = new ShaderSourceTransformer(parsed.full());
            assertTrue(transformer.findQualifiers(GLSLLexer.VARYING).containsKey("uv"));
            transformer.mutateTree(root -> root.addChild(
                    ShaderParser.parseSnippet("varying float late;", GLSLParser::external_declaration)));
            var parameters = new TextureStageParameters(Patch.COMPOSITE, TextureStage.COMPOSITE_AND_FINAL,
                    new Object2ObjectOpenHashMap<>());
            parameters.type = stage;

            ShaderTransformer.upgradeStorageQualifiers(transformer, parameters);
            transformer.rename("late", "fog");

            int direction = stage == ShaderType.VERTEX ? GLSLLexer.OUT : GLSLLexer.IN;
            assertTrue(transformer.findQualifiers(direction).containsKey("uv"));
            assertTrue(transformer.findQualifiers(direction).containsKey("fog"));
            assertTrue(transformer.findQualifiers(GLSLLexer.VARYING).isEmpty());
            assertTrue(transformer.findQualifiers(GLSLLexer.ATTRIBUTE).isEmpty());
            assertTrue(transformer.findQualifiers(GLSLLexer.UNIFORM).containsKey("scale"));
            if (stage == ShaderType.VERTEX) {
                assertTrue(transformer.findQualifiers(GLSLLexer.IN).containsKey("position"));
            }
        }
    }
}
