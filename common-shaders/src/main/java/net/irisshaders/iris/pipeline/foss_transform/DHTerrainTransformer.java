package net.irisshaders.iris.pipeline.foss_transform;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.taumc.glsl.Transformer;

public final class DHTerrainTransformer {
    private DHTerrainTransformer() {
    }

    public static void patch(Transformer translationUnit, DHParameters parameters, boolean core) {
        ShaderTransformer.commonPatch(translationUnit, parameters, core);

        translationUnit.replaceExpression("gl_TextureMatrix[0]", "mat4(1.0f)");
        translationUnit.replaceExpression("gl_TextureMatrix[1]", "mat4(1.0f)");
        translationUnit.rename("gl_ProjectionMatrix", "iris_ProjectionMatrix");

        if (parameters.type == ShaderType.VERTEX) {
            translationUnit.rename("gl_MultiTexCoord2", "gl_MultiTexCoord1");
            translationUnit.replaceExpression("gl_MultiTexCoord0", "vec4(0.0, 0.0, 0.0, 1.0)");
            translationUnit.replaceExpression("gl_MultiTexCoord1", "vec4(_vert_tex_light_coord, 0.0, 1.0)");
            ShaderTransformer.replaceGlMultiTexCoordBounded(translationUnit, 4, 7);
        }

        translationUnit.rename("gl_Color", "_vert_color");
        if (parameters.type == ShaderType.VERTEX) {
            translationUnit.rename("gl_Normal", "_vert_normal");
        }
        translationUnit.replaceExpression("gl_NormalMatrix", "iris_NormalMatrix");
        translationUnit.injectVariable("uniform mat3 iris_NormalMatrix;");
        translationUnit.injectVariable("uniform mat4 iris_ModelViewMatrixInverse;");
        translationUnit.injectVariable("uniform mat4 iris_ProjectionMatrixInverse;");
        translationUnit.rename("gl_ModelViewMatrix", "iris_ModelViewMatrix");
        translationUnit.rename("gl_ModelViewMatrixInverse", "iris_ModelViewMatrixInverse");
        translationUnit.rename("gl_ProjectionMatrixInverse", "iris_ProjectionMatrixInverse");

        if (parameters.type == ShaderType.VERTEX) {
            if (translationUnit.containsCall("ftransform")) {
                translationUnit.injectFunction("vec4 ftransform() { return gl_ModelViewProjectionMatrix * gl_Vertex; }");
            }
            translationUnit.injectFunction("uniform mat4 iris_ProjectionMatrix;");
            translationUnit.injectFunction("uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectFunction("vec4 getVertexPosition() { return vec4(modelOffset + _vert_position, 1.0); }");
            translationUnit.replaceExpression("gl_Vertex", "getVertexPosition()");
            injectVertexState(translationUnit, parameters);
        } else {
            translationUnit.injectVariable("uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectVariable("uniform mat4 iris_ProjectionMatrix;");
        }

        translationUnit.replaceExpression("gl_ModelViewProjectionMatrix", "(iris_ProjectionMatrix * iris_ModelViewMatrix)");
        ShaderTransformer.applyIntelHd4000Workaround(translationUnit);
    }

    private static void injectVertexState(Transformer translationUnit, DHParameters parameters) {
        translationUnit.injectVariable("vec3 _vert_position;");
        translationUnit.injectVariable("vec2 _vert_tex_light_coord;");
        translationUnit.injectVariable("int dhMaterialId;");
        translationUnit.injectVariable("vec4 _vert_color;");
        translationUnit.injectVariable("vec3 _vert_normal;");
        translationUnit.injectVariable("uniform float mircoOffset;");
        translationUnit.injectVariable("uniform vec3 modelOffset;");
        if (parameters.normalizeLegacyWaterTint) {
            translationUnit.injectVariable("uniform vec3 dhWaterColorScale;");
        }
        translationUnit.injectVariable("const vec3 irisNormals[6] = vec3[](vec3(0.0, -1.0, 0.0), vec3(0.0, 1.0, 0.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, 1.0), vec3(-1.0, 0.0, 0.0), vec3(1.0, 0.0, 0.0));");
        String waterTintNormalization = parameters.normalizeLegacyWaterTint
                ? "_vert_color.rgb = dhMaterialId == 12 ? clamp(iris_color.rgb / dhWaterColorScale, 0.0, 1.0) : iris_color.rgb;"
                : "";
        translationUnit.injectFunction(("""
                void _vert_init() {
                    uint meta = vPosition.a;
                    uint micro = (meta & 0xFF00u) >> 8u;
                    float mx = (micro & 1u) != 0u ? mircoOffset : 0.0;
                    mx = (micro & 2u) != 0u ? -mx : mx;
                    float my = (micro & 4u) != 0u ? mircoOffset : 0.0;
                    my = (micro & 8u) != 0u ? -my : my;
                    float mz = (micro & 16u) != 0u ? mircoOffset : 0.0;
                    mz = (micro & 32u) != 0u ? -mz : mz;
                    uint lights = meta & 0xFFu;
                    _vert_position = vPosition.xyz + vec3(mx, 0.0, mz);
                    _vert_normal = irisNormals[int(irisExtra.y)];
                    dhMaterialId = int(irisExtra.x);
                    _vert_tex_light_coord = vec2((float(lights / 16u) + 0.5) / 16.0, (mod(float(lights), 16.0) + 0.5) / 16.0);
                    _vert_color = iris_color;
                    %s
                }
                """).formatted(waterTintNormalization));
        ShaderTransformer.addIfNotExists(translationUnit, "vPosition", "layout(location = 0) in uvec4 vPosition;");
        ShaderTransformer.addIfNotExists(translationUnit, "iris_color", "layout(location = 1) in vec4 iris_color;");
        ShaderTransformer.addIfNotExists(translationUnit, "irisExtra", "layout(location = 2) in uvec4 irisExtra;");
        translationUnit.prependMain("_vert_init();");
    }
}
