package org.taumc.celeritas.impl.shaders;

import com.google.gson.JsonParseException;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.taumc.celeritas.impl.shaders.ShaderMappingConfig.RESOURCE_ID;

public final class ShaderDimensionMappings {
    public static final ShaderDimensionMappings EMPTY = new ShaderDimensionMappings(Int2ObjectMaps.emptyMap(), Map.of());
    private final Int2ObjectMap<NamespacedId> ids;
    private final Map<NamespacedId, NamespacedId> providers;

    private ShaderDimensionMappings(Int2ObjectMap<NamespacedId> ids, Map<NamespacedId, NamespacedId> providers) {
        this.ids = ids;
        this.providers = providers;
    }

    public ShaderDimensionMappings reload(Path file) {
        Int2ObjectMap<NamespacedId> ids = new Int2ObjectOpenHashMap<>();
        Map<NamespacedId, NamespacedId> providers = new HashMap<>();
        try {
            ShaderMappingConfig.read(file, """
                    {
                      "forge:underneath": "minecraft:the_nether"
                    }
                    """, (key, value) -> {
                NamespacedId target = new NamespacedId(value);
                if (RESOURCE_ID.matcher(key).matches()) {
                    providers.put(new NamespacedId(key), target);
                } else {
                    try {
                        int id = Integer.parseInt(key);
                        if (ids.putIfAbsent(id, target) != null) {
                            IRIS_LOGGER.warn("Skipping '{}' in {}: duplicate numeric dimension ID", key, file);
                        }
                    } catch (NumberFormatException e) {
                        IRIS_LOGGER.warn("Skipping '{}' in {}: expected a Forge dimension number or namespaced provider ID", key, file);
                    }
                }
            });
            return new ShaderDimensionMappings(ids, providers);
        } catch (IOException | JsonParseException e) {
            IRIS_LOGGER.warn("Keeping previous shader dimension mappings; could not read {}: {}", file, e.getMessage());
            return this;
        }
    }

    public NamespacedId lookup(int dimension, NamespacedId provider) {
        NamespacedId target = this.ids.get(dimension);
        return target != null ? target : this.providers.get(provider);
    }
}
