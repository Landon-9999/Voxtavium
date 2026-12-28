package net.irisshaders.iris.pipeline.foss_transform;

import net.irisshaders.iris.pipeline.transform.parameter.SodiumParameters;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.taumc.glsl.Transformer;
import org.taumc.glsl.grammar.GLSLParser;
import org.taumc.glsl.shadowed.org.antlr.v4.runtime.CommonToken;

import java.util.Map;

import static net.irisshaders.iris.pipeline.foss_transform.ShaderTransformer.*;

public class SodiumTransformer {
    public static final int MID_TEXTURE_MAX_VALUE = 32768;
    public static final float MID_TEX_SCALE = 1.0f / MID_TEXTURE_MAX_VALUE;
    private static final String OVERLAY_DEPTH = "\n" + ShaderLoader.getShaderSource("sodium:include/chunk_overlay.glsl");

    public static void patchSodiumCore(Transformer translationUnit, SodiumParameters parameters) {
        translationUnit.rename("alphaTestRef", "iris_currentAlphaTest");
        translationUnit.rename("modelViewMatrix", "iris_ModelViewMatrix");
        translationUnit.rename("modelViewMatrixInverse", "iris_ModelViewMatrixInverse");
        translationUnit.rename("projectionMatrix", "iris_ProjectionMatrix");
        translationUnit.rename("projectionMatrixInverse", "iris_ProjectionMatrixInverse");
        translationUnit.rename("normalMatrix", "iris_NormalMatrix");
        translationUnit.rename("chunkOffset", "u_RegionOffset");
        translationUnit.injectVariable("uniform mat4 iris_LightmapTextureMatrix;");

        if (parameters.type == ShaderType.VERTEX) {
            addIfNotExists(translationUnit, "iris_ProjectionMatrix", "uniform mat4 iris_ProjectionMatrix;");
            // _draw_translation replaced with Chunks[_draw_id].offset.xyz
            translationUnit.replaceExpression("vaPosition", "_vert_position + _get_draw_translation(_draw_id)");
            translationUnit.replaceExpression("vaColor", "_vert_color");
            translationUnit.rename("vaNormal", "iris_Normal");
            translationUnit.replaceExpression("vaUV0", "_vert_tex_diffuse_coord");
            translationUnit.replaceExpression("vaUV1", "ivec2(0, 10)");
            translationUnit.replaceExpression("vaUV2", "_vert_tex_light_coord");

            translationUnit.replaceExpression("textureMatrix", "mat4(1.0f)");
            replaceMidTexCoord(translationUnit, MID_TEX_SCALE);

            translationUnit.prependMain("_vert_init();");
        }

        injectFragmentCompatibilityDefaults(translationUnit, parameters);
    }

