package org.taumc.celeritas.impl.render.light;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.config.ConfigPaths;
import org.taumc.celeritas.impl.util.PlatformUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;

public final class ItemLightDefinitions {
    private static final String DEFAULT_RESOURCE = "/assets/celeritas/dynamic_lights.json";
    private static Map<Item, Definition> definitions = Map.of();

    private ItemLightDefinitions() {
    }

    public static void load() {
        load(ConfigPaths.resolve(PlatformUtil.getConfigDir().toPath(), ConfigPaths.DYNAMIC_LIGHTS_FILE));
    }

    static void load(Path path) {
        Map<Item, Definition> defaults;
        try (InputStream stream = openDefaults();
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            defaults = read(reader);
        } catch (IOException | JsonParseException exception) {
            throw new IllegalStateException("Could not read bundled dynamic-light definitions", exception);
        }

        if (Files.notExists(path)) {
            try {
                Files.createDirectories(path.getParent());
                try (InputStream stream = openDefaults()) {
                    Files.copy(stream, path);
                }
            } catch (IOException exception) {
                CeleritasVintage.logger().error("Could not create {}; using bundled dynamic-light definitions", path, exception);
            }
            definitions = defaults;
            return;
        }

        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            definitions = read(reader);
        } catch (IOException | JsonParseException exception) {
            CeleritasVintage.logger().error("Could not load {}; using bundled dynamic-light definitions without changing the file", path, exception);
            definitions = defaults;
        }
    }

    static int getEmission(Item item, int metadata) {
        Definition definition = definitions.get(item);
        if (definition == null) {
            return -1;
        }
        if (definition.metadata != null) {
            int light = definition.metadata.get(metadata);
            if (light >= 0) {
                return light;
            }
        }
        return definition.light;
    }

    private static InputStream openDefaults() throws IOException {
        InputStream stream = ItemLightDefinitions.class.getResourceAsStream(DEFAULT_RESOURCE);
        if (stream == null) {
            throw new IOException("Missing " + DEFAULT_RESOURCE);
        }
        return stream;
    }

    private static Map<Item, Definition> read(Reader reader) {
        JsonElement root = new JsonParser().parse(reader);
        if (!root.isJsonObject() || !root.getAsJsonObject().has("items")
                || !root.getAsJsonObject().get("items").isJsonArray()) {
            throw new JsonParseException("Expected an object containing an items array");
        }

        Map<Item, Definition> result = new IdentityHashMap<>();
        int index = 0;
        for (JsonElement element : root.getAsJsonObject().getAsJsonArray("items")) {
            if (!element.isJsonObject()) {
                throw new JsonParseException("items[" + index + "] must be an object");
            }
            JsonObject entry = element.getAsJsonObject();
            JsonElement name = entry.get("item");
            if (name == null || !name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()
                    || !name.getAsString().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                throw new JsonParseException("items[" + index + "].item must be a namespaced item ID");
            }
            int light = integer(entry.get("light"), "items[" + index + "].light", 15);
            int metadata = entry.has("metadata")
                    ? integer(entry.get("metadata"), "items[" + index + "].metadata", Integer.MAX_VALUE) : -1;
            ResourceLocation id = new ResourceLocation(name.getAsString());
            if (!Item.REGISTRY.containsKey(id)) {
                CeleritasVintage.logger().warn("Ignoring dynamic-light definition for unregistered item {}", id);
                index++;
                continue;
            }
            Item item = Item.REGISTRY.getObject(id);
            Definition definition = result.computeIfAbsent(item, ignored -> new Definition());
            if (metadata < 0) {
                definition.light = light;
            } else {
                if (definition.metadata == null) {
                    definition.metadata = new Int2IntOpenHashMap(2);
                    definition.metadata.defaultReturnValue(-1);
                }
                definition.metadata.put(metadata, light);
            }
            index++;
        }
        return result;
    }

    private static int integer(JsonElement element, String field, int maximum) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new JsonParseException(field + " must be an integer from 0 to " + maximum);
        }
        try {
            int value = element.getAsBigDecimal().intValueExact();
            if (value >= 0 && value <= maximum) {
                return value;
            }
        } catch (ArithmeticException | NumberFormatException ignored) {
        }
        throw new JsonParseException(field + " must be an integer from 0 to " + maximum);
    }

    private static final class Definition {
        private int light = -1;
        private Int2IntOpenHashMap metadata;
    }
}
