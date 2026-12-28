package net.irisshaders.iris.pipeline.foss_transform;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.parameter.ComputeParameters;
import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import net.irisshaders.iris.pipeline.transform.parameter.SodiumParameters;
import net.irisshaders.iris.pipeline.transform.parameter.TextureStageParameters;
import net.irisshaders.iris.pipeline.transform.parameter.VanillaParameters;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.Transformer;
import org.taumc.glsl.grammar.GLSLParser;
import org.taumc.glsl.shadowed.org.antlr.v4.runtime.Token;
import org.taumc.celeritas.impl.shaders.ShaderSourceTransformer;

import java.util.Map;
import java.util.EnumMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public class TransformPatcherBridge {
    public static final Executor EXECUTOR = createExecutor();

    private static Executor createExecutor() {
        int threads = Runtime.getRuntime().availableProcessors();
        AtomicInteger threadCounter = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), runnable -> {
                    Thread thread = new Thread(runnable, "Iris Shader Transform #" + threadCounter.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    private static final Pattern GLSL_VERSION = Pattern.compile("(?m)^\\s*#version\\s+(\\d+)[^\\r\\n]*");
    private static final Pattern FLAT_VARYING = Pattern.compile("\\bflat\\s+varying\\b");

    public static String normalizeLegacyShaderSource(String source, ShaderType shaderType, boolean renameTextureSampler) {
        if (source == null) {
            return null;
        }
        if (renameTextureSampler) {
            source = patchTextureSampler(source);
        }
        Matcher version = GLSL_VERSION.matcher(source);
        if (version.find() && Integer.parseInt(version.group(1)) < 150) {
            source = version.replaceFirst("#version " + Math.max(130, Integer.parseInt(version.group(1))));
        }
        if (shaderType == ShaderType.VERTEX) {
            source = FLAT_VARYING.matcher(source).replaceAll("flat out");
        } else if (shaderType == ShaderType.FRAGMENT) {
            source = FLAT_VARYING.matcher(source).replaceAll("flat in");
        }
        return source
                .replace("texture2DGradARB", "textureGrad")
                .replace("texelFetch2D", "texelFetch")
                .replace("texture2DLod", "textureLod");
    }

    private static final Map<String, String> FIXED_FUNCTION_VERTEX_INPUTS = Map.of(
            "vaPosition", "gl_Vertex.xyz", "vaNormal", "gl_Normal", "vaColor", "gl_Color",
            "vaUV0", "gl_MultiTexCoord0.xy", "vaUV2", "ivec2(gl_MultiTexCoord1.xy)",
            "modelViewMatrix", "gl_ModelViewMatrix", "projectionMatrix", "gl_ProjectionMatrix",
            "normalMatrix", "gl_NormalMatrix", "textureMatrix", "gl_TextureMatrix[0]",
            "mc_chunkFade", "(-1.0)");

    private static String compatibilityProfile(String source) {
        Matcher version = GLSL_VERSION.matcher(source);
        return version.find() && Integer.parseInt(version.group(1)) >= 150
                ? version.replaceFirst("#version $1 compatibility") : source;
    }

    public static String patchLegacyFixedFunctionInputs(String source, ShaderType stage, boolean entityShadow,
            Map<Tri<String, TextureType, TextureStage>, String> textureMap) {
        if (source == null) return null;
        source = compatibilityProfile(source);
        boolean vertexInputs = stage == ShaderType.VERTEX && FIXED_FUNCTION_VERTEX_INPUTS.keySet().stream().anyMatch(source::contains);
        boolean customTextures = false;
        for (var texture : textureMap.keySet()) {
            if (texture.third() == TextureStage.GBUFFERS_AND_SHADOW && source.contains(texture.first())) {
                customTextures = true;
                break;
            }
        }
        if (!vertexInputs && !customTextures) return source;

        var parsed = ShaderParser.parseShader(source);
        var transformer = new ShaderSourceTransformer(parsed.full());
        if (vertexInputs) patchVertexInputs(transformer, source, entityShadow);
        if (customTextures) ShaderTransformer.patchCustomTextures(transformer, textureMap, TextureStage.GBUFFERS_AND_SHADOW);
        String header = ShaderTransformer.getFormattedShader(parsed.pre(), "").trim();
        return ShaderTransformer.getFormattedShader(parsed.full(), header);
    }

    private static void patchVertexInputs(Transformer transformer, String source, boolean entityShadow) {
        boolean posedPosition = entityShadow && source.contains("vaPosition");
        for (var input : FIXED_FUNCTION_VERTEX_INPUTS.entrySet()) {
            if (source.contains(input.getKey())) {
                transformer.removeVariable(input.getKey());
                String replacement = input.getValue();
                if (posedPosition && input.getKey().equals("vaPosition")) {
                    ShaderTransformer.addIfNotExistsType(transformer, "shadowModelViewInverse", "uniform mat4");
                    replacement = "(shadowModelViewInverse * (gl_ModelViewMatrix * gl_Vertex)).xyz";
                } else if (posedPosition && input.getKey().equals("modelViewMatrix")) {
                    ShaderTransformer.addIfNotExistsType(transformer, "shadowModelView", "uniform mat4");
                    replacement = "shadowModelView";
                }
                transformer.replaceExpression(input.getKey(), replacement);
            }
        }
    }

    public static String patchLegacyEntityOutlineFragment(String source) {
        source = compatibilityProfile(source);
        var parsed = ShaderParser.parseShader(source);
        String output = outlineColorOutput(parsed);
        for (var external : parsed.full().external_declaration()) {
            var function = external.function_definition();
            if (function == null) continue;
            Token name = function.function_prototype().IDENTIFIER().getSymbol();
            if (!"main".equals(name.getText())) continue;
            int start = source.offsetByCodePoints(0, name.getStartIndex());
            String helper = "celeritas_outline_fragment";
            while (source.contains(helper)) helper += "_";
            return new StringBuilder(source.length() + 128)
                    .append(source, 0, start).append(helper).append(source, start + 4, source.length())
                    .append("\nvoid main() {\n    ").append(helper).append("();\n    ")
                    .append(output).append(".rgb = gl_TextureEnvColor[0].rgb;\n}\n").toString();
        }
        throw new IllegalArgumentException("Outline fragment has no main function");
    }

    private static String outlineColorOutput(ShaderParser.ParsedShader parsed) {
        String explicit = null;
        String implicit = null;
        int outputCount = 0;
        for (var external : parsed.full().external_declaration()) {
            var declaration = external.declaration();
            if (declaration == null) continue;
            var list = declaration.init_declarator_list();
            var first = list == null ? null : list.single_declaration();
            var type = first == null ? null : first.fully_specified_type();
            var qualifiers = type == null ? declaration.type_qualifier() : type.type_qualifier();
            if (qualifiers == null || qualifiers.single_type_qualifier().stream().noneMatch(
                    q -> q.storage_qualifier() != null && q.storage_qualifier().OUT() != null)) continue;
            if (first == null) throw new IllegalArgumentException("Unsupported outline output declaration");
            outputCount += 1 + list.typeless_declaration().size();
            int location = -1;
            for (var qualifier : qualifiers.single_type_qualifier()) {
                var layout = qualifier.layout_qualifier();
                if (layout == null) continue;
                for (var id : layout.layout_qualifier_id_list().layout_qualifier_id()) {
                    if (id.IDENTIFIER() == null || !"location".equals(id.IDENTIFIER().getText())
                            || id.constant_expression() == null || location != -1) {
                        throw new IllegalArgumentException("Unsupported outline output layout: " + layout.getText());
                    }
                    location = Integer.decode(id.constant_expression().getText());
                    if (location < 0) throw new IllegalArgumentException("Negative outline output location");
                }
            }
            if (location > 0) continue;
            var variable = first.typeless_declaration();
            String name = "vec4".equals(type.type_specifier().getText()) && variable != null
                    && variable.array_specifier() == null ? variable.IDENTIFIER().getText() : null;
            if (location == 0) {
                if (explicit != null || name == null || !list.typeless_declaration().isEmpty()) {
                    throw new IllegalArgumentException("Unsupported outline output at location zero");
                }
                explicit = name;
            } else {
                implicit = name;
            }
        }

        boolean color = false, data = false, dataZero = false;
        var tokens = parsed.parser().getTokenStream();
        tokens.seek(0);
        for (; tokens.LA(1) != Token.EOF; tokens.consume()) {
            if (tokens.LA(1) != GLSLParser.IDENTIFIER) continue;
            switch (tokens.LT(1).getText()) {
                case "gl_FragColor" -> color = true;
                case "gl_FragData" -> {
                    data = true;
                    dataZero |= tokens.LA(2) == GLSLParser.LEFT_BRACKET && "0".equals(tokens.LT(3).getText())
                            && tokens.LA(4) == GLSLParser.RIGHT_BRACKET;
                }
            }
        }
        if (outputCount == 0) {
            if (color && !data) return "gl_FragColor";
            if (dataZero && !color) return "gl_FragData[0]";
        } else if (!color && !data) {
            if (explicit != null) return explicit;
            if (outputCount == 1 && implicit != null) return implicit;
        }
        throw new IllegalArgumentException("No unambiguous vec4 outline output at location zero");
    }

    public static Map<ShaderType, String> patchLegacyShadowProgram(String vertex, String geometry, String fragment) {
        Map<ShaderType, String> sources = new EnumMap<>(ShaderType.class);
        sources.put(ShaderType.VERTEX, vertex);
        sources.put(ShaderType.GEOMETRY, geometry);
        sources.put(ShaderType.FRAGMENT, fragment);
        Map<ShaderType, Transformer> trees = new EnumMap<>(ShaderType.class);
        Map<ShaderType, String> headers = new EnumMap<>(ShaderType.class);
        sources.forEach((type, source) -> {
            if (source != null) {
                var parsed = ShaderParser.parseShader(source);
                trees.put(type, new ShaderSourceTransformer(parsed.full()));
                headers.put(type, ShaderTransformer.getFormattedShader(parsed.pre(), "").trim());
            }
        });
        CompTransformer.transformGrouped(trees, false);
        trees.forEach((type, tree) -> tree.mutateTree(
                root -> sources.put(type, ShaderTransformer.getFormattedShader(root, headers.get(type)))));
        return sources;
    }

    public static String patchTextureSampler(String source) {
        return ShaderTransformer.replaceTexture(source);
    }

    public static String patchAlphaTest(String source, AlphaTest alpha) {
        if (alpha.equals(AlphaTest.ALWAYS)) {
            return source;
        }

        var parsedShader = ShaderParser.parseShader(source);
        var transformer = new ShaderSourceTransformer(parsedShader.full());
        String output = findAlphaOutput(transformer);
        if (output == null && (alpha.function() != AlphaTestFunction.NEVER || alpha == AlphaTests.VERTEX_ALPHA)) {
            return source;
        }
        transformer.appendMain(alpha.toExpression(
                output + ".a",
                Float.toString(alpha.reference()),
                ""));

        String[] result = new String[1];
        String header = ShaderTransformer.getFormattedShader(parsedShader.pre(), "").trim();
        transformer.mutateTree(tree -> result[0] = ShaderTransformer.getFormattedShader(tree, header));
        return result[0];
    }

    private static String findAlphaOutput(Transformer transformer) {
        if (transformer.containsCall("gl_FragData")) {
            return "gl_FragData[0]";
        }
        if (transformer.containsCall("gl_FragColor")) {
            return "gl_FragColor";
        }
        return null;
    }

    private static Map<ShaderType, String> transform(String name, Map<ShaderType, String> sources,
                                                     Parameters parameters) {
        return ShaderTransformer.transform(name, sources, parameters);
    }

    private static Map<ShaderType, String> transformCompute(String name, String compute,
                                                          Parameters parameters) {
        return ShaderTransformer.transformCompute(name, compute, parameters);
    }

    public static Map<ShaderType, String> patchVanilla(
            String name, Map<ShaderType, String> sources,
            AlphaTest alpha, boolean isLines,
            boolean hasChunkOffset,
            ShaderAttributeInputs inputs,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return transform(name,sources,
                new VanillaParameters(Patch.VANILLA, textureMap, alpha, isLines, hasChunkOffset, inputs, sources.containsKey(ShaderType.GEOM), sources.containsKey(ShaderType.TESS_CTRL) || sources.containsKey(ShaderType.TESS_EVALUATE)));
    }


    public static Map<ShaderType, String> patchDHTerrain(
            String name, Map<ShaderType, String> sources,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap,
            boolean translucent) {
        return transform(name, sources, new DHParameters(Patch.DH_TERRAIN, textureMap, translucent));
    }


    public static Map<ShaderType, String> patchDHGeneric(
            String name, Map<ShaderType, String> sources,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return transform(name, sources, new DHParameters(Patch.DH_GENERIC, textureMap, false));
    }

    public static Map<ShaderType, String> patchSodium(String name, Map<ShaderType, String> sources,
                                                      AlphaTest alpha, ShaderAttributeInputs inputs,
                                                      Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap, TerrainRenderPass pass) {
        var parameters = new SodiumParameters(Patch.SODIUM, textureMap, alpha, inputs, pass.vertexType());
        parameters.chunkFadeEnabled = pass.chunkFadeDurationMs() > 0;
        return transform(name, sources, parameters);
    }

    public static Map<ShaderType, String> patchComposite(
            String name, Map<ShaderType, String> sources,
            TextureStage stage,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return transform(name, sources, new TextureStageParameters(Patch.COMPOSITE, stage, textureMap));
    }

    public static String patchCompute(
            String name, String compute,
            TextureStage stage,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return transformCompute(name, compute, new ComputeParameters(Patch.COMPUTE, stage, textureMap))
                .getOrDefault(ShaderType.COMPUTE, null);
    }
}
