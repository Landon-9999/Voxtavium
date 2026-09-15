// SPDX-License-Identifier: LGPL-3.0-only
package net.irisshaders.iris.shaderpack.materialmap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LegacyBlockAliases {
    private static final Map<String, Target> ALIASES = new HashMap<>();
    private static final Map<String, String> BASE_VARIANTS = Map.of(
            "stone", "stone", "dirt", "dirt", "sand", "sand", "prismarine", "prismarine");
    private static final Map<String, String> LIT_BLOCKS = Map.of(
            "furnace", "lit_furnace", "redstone_lamp", "lit_redstone_lamp",
            "redstone_ore", "lit_redstone_ore", "redstone_torch", "unlit_redstone_torch");

    static {
        for (String color : List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
                "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")) {
            for (String family : List.of("stained_glass", "stained_glass_pane", "wool", "carpet",
                    "terracotta", "concrete", "concrete_powder")) {
                alias(color + "_" + family, family.equals("terracotta") ? "stained_hardened_clay" : family,
                        "color", color.equals("light_gray") ? "silver" : color);
            }
        }
        for (String wood : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak")) {
            alias(wood + "_planks", "planks", "variant", wood);
            alias(wood + "_sapling", "sapling", "type", wood);
            alias(wood + "_log", wood.equals("acacia") || wood.equals("dark_oak") ? "log2" : "log", "variant", wood);
            ALIASES.put(wood + "_wood", new Target(
                    wood.equals("acacia") || wood.equals("dark_oak") ? "log2" : "log",
                    Map.of("variant", wood, "axis", "none")));
        }
        alias("granite", "stone", "variant", "granite");
        alias("polished_granite", "stone", "variant", "smooth_granite");
        alias("diorite", "stone", "variant", "diorite");
        alias("polished_diorite", "stone", "variant", "smooth_diorite");
        alias("andesite", "stone", "variant", "andesite");
        alias("polished_andesite", "stone", "variant", "smooth_andesite");
        alias("coarse_dirt", "dirt", "variant", "coarse_dirt");
        alias("podzol", "dirt", "variant", "podzol");
        alias("dirt_path", "grass_path");
        alias("red_sand", "sand", "variant", "red_sand");
        alias("prismarine_bricks", "prismarine", "variant", "prismarine_bricks");
        alias("dark_prismarine", "prismarine", "variant", "dark_prismarine");
        alias("stone_bricks", "stonebrick", "variant", "stonebrick");
        alias("mossy_stone_bricks", "stonebrick", "variant", "mossy_stonebrick");
        alias("cracked_stone_bricks", "stonebrick", "variant", "cracked_stonebrick");
        alias("chiseled_stone_bricks", "stonebrick", "variant", "chiseled_stonebrick");
        alias("short_grass", "tallgrass", "type", "tall_grass");
        alias("fern", "tallgrass", "type", "fern");
        alias("tall_grass", "double_plant", "variant", "double_grass");
        alias("large_fern", "double_plant", "variant", "double_fern");
        alias("sunflower", "double_plant", "variant", "sunflower");
        alias("lilac", "double_plant", "variant", "syringa");
        alias("rose_bush", "double_plant", "variant", "double_rose");
        alias("peony", "double_plant", "variant", "paeonia");
        alias("dandelion", "yellow_flower");
        for (String flower : List.of("poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip",
                "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy")) {
            alias(flower, "red_flower", "type", flower.equals("azure_bluet") ? "houstonia" : flower);
        }
        alias("terracotta", "hardened_clay");
        alias("magma_block", "magma");
        alias("jack_o_lantern", "lit_pumpkin");
        alias("nether_portal", "portal");
        alias("slime_block", "slime");
        alias("bricks", "brick_block");
        alias("nether_bricks", "nether_brick");
        alias("red_nether_bricks", "red_nether_brick");
        alias("end_stone_bricks", "end_bricks");
        alias("snow_block", "snow");
        alias("oak_fence", "fence");
        alias("oak_fence_gate", "fence_gate");
        alias("oak_door", "wooden_door");
        alias("oak_trapdoor", "trapdoor");
        alias("oak_button", "wooden_button");
        alias("oak_pressure_plate", "wooden_pressure_plate");
    }

    private LegacyBlockAliases() {
    }

    private static void alias(String modern, String legacy) {
        ALIASES.put(modern, new Target(legacy, Map.of()));
    }

    private static void alias(String modern, String legacy, String property, String value) {
        ALIASES.put(modern, new Target(legacy, Map.of(property, value)));
    }

    public static String variantFamily(String namespace, String name) {
        Target alias = namespace.equals("minecraft") ? ALIASES.get(name) : null;
        return alias != null && alias.properties().containsKey("variant") && BASE_VARIANTS.containsKey(alias.name())
                ? alias.name() : null;
    }

    public static List<Target> resolveBaseVariant(String namespace, String name, Map<String, String> predicates,
                                                 boolean hasMetadata, Set<String> expandedFamilies) {
        if (!namespace.equals("minecraft") || hasMetadata || predicates.containsKey("variant")
                || !expandedFamilies.contains(name) || !BASE_VARIANTS.containsKey(name)) {
            return null;
        }
        Map<String, String> properties = new HashMap<>(predicates);
        properties.put("variant", BASE_VARIANTS.get(name));
        return List.of(new Target(name, properties));
    }

    public static List<Target> resolve(String namespace, String name, Map<String, String> predicates) {
        if (!namespace.equals("minecraft")) {
            return null;
        }
        Target alias = ALIASES.get(name);
        if (alias == null && !LIT_BLOCKS.containsKey(name)) {
            return null;
        }
        Map<String, String> remaining = new HashMap<>(predicates);
        String waterlogged = remaining.remove("waterlogged");
        if (waterlogged != null && !waterlogged.equals("false")) {
            return List.of();
        }
        if (alias == null) {
            String lit = remaining.remove("lit");
            String other = LIT_BLOCKS.get(name);
            boolean torch = name.equals("redstone_torch");
            if (lit == null) {
                return List.of(new Target(name, remaining), new Target(other, remaining));
            }
            if (!lit.equals("true") && !lit.equals("false")) {
                return List.of();
            }
            return List.of(new Target(lit.equals("true") != torch ? other : name, remaining));
        }
        for (var property : alias.properties().entrySet()) {
            String explicit = remaining.putIfAbsent(property.getKey(), property.getValue());
            if (explicit != null && !explicit.equals(property.getValue())) {
                return List.of();
            }
        }
        return List.of(new Target(alias.name(), remaining));
    }

    public record Target(String name, Map<String, String> properties) {
        public Target {
            properties = Map.copyOf(properties);
        }
    }
}
