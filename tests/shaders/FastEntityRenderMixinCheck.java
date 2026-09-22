import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.jar.JarFile;

public final class FastEntityRenderMixinCheck {
    public static void main(String[] args) throws Exception {
        URL[] urls = Arrays.stream(System.getProperty("java.class.path").split(":"))
                .map(Path::of).map(Path::toUri).map(uri -> {
                    try { return uri.toURL(); } catch (Exception e) { throw new RuntimeException(e); }
                }).toArray(URL[]::new);
        Launch.classLoader = new LaunchClassLoader(urls);
        Launch.classLoader.addClassLoaderExclusion("org.spongepowered.");
        Launch.classLoader.addClassLoaderExclusion("com.llamalad7.");
        Launch.classLoader.addClassLoaderExclusion("org.objectweb.asm.");
        Launch.blackboard = new HashMap<>();
        Launch.blackboard.put("TweakClasses", new ArrayList<String>());
        Launch.blackboard.put("Tweaks", new ArrayList<>());
        Thread.currentThread().setContextClassLoader(Launch.classLoader);
        MixinBootstrap.init();
        MixinExtrasBootstrap.init();
        MixinEnvironment.getDefaultEnvironment().setSide(MixinEnvironment.Side.CLIENT);
        Mixins.addConfiguration("fer-finish-test.json", (org.spongepowered.asm.mixin.extensibility.IMixinConfigSource) null);
        var phase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
        phase.setAccessible(true);
        phase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        IMixinTransformer transformer = (IMixinTransformer) MixinEnvironment.getDefaultEnvironment().getActiveTransformer();
        try (JarFile fer = new JarFile(args[0])) {
            for (String simpleName : new String[]{"FastModelRenderer", "LegacyModelRenderer", "PersistentModelRenderer"}) {
                String name = "meldexun.fastentityrender.renderer." + simpleName;
                byte[] original;
                try (var input = fer.getInputStream(fer.getJarEntry(name.replace('.', '/') + ".class"))) {
                    original = input.readAllBytes();
                }
                byte[] transformed = transformer.transformClassBytes(name, name, original);
                ClassNode node = new ClassNode();
                new ClassReader(transformed).accept(node, 0);
                String[] hooks = simpleName.equals("FastModelRenderer")
                        ? new String[]{"beginShaderBatch", "bufferShaderVertex", "drawShaderBatch", "ensureNativeCapacity", "deleteShaderBatch"}
                        : new String[]{"disposeShaderBatch"};
                for (String hook : hooks) {
                    if (node.methods.stream().noneMatch(method -> method.name.contains(hook))) {
                        throw new AssertionError(simpleName + " missing " + hook);
                    }
                }
                Files.write(Path.of(args[1], simpleName + "-transformed.class"), transformed);
                System.out.println("PASS: packaged FER hooks resolve against production " + simpleName);
            }
        }
    }
}