    public static void patchSodium(Transformer translationUnit, SodiumParameters parameters) {
        commonPatch(translationUnit, parameters, false);
        injectFragmentCompatibilityDefaults(translationUnit, parameters);

        replaceMidTexCoord(translationUnit, MID_TEX_SCALE);

        translationUnit.replaceExpression("gl_TextureMatrix[0]", "mat4(1.0f)");
        translationUnit.replaceExpression("gl_TextureMatrix[1]", "iris_LightmapTextureMatrix");
        translationUnit.injectFunction("uniform mat4 iris_LightmapTextureMatrix;");
        translationUnit.rename("gl_ProjectionMatrix", "iris_ProjectionMatrix");

        if (parameters.type == ShaderType.VERTEX) {

            translationUnit.rename("gl_MultiTexCoord2", "gl_MultiTexCoord1");
            translationUnit.replaceExpression("gl_MultiTexCoord0", "vec4(_vert_tex_diffuse_coord, 0.0f, 1.0f)");
            translationUnit.replaceExpression("gl_MultiTexCoord1", "vec4(_vert_tex_light_coord, 0.0f, 1.0f)");

            patchMultiTexCoord3(translationUnit, parameters);

            // gl_MultiTexCoord0 and gl_MultiTexCoord1 are the only valid inputs (with
            // gl_MultiTexCoord2 and gl_MultiTexCoord3 as aliases), other texture
            // coordinates are not valid inputs.
            replaceGlMultiTexCoordBounded(translationUnit, 4, 7);
        }

        translationUnit.rename("gl_Color", "_vert_color");

        if (parameters.type == ShaderType.VERTEX) {
            translationUnit.rename("gl_Normal", "iris_Normal");
            translationUnit.injectVariable("in vec3 iris_Normal;");
        }

        // TODO: Should probably add the normal matrix as a proper uniform that's
        // computed on the CPU-side of things
        translationUnit.replaceExpression("gl_NormalMatrix",
                "iris_NormalMatrix");
        translationUnit.injectVariable("uniform mat3 iris_NormalMatrix;");

        translationUnit.injectVariable("uniform mat4 iris_ModelViewMatrixInverse;");

        translationUnit.injectVariable("uniform mat4 iris_ProjectionMatrixInverse;");

        // TODO: All of the transformed variants of the input matrices, preferably
        // computed on the CPU side...
        translationUnit.rename("gl_ModelViewMatrix", "iris_ModelViewMatrix");
        translationUnit.rename("gl_ModelViewMatrixInverse", "iris_ModelViewMatrixInverse");
        translationUnit.rename("gl_ProjectionMatrixInverse", "iris_ProjectionMatrixInverse");

        if (parameters.type == ShaderType.VERTEX) {
            // TODO: Vaporwave-Shaderpack expects that vertex positions will be aligned to
            // chunks.
            if (translationUnit.containsCall("ftransform")) {
                translationUnit.injectFunction("vec4 ftransform() { return gl_ModelViewProjectionMatrix * gl_Vertex; }");
            }
            translationUnit.injectFunction(
                    "uniform mat4 iris_ProjectionMatrix;");
            translationUnit.injectFunction(
                    "uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectFunction(
                    "uniform vec3 u_RegionOffset;");
            translationUnit.injectFunction(
                    // _draw_translation replaced with Chunks[_draw_id].offset.xyz
                    "vec4 getVertexPosition() { return vec4(_vert_position + u_RegionOffset + _get_draw_translation(_draw_id), 1.0f); }");
            translationUnit.replaceExpression("gl_Vertex", "getVertexPosition()");

            // inject here so that _vert_position is available to the above. (injections
            // inject in reverse order if performed piece-wise but in correct order if
            // performed as an array of injections)
            translationUnit.prependMain("_vert_init();");
        } else {
            translationUnit.injectVariable(
                    "uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectFunction(
                    "uniform mat4 iris_ProjectionMatrix;");
        }

        translationUnit.replaceExpression("gl_ModelViewProjectionMatrix",
                "(iris_ProjectionMatrix * iris_ModelViewMatrix)");

        applyIntelHd4000Workaround(translationUnit);
    }

    static void patchOverlayDepth(Map<ShaderType, Transformer> stages, Map<ShaderType, String> headers) {
        var vertex = stages.get(ShaderType.VERTEX);
        if (vertex == null) return;
        var control = stages.get(ShaderType.TESS_CTRL);
        var evaluation = stages.get(ShaderType.TESS_EVALUATE);
        var geometry = stages.get(ShaderType.GEOM);
        var fragment = stages.get(ShaderType.FRAGMENT);
        boolean writesDepth = fragment != null && canBiasFragmentDepth(fragment);
        ShaderType depthStage = writesDepth ? ShaderType.FRAGMENT : geometry != null ? ShaderType.GEOM
                : evaluation != null ? ShaderType.TESS_EVALUATE : ShaderType.VERTEX;
        headers.put(depthStage, headers.get(depthStage) + OVERLAY_DEPTH);

        String scale = "celeritas_overlayDepthScale(iris_ProjectionMatrix)";
        if (depthStage == ShaderType.VERTEX) {
            afterMain(vertex, applyClipBias(scale) + ";");
            return;
        }

        vertex.injectVariable("flat out float celeritas_vertexDepthScale;");
        afterMain(vertex, "celeritas_vertexDepthScale = " + scale + ";");
        scale = "celeritas_vertexDepthScale";
        if (control != null) {
            control.injectVariable("flat in float " + scale + "[];");
            control.injectVariable("flat out float celeritas_controlDepthScale[];");
            control.prependMain("celeritas_controlDepthScale[gl_InvocationID] = " + scale + "[0];");
            scale = "celeritas_controlDepthScale";
        }
        if (evaluation != null) {
            evaluation.injectVariable("flat in float " + scale + "[];");
            if (depthStage == ShaderType.TESS_EVALUATE) {
                afterMain(evaluation, applyClipBias(scale + "[0]") + ";");
                return;
            }
            evaluation.injectVariable("flat out float celeritas_evalDepthScale;");
            evaluation.prependMain("celeritas_evalDepthScale = " + scale + "[0];");
            scale = "celeritas_evalDepthScale";
        }
        if (geometry != null) {
            geometry.injectVariable("flat in float " + scale + "[];");
            String update = writesDepth ? "celeritas_geometryDepthScale = " + scale + "[0]"
                    : applyClipBias(scale + "[0]");
            geometry.renameFunctionCall("EmitVertex", "celeritas_emitVertex");
            geometry.renameFunctionCall("EmitStreamVertex", "celeritas_emitStreamVertex");
            headers.put(ShaderType.GEOM, headers.get(ShaderType.GEOM)
                    + "\n#define celeritas_emitVertex() (" + update + ", EmitVertex())"
                    + "\n#define celeritas_emitStreamVertex(s) (" + update + ", EmitStreamVertex(s))\n");
            if (!writesDepth) return;
            geometry.injectVariable("flat out float celeritas_geometryDepthScale;");
            scale = "celeritas_geometryDepthScale";
        }
        fragment.injectVariable("flat in float " + scale + ";");
        afterMain(fragment, "gl_FragDepth -= 0.5 * gl_DepthRange.diff * celeritas_overlayDepthBias("
                + scale + ", gl_FragCoord.w);");
    }

