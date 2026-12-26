package org.taumc.celeritas.impl.render.skin;

import net.minecraft.client.resources.FolderResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.io.FileUtils;
import org.taumc.celeritas.impl.compat.citnbt.CitPackFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class EntityTexturesTest {
    public static void main(String[] args) throws IOException {
        Path pack = Files.createTempDirectory("entity-textures");
        try {
            Path dir = Files.createDirectories(pack.resolve("assets/example/optifine/random/entity"));
            for (String file : new String[]{"owl1.png", "owl2.png", "owl4.png", "owl2_blink.png", "owl2_blink2.png"}) {
                Files.createFile(dir.resolve(file));
            }
            Files.writeString(dir.resolve("owl2_blink.properties"), "blinkLength=6\nblinkFrequency=20");
            Path rules = dir.resolve("owl.properties");
            Files.writeString(rules, "skins.1=4\nname.1=Snow\ntextures.2=0-2 4\nweights.2=1 0 3 2\nvanillaBrightnessOverride=0");
            var resources = new SimpleReloadableResourceManager(new MetadataSerializer());
            resources.reloadResourcePack(new FolderResourcePack(pack.toFile()));
            checkImplicitVariants(pack, resources);
            Set<ResourceLocation> files = new HashSet<>();
            for (String name : CitPackFiles.scan(pack.toFile(), false)) files.add(new ResourceLocation(name.replaceFirst("/", ":")));
            ResourceLocation base = new ResourceLocation("example:textures/entity/owl.png");
            ResourceLocation root = new ResourceLocation("example:optifine/random/entity/owl");
            var set = EntityTextureSet.load(resources, files, base, root);
            check(set.brightness() == 0, "zero brightness is a valid override");
            for (int seed = -6; seed < 6; seed++) {
                int ticket = Math.floorMod(seed, 6);
                var expected = ticket == 0 ? base : new ResourceLocation(root + (ticket <= 3 ? "2.png" : "4.png"));
                check(set.pick(seed, null).open().equals(expected), "weighted boundaries and zero weight");
            }
            var variant = set.pick(1, null);
            check(variant.frame(0, 0, true, true).equals(new ResourceLocation(root + "2_blink.png")), "sleep precedence");
            check(variant.frame(0, 0, false, true).equals(new ResourceLocation(root + "2_blink2.png")), "blindness");
            check(set.pick(0, null).frame(0, 0, true, false).equals(base), "missing blink texture");
            int seed = BlinkTiming.seed(new UUID(5, 11));
            int start = 20 - (int) (Integer.toUnsignedLong(seed) % 20);
            Set<Integer> starts = new HashSet<>();
            for (int cycle = 0; cycle < 16; cycle++) {
                int half = 0, closed = 0;
                for (int tick = 0; tick < 20; tick++) {
                    var frame = variant.frame(seed, start + cycle * 20 + tick, false, false);
                    if (frame == variant.half()) {
                        if (half == 0) starts.add(tick);
                        half++;
                    }
                    if (frame == variant.closed()) closed++;
                }
                check(half == 4 && closed == 2, "per-variant blink timing");
            }
            check(starts.size() > 1, "randomized blink intervals");
            check(BlinkTiming.DEFAULT.frame(seed, 0, false, true, false) == 1, "blindness without half frame");
            UUID vehicle = new UUID(0, 0);
            Files.writeString(rules, "textures.1=2 4\nweights.1=1 3\nseedOffset.1=0\nseedSource.1=entity");
            set = EntityTextureSet.load(resources, files, base, root);
            check(set.pick(1, vehicle).open().equals(new ResourceLocation(root + "4.png")), "explicit entity seed ignores mount");
            Files.writeString(rules, "skins.1=4\nname.1=Snow\nseedOffset.1=3\nskins.2=2 4\nweights.2=1 2\nseedOffset.2=-1\nseedSource.2=vehicle");
            set = EntityTextureSet.load(resources, files, base, root);
            check(set.pick(1, vehicle).open().equals(new ResourceLocation(root + "4.png")), "mounted variant uses vehicle and negative offset");
            check(set.pick(1, null).open().equals(variant.open()), "unmounted vehicle rule falls back to entity seed");
            check(set.pick(Integer.MIN_VALUE, null).open().equals(variant.open()), "seed offset does not wrap before weighting");
            Files.writeString(rules, "skins.1=4\nbiomes.1=desert\nseedSource.1=entity\nvanillaBrightnessOverride=16");
            check(EntityTextureSet.load(resources, files, base, root) == null, "unsupported condition is not a wildcard");
            Files.writeString(rules, "textures.1=2 4\nseedSource.1=unknown");
            check(EntityTextureSet.load(resources, files, base, root) == null, "invalid source does not select a texture");
            Files.writeString(rules, "textures.1=2 4\nseedOffset.1=bad");
            check(EntityTextureSet.load(resources, files, base, root) == null, "invalid offset does not select a texture");
            Files.writeString(rules, "skins.1=2 4\nweights.1=0 0");
            check(EntityTextureSet.load(resources, files, base, root) == null, "zero total falls back");
            Files.writeString(rules, "vanillaBrightnessOverride=15");
            set = EntityTextureSet.load(resources, files, base, root);
            check(set.brightness() == 15 && set.variants().length == 2, "stop at missing variant three");
            check(set.pick(0, null).open().equals(new ResourceLocation(root + "1.png")), "numbered first texture");
        } finally {
            FileUtils.deleteDirectory(pack.toFile());
        }
    }

    private static void checkImplicitVariants(Path pack, SimpleReloadableResourceManager resources) throws IOException {
        Path armor = Files.createDirectories(pack.resolve("assets/example/textures/models/armor"));
        Files.createFile(armor.resolve("steel_layer_1.png"));
        Files.createFile(armor.resolve("steel_layer_2.png"));
        var files = new HashSet<ResourceLocation>();
        for (String name : CitPackFiles.scan(pack.toFile(), false)) {
            if (name.startsWith("example/textures/")) files.add(new ResourceLocation(name.replaceFirst("/", ":")));
        }
        try {
            EntityTextures.reload(resources, files, id -> 0);
            check(!EntityTextures.enabled(), "Numbered armor layers without a base are not entity variants");
            Path entity = Files.createDirectories(pack.resolve("assets/example/textures/entity"));
            Files.createFile(entity.resolve("owl.png"));
            Files.createFile(entity.resolve("owl2.png"));
            files.add(new ResourceLocation("example:textures/entity/owl2.png"));
            EntityTextures.reload(resources, files, id -> 0);
            check(EntityTextures.enabled(), "An unindexed base supplied by the resource manager supports variants");
        } finally {
            EntityTextures.reload(resources, Set.of(), id -> 0);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
