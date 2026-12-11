package org.taumc.celeritas.impl.compat.citnbt;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.AbstractResourcePack;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.mixin.compat.citnbt.CitResourcePackAccessor;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

public final class CitResources implements IResourcePack {
    private static final Map<ResourceLocation, Source> SOURCES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, byte[]> MODELS = new HashMap<>();
    private static final CitResources ALIASES = new CitResources();
    private static List<IResourcePack> originalPacks = List.of();
    private static boolean rulesPending;

    private record Source(IResourcePack pack, int priority) {
    }

    private CitResources() {
    }

    public static Set<ResourceLocation> entries() {
        return Collections.unmodifiableSet(SOURCES.keySet());
    }

    public static List<IResourcePack> prepare(List<IResourcePack> packs) {
        SOURCES.clear();
        MODELS.clear();
        originalPacks = List.of();
        CitAnimations.clear();
        CitRegistry.discover();
        if (!CitRegistry.enabled()) return packs;
        List<IResourcePack> result = new ArrayList<>(packs.size() + 1);
        for (IResourcePack pack : packs) {
            if (pack == ALIASES) continue;
            int priority = result.size();
            result.add(pack);
            File root;
            boolean flattened = false;
            if (pack instanceof AbstractResourcePack) {
                root = ((CitResourcePackAccessor) pack).celeritas$citPackFile();
            } else if (pack.getClass().getName().equals("com.sabrepotato.citnbt.resources.FlattenedResourcePack")) {
                root = new File(Minecraft.getMinecraft().gameDir, "resources");
                flattened = true;
            } else {
                continue;
            }
            try {
                for (String name : CitPackFiles.scan(root, flattened)) {
                    int slash = name.indexOf('/');
                    ResourceLocation id = new ResourceLocation(name.substring(0, slash), name.substring(slash + 1));
                    SOURCES.put(id, new Source(pack, priority));
                }
            } catch (IOException exception) {
                CeleritasVintage.logger().warn("Unable to scan CIT resources in {}", root, exception);
            }
        }
        originalPacks = List.copyOf(result);
        rulesPending = true;
        result.add(ALIASES);
        return result;
    }

    static void resolveRules() {
        if (!rulesPending) return;
        List<CitRule> rules = new ArrayList<>();
        boolean useGlint = true;
        int globalPriority = -1;
        for (var entry : SOURCES.entrySet()) {
            ResourceLocation id = entry.getKey();
            String path = id.getPath();
            if (path.endsWith(".png")) {
                try {
                    rules.addAll(CitPotionRules.create(id));
                } catch (IllegalArgumentException exception) {
                    CeleritasVintage.logger().warn("Unable to load CIT potion texture {}", id, exception);
                }
            }
            if (!path.endsWith(".properties")) continue;
            boolean global = path.equals("optifine/cit.properties") || path.equals("mcpatcher/cit.properties")
                    || path.equals("optifine/cit/cit.properties") || path.equals("mcpatcher/cit/cit.properties");
            if (!global && !(path.startsWith("optifine/cit/") || path.startsWith("mcpatcher/cit/"))) continue;
            try (InputStream stream = entry.getValue().pack.getInputStream(id)) {
                Properties properties = new Properties();
                properties.load(stream);
                if (global) {
                    if (entry.getValue().priority >= globalPriority) {
                        useGlint = Boolean.parseBoolean(properties.getProperty("useGlint", "true"));
                        globalPriority = entry.getValue().priority;
                    }
                } else {
                    rules.add(CitRule.parse(id, properties));
                }
            } catch (IOException | IllegalArgumentException exception) {
                CeleritasVintage.logger().warn("Unable to load CIT rule {} from {}", id, entry.getValue().pack.getPackName(), exception);
            }
        }
        rules.sort(CitRule.ORDER);
        CitRegistry.replace(rules, useGlint);
        rulesPending = false;
    }

    private static ResourceLocation original(ResourceLocation id) {
        String path = id.getPath();
        if (path.startsWith("textures/")) {
            return new ResourceLocation(id.getNamespace(), path.substring(9));
        }
        if (path.startsWith("models/optifine/") || path.startsWith("models/mcpatcher/")) {
            return new ResourceLocation(id.getNamespace(), path.substring(7));
        }
        return null;
    }

    private static Source source(ResourceLocation location) {
        for (int i = originalPacks.size() - 1; i >= 0; i--) {
            if (originalPacks.get(i).resourceExists(location)) return new Source(originalPacks.get(i), i);
        }
        return null;
    }

    private static Source alias(ResourceLocation location) {
        ResourceLocation raw = original(location);
        if (raw == null) return null;
        Source alias = source(raw);
        if (alias == null) return null;
        Source canonical = source(location);
        return canonical == null || alias.priority > canonical.priority ? alias : null;
    }

    @Override
    public InputStream getInputStream(ResourceLocation id) throws IOException {
        ResourceLocation raw = original(id);
        Source source = alias(id);
        if (source == null) throw new FileNotFoundException(id.toString());
        if (!id.getPath().startsWith("models/") || !id.getPath().endsWith(".json")) {
            return source.pack.getInputStream(raw);
        }
        byte[] bytes = MODELS.get(raw);
        if (bytes == null) {
            try (var stream = source.pack.getInputStream(raw);
                    var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                JsonObject json = new JsonParser().parse(reader).getAsJsonObject();
                rewrite(json, raw);
                bytes = json.toString().getBytes(StandardCharsets.UTF_8);
                MODELS.put(raw, bytes);
            } catch (RuntimeException exception) {
                throw new IOException("Invalid CIT model " + raw, exception);
            }
        }
        return new ByteArrayInputStream(bytes);
    }

    private static void rewrite(JsonObject json, ResourceLocation source) {
        if (json.has("parent")) {
            json.addProperty("parent", CitPaths.resolve(source.toString(), json.get("parent").getAsString(), true));
        }
        if (json.has("textures")) {
            for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("textures").entrySet()) {
                String value = entry.getValue().getAsString();
                if (!value.startsWith("#")) entry.setValue(new com.google.gson.JsonPrimitive(CitPaths.resolve(source.toString(), value, false)));
            }
        }
        if (json.has("overrides")) {
            for (JsonElement element : json.getAsJsonArray("overrides")) {
                JsonObject override = element.getAsJsonObject();
                if (override.has("model")) {
                    override.addProperty("model", CitPaths.resolve(source.toString(), override.get("model").getAsString(), true));
                }
            }
        }
    }

    @Override
    public boolean resourceExists(ResourceLocation location) {
        ResourceLocation raw = original(location);
        return raw != null && alias(location) != null;
    }

    @Override
    public Set<String> getResourceDomains() {
        Set<String> domains = new java.util.HashSet<>();
        for (ResourceLocation id : SOURCES.keySet()) domains.add(id.getNamespace());
        for (IResourcePack pack : originalPacks) domains.addAll(pack.getResourceDomains());
        return domains;
    }

    @Override
    public <T extends IMetadataSection> T getPackMetadata(MetadataSerializer serializer, String section) {
        return null;
    }

    @Override
    public BufferedImage getPackImage() throws IOException {
        throw new FileNotFoundException("CIT resource aliases have no pack image");
    }

    @Override
    public String getPackName() {
        return "Voxtavium CIT resource aliases";
    }
}
