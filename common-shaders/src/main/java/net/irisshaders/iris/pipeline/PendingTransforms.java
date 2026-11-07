package net.irisshaders.iris.pipeline;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.foss_transform.TransformPatcherBridge;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public class PendingTransforms {
    private record Key(Object source, TextureStage stage) {}

    private final Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap;
    private final Map<Key, CompletableFuture<Map<ShaderType, String>>> composites = new HashMap<>();
    private final Map<Key, CompletableFuture<String>> computes = new HashMap<>();

    public PendingTransforms(Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
        this.textureMap = textureMap;
    }

    public void submit(ProgramSource[] sources, TextureStage stage) {
        for (ProgramSource source : sources) {
            submit(source, stage);
        }
    }

    public void submit(Optional<ProgramSource> source, TextureStage stage) {
        source.ifPresent(s -> submit(s, stage));
    }

    public void submit(ProgramSource source, TextureStage stage) {
        if (source != null && source.isValid()) {
            composites.computeIfAbsent(new Key(source, stage), key -> CompletableFuture.supplyAsync(
                    () -> transformComposite(source, stage), TransformPatcherBridge.EXECUTOR));
        }
    }

    public void submitComputes(ComputeSource[][] sources, TextureStage stage) {
        for (ComputeSource[] group : sources) {
            if (group != null) {
                submitComputes(group, stage);
            }
        }
    }

    public void submitComputes(ComputeSource[] sources, TextureStage stage) {
        for (ComputeSource source : sources) {
            if (source != null && source.getSource().isPresent()) {
                computes.computeIfAbsent(new Key(source, stage), key -> CompletableFuture.supplyAsync(
                        () -> transformCompute(source, stage), TransformPatcherBridge.EXECUTOR));
            }
        }
    }

    public Map<ShaderType, String> takeComposite(ProgramSource source, TextureStage stage) {
        CompletableFuture<Map<ShaderType, String>> future = composites.remove(new Key(source, stage));
        return future != null ? await(future) : transformComposite(source, stage);
    }

    public String takeCompute(ComputeSource source, TextureStage stage) {
        CompletableFuture<String> future = computes.remove(new Key(source, stage));
        return future != null ? await(future) : transformCompute(source, stage);
    }

    private Map<ShaderType, String> transformComposite(ProgramSource source, TextureStage stage) {
        return TransformPatcherBridge.patchComposite(source.getName(), source.getSourcesMap(), stage, textureMap);
    }

    private String transformCompute(ComputeSource source, TextureStage stage) {
        return TransformPatcherBridge.patchCompute(source.getName(), source.getSource().orElse(null), stage, textureMap);
    }

    static <T> T await(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            } else if (e.getCause() instanceof Error cause) {
                throw cause;
            }
            throw e;
        }
    }
}
