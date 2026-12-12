package org.taumc.celeritas.impl.shaders;

import com.google.gson.JsonParseException;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.taumc.celeritas.impl.shaders.ShaderMappingConfig.RESOURCE_ID;

public final class ShaderBlockMappings {
    private static Map<ResourceLocation, ResourceLocation> aliases = Map.of();

    private ShaderBlockMappings() {
    }

    public static void reload(Path file) {
        try {
            var mappings = new HashMap<ResourceLocation, ResourceLocation>();
            ShaderMappingConfig.read(file, "{}\n", (key, target) -> {
                if (RESOURCE_ID.matcher(key).matches()) {
                    mappings.put(new ResourceLocation(key), new ResourceLocation(target));
                } else {
                    IRIS_LOGGER.warn("Skipping '{}' in {}: expected a namespaced source block ID", key, file);
                }
            });
            aliases = mappings;
        } catch (IOException | JsonParseException e) {
            IRIS_LOGGER.warn("Keeping previous shader block mappings; could not read {}: {}", file, e.getMessage());
        }
    }

    public static void apply(Object2IntMap<IBlockState> materials) {
        if (aliases.isEmpty() || materials.isEmpty()) return;
        var inherited = new Object2IntOpenHashMap<IBlockState>();
        aliases.forEach((sourceId, targetId) -> {
            if (!Block.REGISTRY.containsKey(sourceId) || !Block.REGISTRY.containsKey(targetId)) return;
            Block source = Block.REGISTRY.getObject(sourceId);
            Block target = Block.REGISTRY.getObject(targetId);
            for (IBlockState state : source.getBlockState().getValidStates()) {
                if (materials.containsKey(state)) continue;
                IBlockState projected = target.getDefaultState();
                for (IProperty<?> property : state.getPropertyKeys()) {
                    IProperty<?> other = target.getBlockState().getProperty(property.getName());
                    if (other != null) projected = withValue(projected, other, valueName(state, property));
                }
                int material = materials.getInt(projected);
                if (material != materials.defaultReturnValue()) inherited.put(state, material);
            }
        });
        materials.putAll(inherited);
    }

    private static <T extends Comparable<T>> String valueName(IBlockState state, IProperty<T> property) {
        return property.getName(state.getValue(property));
    }

    private static <T extends Comparable<T>> IBlockState withValue(IBlockState state, IProperty<T> property, String name) {
        var value = property.parseValue(name);
        return value.isPresent() ? state.withProperty(property, value.get()) : state;
    }
}
