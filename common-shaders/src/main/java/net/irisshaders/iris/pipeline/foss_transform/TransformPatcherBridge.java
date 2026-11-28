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

    private static final Map<String, String> LINE_VERTEX_INPUTS = Map.of(
            "vaPosition", "gl_Vertex.xyz", "vaNormal", "gl_Normal", "vaColor", "gl_Color",
            "vaUV0", "gl_MultiTexCoord0.xy", "vaUV2", "ivec2(gl_MultiTexCoord1.xy)",
            "modelViewMatrix", "gl_ModelViewMatrix", "projectionMatrix", "gl_ProjectionMatrix",
            "normalMatrix", "gl_NormalMatrix");

    public static String patchLegacyLineSource(String source, ShaderType stage) {
        if (source == null) return null;
        Matcher version = GLSL_VERSION.matcher(source);
        if (version.find() && Integer.parseInt(version.group(1)) >= 150) {
            source = version.replaceFirst("#version $1 compatibility");
        }
        if (stage != ShaderType.VERTEX || LINE_VERTEX_INPUTS.keySet().stream().noneMatch(source::contains)) {
            return source;
        }
        var parsed = ShaderParser.parseShader(source);
        var transformer = new ShaderSourceTransformer(parsed.full());
        for (var input : LINE_VERTEX_INPUTS.entrySet()) {
            if (source.contains(input.getKey())) {
                transformer.removeVariable(input.getKey());
                transformer.replaceExpression(input.getKey(), input.getValue());
            }
        }
        String header = ShaderTransformer.getFormattedShader(parsed.pre(), "").trim();
        String[] result = new String[1];
        transformer.mutateTree(tree -> result[0] = ShaderTransformer.getFormattedShader(tree, header));
        return result[0];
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
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return patchDHTerrain(name, sources, textureMap, false);
    }

    public static Map<ShaderType, String> patchDHTerrain(
            String name, Map<ShaderType, String> sources,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap,
            boolean normalizeLegacyWaterTint) {
        return transform(name, sources,
                new DHParameters(Patch.DH_TERRAIN, textureMap, normalizeLegacyWaterTint));
    }


    public static Map<ShaderType, String> patchDHGeneric(
            String name, Map<ShaderType, String> sources,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        return transform(name, sources,
                new DHParameters(Patch.DH_GENERIC, textureMap, false));
    }

    public static Map<ShaderType, String> patchSodium(String name, Map<ShaderType, String> sources,
                                                      AlphaTest alpha, ShaderAttributeInputs inputs,
                                                      Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap, TerrainRenderPass pass) {
        return transform(name, sources,
                new SodiumParameters(Patch.SODIUM, textureMap, alpha, inputs, pass.vertexType()));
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
