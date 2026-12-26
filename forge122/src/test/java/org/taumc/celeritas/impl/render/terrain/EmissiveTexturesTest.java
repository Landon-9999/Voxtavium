package org.taumc.celeritas.impl.render.terrain;

import net.irisshaders.iris.texture.pbr.PBRType;
import net.minecraft.client.resources.FolderResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.io.FileUtils;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.mixin.compat.citnbt.CitResourcePackAccessor;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class EmissiveTexturesTest {
    public static void main(String[] args) throws IOException {
        Path pack = Files.createTempDirectory("emissive-pack");
        try {
            Path entity = Files.createDirectories(pack.resolve("assets/example/textures/entity"));
            Path optifine = Files.createDirectories(pack.resolve("assets/minecraft/optifine"));
            Path mcpatcher = Files.createDirectories(pack.resolve("assets/minecraft/mcpatcher"));
            Files.createFile(entity.resolve("mob_e.png"));
            var resources = new SimpleReloadableResourceManager(new MetadataSerializer());
            resources.reloadResourcePack(new FolderResourcePack(pack.toFile()));
            var mask = new ResourceLocation("example", "textures/entity/mob_e.png");
            var automatic = EmissiveTextures.readSuffix(resources);
            if (!"_e".equals(automatic.value()) || !automatic.hasMask(resources, mask)) {
                throw new AssertionError("Missing properties should allow a modded entity's _e mask");
            }
            Files.createFile(entity.resolve("mob_w.png"));
            if (automatic.hasMask(resources, mask)) throw new AssertionError("East and west are directional textures");

            checkCtmAliases(pack, automatic);

            Files.writeString(mcpatcher.resolve("emissive.properties"), "suffix.emissive=_glow");
            Path config = optifine.resolve("emissive.properties");
            Files.writeString(config, "suffix.emissive=../unsafe");
            if (!"_glow".equals(EmissiveTextures.readSuffix(resources).value())) {
                throw new AssertionError("An invalid suffix should not hide the MCPatcher setting");
            }
            Files.writeString(config, "suffix.emissive=_e");
            var explicit = EmissiveTextures.readSuffix(resources);
            if (!"_e".equals(explicit.value()) || !explicit.hasMask(resources, mask)) {
                throw new AssertionError("The explicit OptiFine suffix takes priority over automatic detection");
            }
        } finally {
            FileUtils.deleteDirectory(pack.toFile());
        }
    }

    private static void checkCtmAliases(Path pack, EmissiveTextures.Suffix automatic) throws IOException {
        Path custom = Files.createDirectories(pack.resolve("assets/example/custom"));
        Path rule = Files.createDirectories(pack.resolve("assets/example/optifine/ctm")).resolve("panel.properties");
        Files.writeString(rule, "method=fixed\ntiles=/custom/panel.1");
        Files.createFile(custom.resolve("panel.1.png"));
        Files.createFile(custom.resolve("panel.1_e.png"));
        Files.createFile(custom.resolve("panel.1_n.png"));
        var sprite = new ResourceLocation("example", "custom/panel.1");
        var east = EmissiveTextures.spriteFile("textures", sprite, automatic.value());
        var specular = EmissiveTextures.spriteFile("textures", sprite, PBRType.SPECULAR.getSuffix());
        var normal = EmissiveTextures.spriteFile("textures", sprite, PBRType.NORMAL.getSuffix());
        try {
            var initial = loadCtmPack(pack);
            CitResources.registerCtmSpriteAlias(sprite);
            automatic.registerAliases();
            if (!automatic.hasMask(initial, east) || !EmissiveTextures.hasTexture(initial, normal)) {
                throw new AssertionError("Dotted CTM sprites should resolve both automatic masks and authored normal maps");
            }

            Files.createFile(custom.resolve("panel.1_w.png"));
            var reloaded = loadCtmPack(pack);
            automatic.registerAliases();
            CitResources.registerCtmSpriteAlias(sprite);
            if (!EmissiveTextures.hasTexture(reloaded, east) || automatic.hasMask(reloaded, east)) {
                throw new AssertionError("A new raw west sibling must suppress automatic CTM emission after reload");
            }
            boolean directional = PBRType.hasDirectionalSiblings(specular.getPath(), automatic.value(),
                    path -> EmissiveTextures.hasTexture(reloaded, new ResourceLocation(sprite.getNamespace(), path)));
            if (PBRType.SPECULAR.canUseEmission(automatic.value(), directional)) {
                throw new AssertionError("Directional CTM sprites must not become LabPBR masks");
            }
        } finally {
            CitResources.prepare(List.of());
        }
    }

    private static SimpleReloadableResourceManager loadCtmPack(Path pack) {
        var resources = new SimpleReloadableResourceManager(new MetadataSerializer());
        for (var source : CitResources.prepare(List.of(new CtmPack(pack.toFile())))) {
            resources.reloadResourcePack(source);
        }
        return resources;
    }

    private static final class CtmPack extends FolderResourcePack implements CitResourcePackAccessor {
        private final File root;

        private CtmPack(File root) {
            super(root);
            this.root = root;
        }

        @Override
        public File celeritas$citPackFile() {
            return root;
        }
    }
}