    private static String applyClipBias(String scale) {
        return "gl_Position.z -= celeritas_overlayClipBias(" + scale + ", gl_Position.w)";
    }

    private static boolean canBiasFragmentDepth(Transformer fragment) {
        if (!fragment.containsCall("gl_FragDepth") || !fragment.hasAssigment("gl_FragDepth")) return false;
        boolean[] writesDepth = {true};
        fragment.mutateTree(tree -> {
            for (var external : tree.external_declaration()) {
                var declaration = external.declaration();
                if (declaration == null) continue;
                var list = declaration.init_declarator_list();
                var qualifiers = list == null ? declaration.type_qualifier()
                        : list.single_declaration().fully_specified_type().type_qualifier();
                if (qualifiers == null) continue;
                for (var qualifier : qualifiers.single_type_qualifier()) {
                    var layout = qualifier.layout_qualifier();
                    if (layout == null) continue;
                    for (var id : layout.layout_qualifier_id_list().layout_qualifier_id()) {
                        if (id.IDENTIFIER() == null) continue;
                        switch (id.IDENTIFIER().getText()) {
                            case "early_fragment_tests", "depth_unchanged" -> {
                                writesDepth[0] = false;
                                return;
                            }
                            case "depth_greater" -> ((CommonToken) id.IDENTIFIER().getSymbol()).setText("depth_any");
                        }
                    }
                }
            }
        });
        return writesDepth[0];
    }

    private static void afterMain(Transformer stage, String statement) {
        stage.rename("main", "celeritas_terrain_main");
        stage.injectAtEnd("void main() { celeritas_terrain_main(); " + statement + " }");
    }

    private static void injectFragmentCompatibilityDefaults(Transformer translationUnit, SodiumParameters parameters) {
        if (parameters.type != ShaderType.FRAGMENT || !hasMainStatements(translationUnit)) {
            return;
        }

        // Some packs guard Distant Horizons helper variables with DH-specific macros, but still read them
        // from the regular terrain/water path. Keep those packs compiling when DH is absent on 1.12.
        if (!translationUnit.hasVariable("old_d")) {
            translationUnit.prependMain("float old_d = gl_FragCoord.z;");
        }

        if (!translationUnit.hasVariable("border_fog_amount")) {
            translationUnit.prependMain("float border_fog_amount = 0.0;");
        }
    }

    private static boolean hasMainStatements(Transformer translationUnit) {
        boolean[] result = {false};
        translationUnit.mutateTree(tree -> {
            for (GLSLParser.External_declarationContext declaration : tree.external_declaration()) {
                GLSLParser.Function_definitionContext definition = declaration.function_definition();
                if (definition != null
                        && "main".equals(definition.function_prototype().IDENTIFIER().getText())
                        && definition.compound_statement_no_new_scope().statement_list() != null) {
                    result[0] = true;
                    return;
                }
            }
        });
        return result[0];
    }
}
