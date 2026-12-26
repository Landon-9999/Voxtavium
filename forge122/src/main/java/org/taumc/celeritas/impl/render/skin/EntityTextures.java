package org.taumc.celeritas.impl.render.skin;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.MobEffects;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

public final class EntityTextures {
    private static final String[] DIRECTORIES = {
            "random/entity/", "etf/random/entity/", "optifine/random/entity/", "optifine/mob/", "mcpatcher/mob/"
    };
    private static Map<ResourceLocation, EntityTextureSet> textures = Map.of();
    private static Entity current;
    private static boolean brightnessOverrides;

    private EntityTextures() {
    }

    public static void reload(IResourceManager resources) {
        reload(resources, CitResources.entries(), CitResources::priority);
    }

    static void reload(IResourceManager resources, Set<ResourceLocation> files, ToIntFunction<ResourceLocation> priority) {
        Map<ResourceLocation, Candidate> candidates = new HashMap<>();
        for (ResourceLocation file : files) {
            String path = file.getPath();
            boolean numbered = path.endsWith("2.png") && !path.endsWith("_blink2.png");
            String stem;
            if (path.endsWith("_blink.png")) {
                stem = path.substring(0, path.length() - "_blink.png".length());
            } else if (numbered) {
                stem = path.substring(0, path.length() - "2.png".length());
                if (stem.isEmpty() || Character.isDigit(stem.charAt(stem.length() - 1))) continue;
                if (stem.endsWith(".")) stem = stem.substring(0, stem.length() - 1);
            } else if (path.endsWith(".properties") && !path.endsWith("_blink.properties")) {
                stem = path.substring(0, path.length() - ".properties".length());
            } else continue;

            String namespace = file.getNamespace();
            int directory = 0;
            while (directory < DIRECTORIES.length && !stem.startsWith(DIRECTORIES[directory])) directory++;
            ResourceLocation base;
            if (directory == DIRECTORIES.length) {
                if (!stem.startsWith("textures/")) continue;
                base = new ResourceLocation(namespace, stem + ".png");
                if (numbered && !EmissiveTextures.hasTexture(resources, base)) continue;
            } else {
                if (directory == 0 && !namespace.equals("etf")) continue;
                String relative = stem.substring(DIRECTORIES[directory].length());
                base = new ResourceLocation(directory == 0 ? "minecraft" : namespace, "textures/entity/" + relative + ".png");
            }
            Candidate previous = candidates.get(base);
            int pack = priority.applyAsInt(file);
            if (previous == null || pack > previous.pack || pack == previous.pack && directory < previous.directory) {
                candidates.put(base, new Candidate(new ResourceLocation(namespace, stem), pack, directory));
            }
        }
        Map<ResourceLocation, EntityTextureSet> result = new HashMap<>();
        boolean overrides = false;
        for (var entry : candidates.entrySet()) {
            ResourceLocation base = entry.getKey();
            EntityTextureSet set = EntityTextureSet.load(resources, files, base, entry.getValue().root);
            if (set == null) continue;
            result.put(base, set);
            overrides |= set.brightness() >= 0;
        }
        textures = result;
        brightnessOverrides = overrides;
    }

    private record Candidate(ResourceLocation root, int pack, int directory) {}

    public static boolean enabled() {
        return !textures.isEmpty();
    }

    public static boolean hasBrightnessOverrides() {
        return brightnessOverrides;
    }

    public static Entity setCurrent(Entity entity) {
        Entity previous = current;
        current = entity;
        return previous;
    }

    public static ResourceLocation select(ResourceLocation original) {
        if (current == null) return original;
        EntityTextureSet set = textures.get(original);
        if (set == null) return original;
        if (set.brightness() >= 0) {
            int light = set.brightness() * 16;
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light, light);
        }
        return frame(set, current);
    }

    static ResourceLocation frame(EntityTextureSet set, Entity entity) {
        int seed = BlinkTiming.seed(entity.getUniqueID());
        Entity vehicle = set.vehicleSeed() ? entity.getRidingEntity() : null;
        EntityTextureSet.Variant variant = set.pick(seed, vehicle == null ? null : vehicle.getUniqueID());
        if (variant.closed() == null) return variant.open();
        boolean sleeping = false, blind = false;
        if (entity instanceof EntityLivingBase living) {
            sleeping = living.isPlayerSleeping();
            blind = living.isPotionActive(MobEffects.BLINDNESS);
        }
        return variant.frame(seed, entity.ticksExisted, sleeping, blind);
    }
}
