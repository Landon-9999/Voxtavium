package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.client.resources.FileResourcePack;
import net.minecraft.client.resources.FolderResourcePack;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.io.FileUtils;
import org.taumc.celeritas.mixin.compat.citnbt.CitResourcePackAccessor;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class CitResourcesTest {
    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("cit-packs");
        try {
            checkLoose(root.resolve("resources"));
            Path pack = root.resolve("pack");
            Path assets = pack.resolve("assets/example");
            Files.createDirectories(assets.resolve("optifine/cit"));
            Files.writeString(assets.resolve("optifine/cit/glow.properties"), "type=enchantment\nweight=7");
            Files.writeString(assets.resolve("optifine/cit.properties"), "useGlint=false");
            Files.createDirectories(assets.resolve("textures/optifine/cit"));
            Files.writeString(assets.resolve("textures/optifine/cit/glow.png"), "direct");
            var folder = new Folder(pack.toFile());
            try (var jar = modJar(root.resolve("example.jar"))) {
                var resources = load(jar, folder);
                CitResources.resolveRules();
                check(CitRegistry.enabled() && !CitRegistry.useGlint(), "Standalone CIT must honor the winning global rule");
                var rules = CitRegistry.rules();
                check(rules.size() == 1 && rules.getFirst().weight == 7, "Only the winning rule should apply");
                check(rules.getFirst().texture.equals(new ResourceLocation("example:optifine/cit/glow.png")),
                        "Implicit textures should retain the rule's namespace");
                check(read(resources, "example:textures/optifine/cit/glow.png").equals("direct"),
                        "An alias must not shadow a higher-priority texture");
                check(read(resources, "example:models/optifine/cit/item.json").contains("example:optifine/cit/glow"),
                        "A mod's custom model should resolve relative sprites in its own namespace");

                resources = load(folder, jar);
                CitResources.resolveRules();
                check(CitRegistry.useGlint() && CitRegistry.rules().getFirst().weight == 3,
                        "Reordering packs must replace both global and individual rules");
                check(read(resources, "example:textures/optifine/cit/glow.png").equals("raw"),
                        "A higher-priority raw texture must replace a lower-priority direct texture after reload");
            }
            Files.delete(assets.resolve("optifine/cit/glow.properties"));
            Files.delete(assets.resolve("optifine/cit.properties"));
            CitResources.prepare(List.of(folder));
            check(!CitRegistry.enabled() && CitRegistry.rules().isEmpty() && CitRegistry.useGlint(),
                    "Removing CIT must restore the default glint and discard previous matches");
        } finally {
            CitResources.prepare(List.of());
            FileUtils.deleteDirectory(root.toFile());
        }
    }

    private static void checkLoose(Path loose) throws IOException {
        Set<String> names = Set.of("example/optifine/cit/rule.properties", "example/mcpatcher/ctm/rule.properties",
                "example/optifine/sky/world0/sky1.properties", "example/optifine/random/entity/bird2.png");
        for (String name : names) {
            Path file = loose.resolve(name);
            Files.createDirectories(file.getParent());
            Files.createFile(file);
        }
        check(CitPackFiles.scan(loose.toFile(), true).equals(names), "Loose roots must start at the namespace, not assets/");
    }

    private static Jar modJar(Path path) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            entry(zip, "example/optifine/cit/glow.properties", "type=enchantment\nweight=3");
            entry(zip, "example/optifine/cit.properties", "useGlint=true");
            entry(zip, "example/optifine/cit/glow.png", "raw");
            entry(zip, "example/optifine/cit/item.json", "{\"textures\":{\"layer0\":\"./glow\"}}");
        }
        return new Jar(path.toFile());
    }

    private static void entry(ZipOutputStream zip, String path, String value) throws IOException {
        zip.putNextEntry(new ZipEntry("assets/" + path));
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static SimpleReloadableResourceManager load(IResourcePack... packs) {
        var resources = new SimpleReloadableResourceManager(new MetadataSerializer());
        for (var pack : CitResources.prepare(List.of(packs))) resources.reloadResourcePack(pack);
        return resources;
    }

    private static String read(SimpleReloadableResourceManager resources, String path) throws IOException {
        try (var resource = resources.getResource(new ResourceLocation(path))) {
            return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Folder extends FolderResourcePack implements CitResourcePackAccessor {
        private Folder(File root) {
            super(root);
        }

        @Override
        public File celeritas$citPackFile() {
            return resourcePackFile;
        }
    }

    private static final class Jar extends FileResourcePack implements CitResourcePackAccessor {
        private Jar(File root) {
            super(root);
        }

        @Override
        public File celeritas$citPackFile() {
            return resourcePackFile;
        }
    }
}
