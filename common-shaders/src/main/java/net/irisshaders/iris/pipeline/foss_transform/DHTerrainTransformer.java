package net.irisshaders.iris.pipeline.foss_transform;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.taumc.glsl.Transformer;

import java.util.Map;

public final class DHTerrainTransformer {
    public static final String WATER_MATERIAL_UNIFORM = "iris_dhBackfaceWaterMaterial";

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
            injectVertexState(translationUnit);
        } else {
            translationUnit.injectVariable("uniform mat4 iris_ModelViewMatrix;");
            translationUnit.injectVariable("uniform mat4 iris_ProjectionMatrix;");
        }

        if (parameters.type == ShaderType.FRAGMENT && parameters.translucent) {
            ShaderTransformer.addIfNotExists(translationUnit, "depthtex1", "uniform sampler2D depthtex1;");
            translationUnit.injectVariable("uniform mat4 iris_VanillaProjectionInverse;");
            translationUnit.prependMain("""
                    {
                        float opaqueDepth = texelFetch(depthtex1, ivec2(gl_FragCoord.xy), 0).r;
                        if (opaqueDepth < 1.0) {
                            vec4 view = iris_VanillaProjectionInverse * vec4(0.0, 0.0, opaqueDepth * 2.0 - 1.0, 1.0);
                            vec4 clip = iris_ProjectionMatrix * view;
                            if (clip.z <= (gl_FragCoord.z * 2.0 - 1.0) * clip.w) discard;
                        }
                    }
                    """);
        }

        translationUnit.replaceExpression("gl_ModelViewProjectionMatrix", "(iris_ProjectionMatrix * iris_ModelViewMatrix)");
        ShaderTransformer.applyIntelHd4000Workaround(translationUnit);
    }

    static void patchWaterCulling(Map<ShaderType, Transformer> stages) {
        Transformer vertex = stages.get(ShaderType.VERTEX);
        Transformer fragment = stages.get(ShaderType.FRAGMENT);
        if (vertex == null || fragment == null) return;

        vertex.injectVariable("flat out int iris_dhVertexMaterial;");
        vertex.prependMain("iris_dhVertexMaterial = int(irisExtra.x);");
        String material = "iris_dhVertexMaterial";
        Transformer control = stages.get(ShaderType.TESS_CTRL);
        if (control != null) {
            control.injectVariable("flat in int " + material + "[];");
            control.injectVariable("flat out int iris_dhControlMaterial[];");
            control.prependMain("iris_dhControlMaterial[gl_InvocationID] = " + material + "[0];");
            material = "iris_dhControlMaterial";
        }
        Transformer evaluation = stages.get(ShaderType.TESS_EVALUATE);
        if (evaluation != null) {
            evaluation.injectVariable("flat in int " + material + "[];");
            evaluation.injectVariable("flat out int iris_dhEvalMaterial;");
            evaluation.prependMain("iris_dhEvalMaterial = " + material + "[0];");
            material = "iris_dhEvalMaterial";
        }
        Transformer geometry = stages.get(ShaderType.GEOM);
        if (geometry != null) {
            geometry.injectVariable("flat in int " + material + "[];");
            geometry.injectVariable("flat out int iris_dhGeometryMaterial;");
            geometry.rename("EmitVertex", "iris_emitDhVertex");
            geometry.injectFunction("void iris_emitDhVertex() { iris_dhGeometryMaterial = " + material + "[0]; EmitVertex(); }");
            material = "iris_dhGeometryMaterial";
        }
        fragment.injectVariable("flat in int " + material + ";");
        fragment.injectVariable("uniform int " + WATER_MATERIAL_UNIFORM + ";");
        fragment.prependMain("if (" + WATER_MATERIAL_UNIFORM + " != 0 && !gl_FrontFacing && "
                + material + " != " + WATER_MATERIAL_UNIFORM + ") discard;");
    }

    static void patchTextures(Map<ShaderType, Transformer> stages, boolean terrain) {
        Transformer fragment = stages.get(ShaderType.FRAGMENT);
        if (fragment == null) return;
        boolean sample = fragment.containsCall("dh_sampleTexture");
        if (!sample && !fragment.containsCall("dh_hasTexture")) return;

        fragment.mutateTree(tree -> {
            for (var declaration : tree.external_declaration()) {
                var function = declaration.function_definition();
                if (function == null) continue;
                String name = function.function_prototype().IDENTIFIER().getText();
                if (name.equals("dh_hasTexture") || name.equals("dh_sampleTexture")) return;
            }
            Transformer vertex = terrain && stages.size() == 2 ? stages.get(ShaderType.VERTEX) : null;
            injectTextureApi(vertex, fragment, sample);
        });
    }

    private static void injectTextureApi(Transformer vertex, Transformer fragment, boolean sample) {
        if (vertex == null) {
            fragment.injectFunction("bool dh_hasTexture() { return false; }");
            fragment.injectFunction("vec4 dh_sampleTexture() { return vec4(0.5, 0.5, 0.5, 0.0); }");
            return;
        }

        vertex.injectVariable("flat out uvec2 iris_dhTile;");
        vertex.prependMain("iris_dhTile = irisExtra.zw;");
        fragment.injectVariable("flat in uvec2 iris_dhTile;");
        fragment.injectVariable("uniform bool iris_dhAtlasReady;");
        if (sample) injectTextureSampling(vertex, fragment);
        fragment.injectFunction("""
                bool dh_hasTexture() {
                    return iris_dhAtlasReady && any(notEqual(iris_dhTile, uvec2(0u)));
                }
                """);
    }

    private static void injectTextureSampling(Transformer vertex, Transformer fragment) {
        vertex.injectVariable("out vec2 iris_dhUv;");
        vertex.prependMain("""
                {
                    vec3 grid = vec3(vPosition.xyz);
                    uint face = irisExtra.y;
                    if (face < 2u) {
                        iris_dhUv = vec2(grid.x, face == 0u ? -grid.z : grid.z);
                    } else {
                        float horizontal = face < 4u ? grid.x : grid.z;
                        iris_dhUv = vec2(face == 2u || face == 5u ? -horizontal : horizontal, -grid.y);
                    }
                }
                """);

        fragment.injectVariable("in vec2 iris_dhUv;");
        fragment.injectVariable("uniform sampler2D iris_dhBlockAtlas;");
        fragment.injectFunction("""
                vec4 dh_sampleTexture() {
                    if (!dh_hasTexture()) return vec4(0.5, 0.5, 0.5, 0.0);
                    vec2 scale = vec2(16.0) / vec2(textureSize(iris_dhBlockAtlas, 0));
                    vec2 uv = (vec2(iris_dhTile) + fract(iris_dhUv)) * scale;
                    return textureGrad(iris_dhBlockAtlas, uv, dFdx(iris_dhUv) * scale, dFdy(iris_dhUv) * scale);
                }
                """);
    }

    private static void injectVertexState(Transformer translationUnit) {
        translationUnit.injectVariable("vec3 _vert_position;");
        translationUnit.injectVariable("vec2 _vert_tex_light_coord;");
        translationUnit.injectVariable("int dhMaterialId;");
        translationUnit.injectVariable("vec4 _vert_color;");
        translationUnit.injectVariable("vec3 _vert_normal;");
        translationUnit.injectVariable("uniform float mircoOffset;");
        translationUnit.injectVariable("uniform vec3 modelOffset;");
        translationUnit.injectVariable("const vec3 irisNormals[6] = vec3[](vec3(0.0, -1.0, 0.0), vec3(0.0, 1.0, 0.0), vec3(0.0, 0.0, -1.0), vec3(0.0, 0.0, 1.0), vec3(-1.0, 0.0, 0.0), vec3(1.0, 0.0, 0.0));");
        translationUnit.injectFunction("""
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
                }
                """);
        ShaderTransformer.addIfNotExists(translationUnit, "vPosition", "layout(location = 0) in uvec4 vPosition;");
        ShaderTransformer.addIfNotExists(translationUnit, "iris_color", "layout(location = 1) in vec4 iris_color;");
        ShaderTransformer.addIfNotExists(translationUnit, "irisExtra", "layout(location = 2) in uvec4 irisExtra;");
        translationUnit.prependMain("_vert_init();");
    }
}
