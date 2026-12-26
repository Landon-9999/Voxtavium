package org.taumc.celeritas.impl.render.skin;

import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

record EntityTextureSet(Variant[] variants, int brightness, int seedOffset, boolean vehicleSeed) {
    record Variant(ResourceLocation open, ResourceLocation closed, ResourceLocation half, BlinkTiming timing, int limit) {
        ResourceLocation frame(int seed, int age, boolean sleeping, boolean blind) {
            if (closed == null) return open;
            return switch (timing.frame(seed, age, sleeping, blind, half != null)) {
                case 1 -> closed;
                case 2 -> half;
                default -> open;
            };
        }
    }

    Variant pick(int entitySeed, UUID vehicle) {
        if (variants.length == 1) return variants[0];
        int seed = vehicleSeed && vehicle != null ? BlinkTiming.seed(vehicle) : entitySeed;
        int low = 0, high = variants.length - 1;
        int value = Math.floorMod((long) seed + seedOffset, variants[high].limit);
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (value < variants[mid].limit) high = mid;
            else low = mid + 1;
        }
        return variants[low];
    }

    static EntityTextureSet load(IResourceManager resources, Set<ResourceLocation> files, ResourceLocation base,
                                 ResourceLocation root) {
        String original = base.toString();
        original = original.substring(0, original.length() - 4);
        String stem = root.toString();
        String numbered = Character.isDigit(stem.charAt(stem.length() - 1)) ? stem + '.' : stem;
        String blink = files.contains(new ResourceLocation(stem + "_blink.png")) ? stem : original;
        BlinkTiming timing = timing(resources, files, original, BlinkTiming.DEFAULT);
        if (!stem.equals(original)) timing = timing(resources, files, stem, timing);
        Variant vanilla = variant(files, blink, base, timing, 1);
        ResourceLocation config = new ResourceLocation(stem + ".properties");
        Properties properties = properties(resources, files, config);
        int brightness = number(properties, "vanillaBrightnessOverride", -1);
        if (brightness < 0 || brightness > 15) brightness = -1;
        List<Variant> variants = new ArrayList<>();
        int seedOffset = 0;
        boolean vehicleSeed = false;
        try {
            String rule = unconditionalRule(properties);
            if (rule == null && files.contains(new ResourceLocation(numbered + "2.png"))) {
                variants.add(numbered(resources, files, numbered, 1, vanilla, 1));
                for (int i = 2; files.contains(new ResourceLocation(numbered + i + ".png")); i++) {
                    variants.add(numbered(resources, files, numbered, i, vanilla, i));
                }
            } else if (rule != null && !rule.isEmpty()) {
                seedOffset = Integer.parseInt(properties.getProperty("seedOffset." + rule, "0").trim());
                String source = properties.getProperty("seedSource." + rule, "entity").trim();
                vehicleSeed = switch (source) {
                    case "entity" -> false;
                    case "vehicle" -> true;
                    default -> throw new IllegalArgumentException("Invalid seed source " + source);
                };
                String textures = properties.getProperty("textures." + rule, properties.getProperty("skins." + rule));
                for (Choice choice : choices(textures, properties.getProperty("weights." + rule))) {
                    variants.add(numbered(resources, files, numbered, choice.index, vanilla, choice.limit));
                }
            }
        } catch (IllegalArgumentException e) {
            LogManager.getLogger("Voxtavium").warn("Invalid entity variants in {}: {}", config, e.getMessage());
            variants.clear();
        }
        if (variants.isEmpty()) variants.add(vanilla);
        if (brightness < 0 && variants.size() == 1 && variants.get(0).open.equals(base) && variants.get(0).closed == null) return null;
        return new EntityTextureSet(variants.toArray(Variant[]::new), brightness, seedOffset, vehicleSeed);
    }

    private record Choice(int index, int limit) {}

    private static List<Choice> choices(String textures, String weights) {
        String[] values = weights == null ? null : weights.trim().split("\\s+");
        List<Choice> result = new ArrayList<>();
        int count = 0, total = 0;
        for (String token : textures.trim().split("\\s+")) {
            int dash = token.indexOf('-');
            int first = Integer.parseInt(dash < 0 ? token : token.substring(0, dash));
            int last = dash < 0 ? first : Integer.parseInt(token.substring(dash + 1));
            if (first < 0 || last < first || (long) last - first + count >= 65536) {
                throw new IllegalArgumentException("Invalid texture range " + token);
            }
            for (long i = first; i <= last; i++) {
                if (values != null && count >= values.length) throw new IllegalArgumentException("Too few weights");
                int weight = values == null ? 1 : Integer.parseInt(values[count]);
                count++;
                if (weight < 0 || weight > Integer.MAX_VALUE - total) throw new IllegalArgumentException("Invalid weight");
                if (weight == 0) continue;
                total += weight;
                result.add(new Choice((int) i, total));
            }
        }
        if (values != null && count != values.length) throw new IllegalArgumentException("Too many weights");
        return result;
    }

    private static String unconditionalRule(Properties properties) {
        TreeMap<Integer, String> rules = new TreeMap<>();
        Set<String> conditional = new HashSet<>();
        for (String key : properties.stringPropertyNames()) {
            int dot = key.indexOf('.');
            if (dot < 0) continue;
            String index = key.substring(dot + 1);
            if (key.startsWith("skins.") || key.startsWith("textures.")) rules.put(Integer.parseInt(index), index);
            else if (!key.startsWith("weights.") && !key.startsWith("seedOffset.") && !key.startsWith("seedSource.")) {
                int suffix = index.indexOf('.');
                conditional.add(suffix < 0 ? index : index.substring(0, suffix));
            }
        }
        if (rules.isEmpty()) return null;
        for (String rule : rules.values()) if (!conditional.contains(rule)) return rule;
        return "";
    }

    private static Variant numbered(IResourceManager resources, Set<ResourceLocation> files, String prefix, int index,
                                    Variant vanilla, int limit) {
        String stem = prefix + index;
        ResourceLocation texture = new ResourceLocation(stem + ".png");
        if (index == 0 || index == 1 && !files.contains(texture)) {
            return new Variant(vanilla.open, vanilla.closed, vanilla.half, vanilla.timing, limit);
        }
        if (!files.contains(texture)) throw new IllegalArgumentException("Missing " + texture);
        return variant(files, stem, texture, timing(resources, files, stem, vanilla.timing), limit);
    }

    private static Variant variant(Set<ResourceLocation> files, String stem, ResourceLocation open, BlinkTiming timing, int limit) {
        ResourceLocation closed = new ResourceLocation(stem + "_blink.png");
        ResourceLocation half = new ResourceLocation(stem + "_blink2.png");
        return new Variant(open, files.contains(closed) ? closed : null, files.contains(half) ? half : null, timing, limit);
    }

    private static BlinkTiming timing(IResourceManager resources, Set<ResourceLocation> files, String stem, BlinkTiming fallback) {
        ResourceLocation config = new ResourceLocation(stem + "_blink.properties");
        if (!files.contains(config)) return fallback;
        Properties p = properties(resources, files, config);
        int frequency = number(p, "blinkFrequency", fallback.frequency());
        int length = number(p, "blinkLength", fallback.length());
        return new BlinkTiming(frequency > 0 ? frequency : fallback.frequency(), length > 0 ? length : fallback.length());
    }

    private static int number(Properties properties, String key, int fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Properties properties(IResourceManager resources, Set<ResourceLocation> files, ResourceLocation config) {
        Properties result = new Properties();
        if (files.contains(config)) {
            try (var resource = resources.getResource(config)) {
                result.load(resource.getInputStream());
            } catch (IOException | IllegalArgumentException e) {
                LogManager.getLogger("Voxtavium").warn("Could not read {}", config, e);
                result.clear();
            }
        }
        return result;
    }
}
