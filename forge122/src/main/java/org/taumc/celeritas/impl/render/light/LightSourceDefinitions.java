package org.taumc.celeritas.impl.render.light;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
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
import java.util.regex.Pattern;

public final class LightSourceDefinitions {
    private static final String DEFAULT_RESOURCE = "/assets/celeritas/dynamic_lights.json";
    private static final Pattern REGISTRY_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static Definitions definitions = new Definitions(Map.of(), Map.of());

    private LightSourceDefinitions() {
    }

    public static void load() {
        load(ConfigPaths.resolve(PlatformUtil.getConfigDir().toPath(), ConfigPaths.DYNAMIC_LIGHTS_FILE));
    }

    static void load(Path path) {
        Definitions defaults;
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

    static ItemEmission getItemEmission(Item item, int metadata) {
        ItemDefinition definition = definitions.items.get(item);
        if (definition == null) {
            return null;
        }
        if (definition.metadata != null) {
            ItemEmission emission = definition.metadata.get(metadata);
            if (emission != null) {
                return emission;
            }
        }
        return definition.emission;
    }

    static int getEntityEmission(Entity entity) {
        Integer light = definitions.entities.get(entity.getClass());
        return light == null ? -1 : light;
    }

    private static InputStream openDefaults() throws IOException {
        InputStream stream = LightSourceDefinitions.class.getResourceAsStream(DEFAULT_RESOURCE);
        if (stream == null) {
            throw new IOException("Missing " + DEFAULT_RESOURCE);
        }
        return stream;
    }

    private static Definitions read(Reader reader) {
        JsonElement root = new JsonParser().parse(reader);
        if (!root.isJsonObject() || !root.getAsJsonObject().has("items")
                || !root.getAsJsonObject().get("items").isJsonArray()) {
            throw new JsonParseException("Expected an object containing an items array");
        }

        JsonObject object = root.getAsJsonObject();
        Map<Item, ItemDefinition> items = new IdentityHashMap<>();
        int index = 0;
        for (JsonElement element : root.getAsJsonObject().getAsJsonArray("items")) {
            if (!element.isJsonObject()) {
                throw new JsonParseException("items[" + index + "] must be an object");
            }
            JsonObject entry = element.getAsJsonObject();
            ResourceLocation id = identifier(entry.get("item"), "items[" + index + "].item");
            int light = integer(entry.get("light"), "items[" + index + "].light", 15);
            int metadata = entry.has("metadata")
                    ? integer(entry.get("metadata"), "items[" + index + "].metadata", Integer.MAX_VALUE) : -1;
            float radius = entry.has("radius")
                    ? radius(entry.get("radius"), "items[" + index + "].radius")
                    : DynamicLightFrame.DEFAULT_LIGHT_RADIUS;
            if (!Item.REGISTRY.containsKey(id)) {
                CeleritasVintage.logger().warn("Ignoring dynamic-light definition for unregistered item {}", id);
                index++;
                continue;
            }
            Item item = Item.REGISTRY.getObject(id);
            ItemDefinition definition = items.computeIfAbsent(item, ignored -> new ItemDefinition());
            ItemEmission emission = new ItemEmission(light, radius);
            if (metadata < 0) {
                definition.emission = emission;
            } else {
                if (definition.metadata == null) {
                    definition.metadata = new Int2ObjectOpenHashMap<>(2);
                }
                definition.metadata.put(metadata, emission);
            }
            index++;
        }
        Map<Class<? extends Entity>, Integer> entities = new IdentityHashMap<>();
        if (object.has("entities")) {
            if (!object.get("entities").isJsonArray()) {
                throw new JsonParseException("entities must be an array");
            }
            index = 0;
            for (JsonElement element : object.getAsJsonArray("entities")) {
                if (!element.isJsonObject()) {
                    throw new JsonParseException("entities[" + index + "] must be an object");
                }
                JsonObject entry = element.getAsJsonObject();
                ResourceLocation id = identifier(entry.get("entity"), "entities[" + index + "].entity");
                int light = integer(entry.get("light"), "entities[" + index + "].light", 15);
                Class<? extends Entity> type = EntityList.getClass(id);
                if (type == null) {
                    CeleritasVintage.logger().warn("Ignoring dynamic-light definition for unregistered entity {}", id);
                } else {
                    entities.put(type, light);
                }
                index++;
            }
        }
        return new Definitions(items, entities);
    }

    private static ResourceLocation identifier(JsonElement element, String field) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()
                || !REGISTRY_ID.matcher(element.getAsString()).matches()) {
            throw new JsonParseException(field + " must be a namespaced registry ID");
        }
        return new ResourceLocation(element.getAsString());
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

    private static float radius(JsonElement element, String field) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            try {
                float value = element.getAsFloat();
                if (Float.isFinite(value) && value > 0.0F) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        throw new JsonParseException(field + " must be a finite number greater than 0");
    }

    private record Definitions(Map<Item, ItemDefinition> items, Map<Class<? extends Entity>, Integer> entities) {
    }

    record ItemEmission(int light, float radius) {
    }

    private static final class ItemDefinition {
        private ItemEmission emission;
        private Int2ObjectOpenHashMap<ItemEmission> metadata;
    }
}
