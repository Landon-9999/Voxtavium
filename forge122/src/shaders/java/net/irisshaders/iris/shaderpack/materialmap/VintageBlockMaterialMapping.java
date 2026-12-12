package net.irisshaders.iris.shaderpack.materialmap;

import com.google.common.primitives.Ints;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.shaders.ShaderBlockMappings;
import org.embeddedt.embeddium.compat.iris.IBlockEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public class VintageBlockMaterialMapping {
    private enum MappingPass { NAMED, ALIAS, NUMERIC }

    public static Object2IntMap<IBlockState> createBlockStateIdMap(Int2ObjectMap<List<IBlockEntry>> blockPropertiesMap) {
        Object2IntMap<IBlockState> blockStateIds = new Object2IntOpenHashMap<>();
        blockStateIds.defaultReturnValue(-1);
        Set<String> expandedFamilies = new HashSet<>();
        if (CeleritasVintage.options().advanced.useShaderStainedGlassAliases) {
            blockPropertiesMap.values().forEach(entries -> entries.forEach(entry -> collectVariantFamilies(entry, expandedFamilies)));
        }

        applyMappings(blockPropertiesMap, blockStateIds, MappingPass.NAMED, expandedFamilies);
        if (CeleritasVintage.options().advanced.useShaderStainedGlassAliases) {
            applyMappings(blockPropertiesMap, blockStateIds, MappingPass.ALIAS, expandedFamilies);
        }
        applyMappings(blockPropertiesMap, blockStateIds, MappingPass.NUMERIC, expandedFamilies);
        ShaderBlockMappings.apply(blockStateIds);

        return blockStateIds;
    }

    private static void applyMappings(Int2ObjectMap<List<IBlockEntry>> entriesByMaterial, Object2IntMap<IBlockState> idMap,
                                      MappingPass pass, Set<String> expandedFamilies) {
        entriesByMaterial.forEach((intId, entries) -> {
            for (IBlockEntry entry : entries) {
                addBlockStates(entry, idMap, intId, pass, expandedFamilies);
            }
        });
    }

    private static void collectVariantFamilies(IBlockEntry entry, Set<String> families) {
        if (entry.isTag()) {
            entry.expandEntries().forEach(nested -> collectVariantFamilies(nested, families));
            return;
        }
        String family = LegacyBlockAliases.variantFamily(entry.id().getNamespace(), entry.id().getName());
        if (family != null) {
            families.add(family);
        }
    }

    private static void addBlockStates(IBlockEntry entry, Object2IntMap<IBlockState> idMap, int intId, MappingPass pass, Set<String> expandedFamilies) {
        if (entry.isTag()) {
            entry.expandEntries().forEach(nested -> addBlockStates(nested, idMap, intId, pass, expandedFamilies));
            return;
        }

        NamespacedId id = entry.id();
        String name = id.getName();
        if ("minecraft".equals(id.getNamespace()) && !name.isEmpty() && name.charAt(0) >= '0' && name.charAt(0) <= '9') {
            Integer rawId = Ints.tryParse(name);
            if (rawId != null) {
                if (pass == MappingPass.NUMERIC) {
                    Block block = Block.getBlockById(rawId);
                    if (block != null && Block.getIdFromBlock(block) == rawId) {
                        addBlockStates(block, block.getRegistryName(), entry, idMap, intId);
                    }
                }
                return;
            }
        }
        if (pass == MappingPass.NUMERIC) return;

        List<LegacyBlockAliases.Target> aliases = CeleritasVintage.options().advanced.useShaderStainedGlassAliases
                ? LegacyBlockAliases.resolve(entry.id().getNamespace(), entry.id().getName(), entry.propertyPredicates())
                : null;
        if (aliases == null && CeleritasVintage.options().advanced.useShaderStainedGlassAliases) {
            aliases = LegacyBlockAliases.resolveBaseVariant(entry.id().getNamespace(), entry.id().getName(),
                    entry.propertyPredicates(), !entry.metadataIds().isEmpty(), expandedFamilies);
        }
        if (aliases != null) {
            if (pass == MappingPass.ALIAS) {
                for (LegacyBlockAliases.Target alias : aliases) {
                    addAliasStates(alias, entry, idMap, intId);
                }
            }
            return;
        }
        if (pass == MappingPass.ALIAS) {
            return;
        }

        for (ResourceLocation location : resolveLocations(entry.id(), entry, intId)) {
            Block block = Block.REGISTRY.getObject(location);
            if (block == null || (block == Blocks.AIR && !"air".equals(location.getPath()))) {
                continue;
            }

            addBlockStates(block, location, entry, idMap, intId);
        }
    }

    private static void addAliasStates(LegacyBlockAliases.Target alias, IBlockEntry entry,
                                       Object2IntMap<IBlockState> idMap, int intId) {
        ResourceLocation location = new ResourceLocation("minecraft", alias.name());
        Block block = Block.REGISTRY.getObject(location);
        if (block == null || block == Blocks.AIR) {
            return;
        }
        Map<IProperty<?>, String> properties = new HashMap<>();
        for (var predicate : alias.properties().entrySet()) {
            IProperty<?> property = findProperty(block, predicate.getKey());
            if (property == null) {
                return;
            }
            properties.put(property, predicate.getValue());
        }
        if (!entry.metadataIds().isEmpty()) {
            for (int metadata : entry.metadataIds()) {
                try {
                    IBlockState state = block.getStateFromMeta(metadata);
                    if (checkState(state, properties)) {
                        idMap.putIfAbsent(state, intId);
                    }
                } catch (RuntimeException ignored) {
                }
            }
        } else {
            for (IBlockState state : block.getBlockState().getValidStates()) {
                if (checkState(state, properties)) {
                    idMap.putIfAbsent(state, intId);
                }
            }
        }
    }

    private static void addBlockStates(Block block, ResourceLocation location, IBlockEntry entry,
                                       Object2IntMap<IBlockState> idMap, int intId) {
        Map<IProperty<?>, String> properties = resolveProperties(block, location, entry, intId);

        if (!entry.metadataIds().isEmpty()) {
            for (int metadata : entry.metadataIds()) {
                IBlockState state;
                try {
                    state = block.getStateFromMeta(metadata);
                } catch (RuntimeException ignored) {
                    continue;
                }
                if (properties.isEmpty() || checkState(state, properties)) {
                    idMap.putIfAbsent(state, intId);
                }
            }
            return;
        }

        for (IBlockState state : block.getBlockState().getValidStates()) {
            if (properties.isEmpty() || checkState(state, properties)) {
                idMap.putIfAbsent(state, intId);
            }
        }
    }

    private static List<ResourceLocation> resolveLocations(NamespacedId id, IBlockEntry entry, int intId) {
        List<ResourceLocation> locations = new ArrayList<>();
        String namespace = id.getNamespace();
        String name = id.getName();

        if (isModernGrassPlantAlias(namespace, name, entry, intId)) {
            addLocation(locations, namespace, "tallgrass");
            return locations;
        }

        addLocation(locations, namespace, name);

        if ("minecraft".equals(namespace)) {
            switch (name) {
                case "water" -> addLocation(locations, namespace, "flowing_water");
                case "flowing_water" -> addLocation(locations, namespace, "water");
                case "lava" -> addLocation(locations, namespace, "flowing_lava");
                case "flowing_lava" -> addLocation(locations, namespace, "lava");
                case "oak_leaves", "spruce_leaves", "birch_leaves", "jungle_leaves" ->
                        addLocation(locations, namespace, "leaves");
                case "acacia_leaves", "dark_oak_leaves" -> addLocation(locations, namespace, "leaves2");
                case "grass_block" -> addLocation(locations, namespace, "grass");
                case "short_grass" -> addLocation(locations, namespace, "tallgrass");
                case "tall_grass" -> addLocation(locations, namespace, "double_plant");
                case "dead_bush" -> addLocation(locations, namespace, "deadbush");
                case "sugar_cane" -> addLocation(locations, namespace, "reeds");
                case "lily_pad" -> addLocation(locations, namespace, "waterlily");
                case "cobweb" -> addLocation(locations, namespace, "web");
                case "redstone_lamp" -> addLocation(locations, namespace, "lit_redstone_lamp");
            }
        }

        return locations;
    }

    private static boolean isModernGrassPlantAlias(String namespace, String name, IBlockEntry entry, int intId) {
        if (!"minecraft".equals(namespace) || !"grass".equals(name)) {
            return false;
        }

        if (!entry.metadataIds().isEmpty() || !entry.propertyPredicates().isEmpty()) {
            return false;
        }

        return intId != 2 && intId != 10000 && intId != 10001 && intId != 10124 && intId != 10132;
    }

    private static void addLocation(List<ResourceLocation> locations, String namespace, String name) {
        ResourceLocation location = new ResourceLocation(namespace, name);
        if (!locations.contains(location)) {
            locations.add(location);
        }
    }

    private static Map<IProperty<?>, String> resolveProperties(Block block, ResourceLocation location,
                                                               IBlockEntry entry, int intId) {
        Map<IProperty<?>, String> properties = new HashMap<>();
        Map<String, String> predicates = entry.propertyPredicates();

        predicates.forEach((key, value) -> {
            IProperty<?> property = findProperty(block, key);
            if (property == null) {
                IRIS_LOGGER.warn("Warning while parsing block.{}: block {} has no property named {}", intId, location, key);
            } else {
                properties.put(property, value);
            }
        });

        String leafVariant = legacyLeafVariant(entry.id(), location);
        if (leafVariant != null && !predicates.containsKey("variant")) {
            IProperty<?> property = findProperty(block, "variant");
            if (property != null) {
                properties.put(property, leafVariant);
            }
        }

        return properties;
    }

    private static String legacyLeafVariant(NamespacedId id, ResourceLocation location) {
        if (!"minecraft".equals(id.getNamespace())
                || !("leaves".equals(location.getPath()) || "leaves2".equals(location.getPath()))) {
            return null;
        }

        return switch (id.getName()) {
            case "oak_leaves" -> "oak";
            case "spruce_leaves" -> "spruce";
            case "birch_leaves" -> "birch";
            case "jungle_leaves" -> "jungle";
            case "acacia_leaves" -> "acacia";
            case "dark_oak_leaves" -> "dark_oak";
            default -> null;
        };
    }

    private static IProperty<?> findProperty(Block block, String key) {
        for (IProperty<?> property : block.getBlockState().getProperties()) {
            if (property.getName().equals(key)) {
                return property;
            }
        }
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean checkState(IBlockState state, Map<IProperty<?>, String> expectedValues) {
        for (Map.Entry<IProperty<?>, String> condition : expectedValues.entrySet()) {
            IProperty property = condition.getKey();
            String actualValue = property.getName((Comparable) state.getValue(property));

            if (!condition.getValue().equals(actualValue)) {
                return false;
            }
        }

        return true;
    }
}
