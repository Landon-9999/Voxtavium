package org.taumc.celeritas.impl.shaders;

import com.google.gson.JsonParseException;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class ShaderItemMappings {
    private ShaderItemMappings() {
    }

    public static Map<NamespacedId, NamespacedId> load(Path file, Map<NamespacedId, NamespacedId> previous) {
        var aliases = new HashMap<NamespacedId, NamespacedId>();
        try {
            ShaderMappingConfig.read(file, "{}\n", (key, target) -> {
                if (ShaderMappingConfig.RESOURCE_ID.matcher(key).matches()) {
                    aliases.put(new NamespacedId(key), new NamespacedId(target));
                } else {
                    IRIS_LOGGER.warn("Skipping '{}' in {}: expected a namespaced source item ID", key, file);
                }
            });
            return aliases.equals(previous) ? previous : Map.copyOf(aliases);
        } catch (IOException | JsonParseException e) {
            IRIS_LOGGER.warn("Keeping previous shader item mappings; could not read {}: {}", file, e.getMessage());
            return previous;
        }
    }
}
