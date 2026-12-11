package org.taumc.celeritas.impl.shaders;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class ShaderDimensionMappings {
    public static final ShaderDimensionMappings EMPTY = new ShaderDimensionMappings(Int2ObjectMaps.emptyMap(), Map.of());
    private static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private final Int2ObjectMap<NamespacedId> ids;
    private final Map<NamespacedId, NamespacedId> providers;

    private ShaderDimensionMappings(Int2ObjectMap<NamespacedId> ids, Map<NamespacedId, NamespacedId> providers) {
        this.ids = ids;
        this.providers = providers;
    }

    private static Reader openConfig(Path file) throws IOException {
        try {
            return Files.newBufferedReader(file);
        } catch (NoSuchFileException missing) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try {
                Files.writeString(file, """
                        {
                          "forge:underneath": "minecraft:the_nether"
                        }
                        """, StandardOpenOption.CREATE_NEW);
            } catch (FileAlreadyExistsException existing) {
                return Files.newBufferedReader(file);
            }
            return Files.newBufferedReader(file);
        }
    }

    public static ShaderDimensionMappings load(Path file) {
        try (Reader reader = openConfig(file)) {
            JsonElement root = new JsonParser().parse(reader);
            if (!root.isJsonObject()) throw new JsonParseException("Expected an object mapping dimensions to shader dimension IDs");
            Int2ObjectMap<NamespacedId> ids = new Int2ObjectOpenHashMap<>();
            Map<NamespacedId, NamespacedId> providers = new HashMap<>();
            for (var entry : root.getAsJsonObject().entrySet()) {
                String key = entry.getKey();
                JsonElement value = entry.getValue();
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || !RESOURCE_ID.matcher(value.getAsString()).matches()) {
                    throw new JsonParseException("Expected a namespaced shader dimension ID for '" + key + "'");
                }
                NamespacedId target = new NamespacedId(value.getAsString());
                if (RESOURCE_ID.matcher(key).matches()) {
                    providers.put(new NamespacedId(key), target);
                } else {
                    try {
                        int id = Integer.parseInt(key);
                        if (ids.put(id, target) != null) throw new JsonParseException("Duplicate dimension ID '" + key + "'");
                    } catch (NumberFormatException e) {
                        throw new JsonParseException("Expected a Forge dimension number or namespaced provider ID, got '" + key + "'", e);
                    }
                }
            }
            return new ShaderDimensionMappings(ids, providers);
        } catch (IOException | JsonParseException e) {
            IRIS_LOGGER.warn("Ignoring shader dimension mappings in {}: {}", file, e.getMessage());
            return EMPTY;
        }
    }

    public NamespacedId lookup(int dimension, NamespacedId provider) {
        NamespacedId target = this.ids.get(dimension);
        return target != null ? target : this.providers.get(provider);
    }
}
