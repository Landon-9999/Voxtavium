package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.potion.PotionType;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

public final class CitPotionRules {
    private CitPotionRules() {
    }

    public static List<CitRule> create(ResourceLocation textureFile, int packPriority) {
        String path = textureFile.getPath();
        String prefix;
        if (path.startsWith("optifine/cit/potion/")) {
            prefix = "optifine/cit/potion/";
        } else if (path.startsWith("mcpatcher/cit/potion/")) {
            prefix = "mcpatcher/cit/potion/";
        } else {
            return Collections.emptyList();
        }
        if (!path.endsWith(".png")) return Collections.emptyList();
        String relative = path.substring(prefix.length(), path.length() - 4);
        int slash = relative.indexOf('/');
        if (slash < 0 || relative.indexOf('/', slash + 1) >= 0) return Collections.emptyList();
        String form = relative.substring(0, slash);
        String item = switch (form) {
            case "normal" -> "minecraft:potion";
            case "splash" -> "minecraft:splash_potion";
            case "linger" -> "minecraft:lingering_potion";
            default -> null;
        };
        if (item == null) return Collections.emptyList();
        String name = relative.substring(slash + 1);
        if (name.equals("empty")) {
            return form.equals("normal")
                    ? Collections.singletonList(CitRule.parse(textureFile,
                            properties(textureFile, "minecraft:glass_bottle"), packPriority))
                    : Collections.emptyList();
        }
        if (name.equals("water") || name.equals("awkward") || name.equals("thick") || name.equals("mundane")) {
            if (!form.equals("normal")) return Collections.emptyList();
            Properties properties = properties(textureFile, item);
            properties.setProperty("nbt.Potion", "regex:(?:minecraft:)?" + name);
            properties.setProperty("nbt.CustomPotionEffects.*", "exists:false");
            return Collections.singletonList(CitRule.parse(textureFile, properties, packPriority));
        }
        if (name.equals("other")) {
            if (!form.equals("normal")) return Collections.emptyList();
            Properties properties = properties(textureFile, item);
            String effectful = potionPattern(null);
            if (effectful != null) properties.setProperty("nbt.Potion", "!" + effectful);
            properties.setProperty("nbt.CustomPotionEffects.*", "exists:false");
            properties.setProperty("weight", "-1");
            return Collections.singletonList(CitRule.parse(textureFile, properties, packPriority));
        }
        String effect = effect(name);
        if (effect == null) return Collections.emptyList();
        List<CitRule> rules = new ArrayList<>(2);
        String potions = potionPattern(effect);
        if (potions != null) {
            Properties properties = properties(textureFile, item);
            properties.setProperty("nbt.Potion", potions);
            rules.add(CitRule.parse(textureFile, properties, packPriority));
        }
        ResourceLocation effectId = new ResourceLocation("minecraft", effect);
        if (Potion.REGISTRY.containsKey(effectId)) {
            int id = Potion.getIdFromPotion(Potion.REGISTRY.getObject(effectId));
            if (id >= 0 && id <= 255) {
                Properties properties = properties(textureFile, item);
                properties.setProperty("nbt.CustomPotionEffects.*.Id", id > 127
                        ? "regex:(?:" + id + "|" + (byte) id + ")" : Integer.toString(id));
                rules.add(CitRule.parse(textureFile, properties, packPriority));
            }
        }
        return rules;
    }

    private static Properties properties(ResourceLocation textureFile, String item) {
        Properties properties = new Properties();
        properties.setProperty("type", "item");
        properties.setProperty("items", item);
        properties.setProperty("texture", textureFile.toString());
        return properties;
    }

    private static String potionPattern(String effect) {
        Set<String> names = new TreeSet<>();
        ResourceLocation effectId = effect == null ? null : new ResourceLocation("minecraft", effect);
        for (PotionType type : PotionType.REGISTRY) {
            boolean matches = false;
            if (effectId == null) {
                matches = !type.getEffects().isEmpty();
            } else {
                for (PotionEffect entry : type.getEffects()) {
                    if (effectId.equals(entry.getPotion().getRegistryName())) {
                        matches = true;
                        break;
                    }
                }
            }
            if (!matches) continue;
            ResourceLocation id = PotionType.REGISTRY.getNameForObject(type);
            if (id == null) continue;
            names.add(id.toString());
            if (id.getNamespace().equals("minecraft")) names.add(id.getPath());
        }
        if (names.isEmpty()) return null;
        StringBuilder pattern = new StringBuilder("regex:(?:");
        boolean first = true;
        for (String name : names) {
            if (!first) pattern.append('|');
            pattern.append(Pattern.quote(name));
            first = false;
        }
        return pattern.append(')').toString();
    }

    private static String effect(String name) {
        return switch (name) {
            case "absorption", "blindness", "hunger", "invisibility", "poison",
                    "regeneration", "resistance", "saturation", "weakness", "wither" -> name;
            case "confusion" -> "nausea";
            case "damageboost" -> "strength";
            case "digslowdown" -> "mining_fatigue";
            case "digspeed" -> "haste";
            case "fireresistance" -> "fire_resistance";
            case "harm" -> "instant_damage";
            case "heal" -> "instant_health";
            case "healthboost" -> "health_boost";
            case "jump" -> "jump_boost";
            case "moveslowdown" -> "slowness";
            case "movespeed" -> "speed";
            case "nightvision" -> "night_vision";
            case "waterbreathing" -> "water_breathing";
            default -> null;
        };
    }
}
