package net.irisshaders.iris.pipeline;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.program.ProgramBuilder;
import net.irisshaders.iris.gl.shader.ProgramCreator;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.foss_transform.TransformPatcherBridge;
import net.irisshaders.iris.pipeline.transform.ShaderPrinter;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;

public class PendingPrograms {
    private record Key(Object source, TextureStage stage) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && source == key.source && stage == key.stage;
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(source) + stage.hashCode();
        }
    }

    private static final class Entry {
        private final String name;
        private final boolean compute;
        private final CompletableFuture<Map<ShaderType, String>> transformed;
        private boolean submitted;
        private ProgramCreator.Submitted program;
        private Throwable submitFailure;

        private Entry(String name, boolean compute, CompletableFuture<Map<ShaderType, String>> transformed) {
            this.name = name;
            this.compute = compute;
            this.transformed = transformed;
        }

        private void submitProgram(Map<ShaderType, String> sources) {
            submitted = true;
            try {
                program = compute
                        ? ProgramBuilder.submitCompute(name, sources.get(ShaderType.COMPUTE))
                        : ProgramBuilder.submit(name, sources.get(ShaderType.VERTEX), sources.get(ShaderType.GEOMETRY), sources.get(ShaderType.FRAGMENT));
            } catch (RuntimeException | Error e) {
                submitFailure = e;
            }
        }
    }

    private final Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap;
    private final Map<Key, Entry> pending = new HashMap<>();

    public PendingPrograms(Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textureMap) {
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
            pending.computeIfAbsent(new Key(source, stage), key -> new Entry(source.getName(), false,
                    async(() -> transformComposite(source, stage))));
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
                pending.computeIfAbsent(new Key(source, stage), key -> new Entry(source.getName(), true,
                        async(() -> transformCompute(source, stage))));
            }
        }
    }

    public void compileAll() {
        LinkedBlockingQueue<Entry> completed = new LinkedBlockingQueue<>();
        for (Entry entry : pending.values()) {
            entry.transformed.whenComplete((result, failure) -> completed.add(entry));
        }
        for (int i = 0; i < pending.size(); i++) {
            Entry entry;
            try {
                entry = completed.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
            if (!entry.submitted && !entry.transformed.isCompletedExceptionally()) {
                entry.submitProgram(await(entry.transformed));
            }
        }
    }

    public ProgramCreator.Submitted takeComposite(ProgramSource source, TextureStage stage) {
        return take(new Key(source, stage), () -> new Entry(source.getName(), false,
                CompletableFuture.completedFuture(transformComposite(source, stage))));
    }

    public ProgramCreator.Submitted takeCompute(ComputeSource source, TextureStage stage) {
        return take(new Key(source, stage), () -> new Entry(source.getName(), true,
                CompletableFuture.completedFuture(transformCompute(source, stage))));
    }

    public void destroyUntaken() {
        Throwable failure = null;
        try {
            for (Entry entry : pending.values()) {
                if (entry.program != null) {
                    try {
                        entry.program.delete();
                    } catch (RuntimeException | Error e) {
                        if (failure == null) {
                            failure = e;
                        } else if (failure != e) {
                            failure.addSuppressed(e);
                        }
                    }
                }
            }
        } finally {
            pending.clear();
        }
        if (failure instanceof RuntimeException cause) {
            throw cause;
        } else if (failure instanceof Error cause) {
            throw cause;
        }
    }

    private ProgramCreator.Submitted take(Key key, Supplier<Entry> createInline) {
        Entry entry = pending.computeIfAbsent(key, ignored -> createInline.get());
        Map<ShaderType, String> transformed = await(entry.transformed);
        ShaderPrinter.printProgram(entry.name).addSources(transformed).print();
        if (!entry.submitted) {
            entry.submitProgram(transformed);
        }
        if (entry.submitFailure instanceof RuntimeException cause) {
            throw cause;
        } else if (entry.submitFailure instanceof Error cause) {
            throw cause;
        }
        pending.remove(key);
        return entry.program;
    }

    private static CompletableFuture<Map<ShaderType, String>> async(Supplier<Map<ShaderType, String>> transform) {
        return CompletableFuture.supplyAsync(transform, TransformPatcherBridge.EXECUTOR);
    }

    private Map<ShaderType, String> transformComposite(ProgramSource source, TextureStage stage) {
        return TransformPatcherBridge.patchComposite(source.getName(), source.getSourcesMap(), stage, textureMap);
    }

    private Map<ShaderType, String> transformCompute(ComputeSource source, TextureStage stage) {
        return Collections.singletonMap(ShaderType.COMPUTE,
                TransformPatcherBridge.patchCompute(source.getName(), source.getSource().orElse(null), stage, textureMap));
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
