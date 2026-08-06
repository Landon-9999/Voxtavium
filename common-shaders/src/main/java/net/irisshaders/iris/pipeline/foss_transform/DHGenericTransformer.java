package net.irisshaders.iris.pipeline.foss_transform;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.taumc.glsl.Transformer;

public final class DHGenericTransformer {
    private DHGenericTransformer() {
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
            translationUnit.injectFunction("vec4 getVertexPosition() { return vec4(_vert_position, 1.0); }");
            translationUnit.replaceExpression("gl_Vertex", "getVertexPosition()");
            injectVertexState(translationUnit);
        } else {
            translationUnit.injectVariable("uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectVariable("uniform mat4 iris_ProjectionMatrix;");
        }

        translationUnit.replaceExpression("gl_ModelViewProjectionMatrix", "(iris_ProjectionMatrix * iris_ModelViewMatrix)");
        ShaderTransformer.applyIntelHd4000Workaround(translationUnit);
    }

    private static void injectVertexState(Transformer translationUnit) {
        translationUnit.injectVariable("vec3 _vert_position;");
        translationUnit.injectVariable("vec2 _vert_tex_light_coord;");
        translationUnit.injectVariable("int dhMaterialId;");
        translationUnit.injectVariable("vec4 _vert_color;");
        translationUnit.injectVariable("vec3 _vert_normal;");
        translationUnit.injectVariable("uniform ivec3 uOffsetChunk;");
        translationUnit.injectVariable("uniform vec3 uOffsetSubChunk;");
        translationUnit.injectVariable("uniform ivec3 uCameraPosChunk;");
        translationUnit.injectVariable("uniform vec3 uCameraPosSubChunk;");
        translationUnit.injectVariable("uniform int uSkyLight;");
        translationUnit.injectVariable("uniform int uBlockLight;");
        translationUnit.injectVariable("const vec3 irisNormals[6] = vec3[](vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, 1.0), vec3(-1.0, 0.0, 0.0), vec3(1.0, 0.0, 0.0), vec3(0.0, -1.0, 0.0), vec3(0.0, 1.0, 0.0));");
        translationUnit.injectFunction("""
                void _vert_init() {
                    vec3 trans = (aTranslateChunk + uOffsetChunk - uCameraPosChunk) * 16.0;
                    trans += aTranslateSubChunk + uOffsetSubChunk - uCameraPosSubChunk;
                    mat4 transform = mat4(
                        aScale.x, 0.0, 0.0, 0.0,
                        0.0, aScale.y, 0.0, 0.0,
                        0.0, 0.0, aScale.z, 0.0,
                        trans.x, trans.y, trans.z, 1.0);
                    _vert_position = (transform * vec4(vPosition, 1.0)).xyz;
                    _vert_normal = irisNormals[int(floor(float(gl_VertexID) / 4.0))];
                    _vert_tex_light_coord = vec2((float(uBlockLight) + 0.5) / 16.0, (float(uSkyLight) + 0.5) / 16.0);
                    dhMaterialId = aMaterial;
                    _vert_color = iris_color;
                }
                """);
        ShaderTransformer.addIfNotExists(translationUnit, "iris_color", "layout(location = 1) in vec4 iris_color;");
        ShaderTransformer.addIfNotExists(translationUnit, "aScale", "layout(location = 2) in vec3 aScale;");
        ShaderTransformer.addIfNotExists(translationUnit, "aTranslateChunk", "layout(location = 3) in ivec3 aTranslateChunk;");
        ShaderTransformer.addIfNotExists(translationUnit, "aTranslateSubChunk", "layout(location = 4) in vec3 aTranslateSubChunk;");
        ShaderTransformer.addIfNotExists(translationUnit, "aMaterial", "layout(location = 5) in int aMaterial;");
        ShaderTransformer.addIfNotExists(translationUnit, "vPosition", "layout(location = 0) in vec3 vPosition;");
        translationUnit.prependMain("_vert_init();");
    }
}
