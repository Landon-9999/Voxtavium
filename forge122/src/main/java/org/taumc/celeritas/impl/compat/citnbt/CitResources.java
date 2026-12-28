package org.taumc.celeritas.impl.compat.citnbt;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class CitResources implements IResourcePack {
    private static final Map<ResourceLocation, Source> SOURCES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, byte[]> MODELS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Optional<Alias>> RESOLVED = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> REGISTERED = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> SPRITES = new HashSet<>();
    private static final Set<String> EXTRA_SPRITE_SUFFIXES = new HashSet<>();
    private static final CitResources ALIASES = new CitResources();
    private static List<IResourcePack> originalPacks = List.of();
    private static boolean rulesPending;

    private record Source(IResourcePack pack, int priority) {
    }

    private record Alias(ResourceLocation raw, IResourcePack pack) {
    }

    private CitResources() {
    }

    public static Set<ResourceLocation> entries() {
        return Collections.unmodifiableSet(SOURCES.keySet());
    }

    public static int priority(ResourceLocation id) {
        return SOURCES.get(id).priority;
    }

    public static boolean isCtmPath(String path) {
        return isCtmPath(path, 0);
    }

    private static boolean isCtmPath(String path, int offset) {
        return path.startsWith("optifine/ctm/", offset) || path.startsWith("mcpatcher/ctm/", offset);
    }

    private static String looseDirectory(IResourcePack pack) {
        return switch (pack.getClass().getName()) {
            case "com.sabrepotato.citnbt.resources.FlattenedResourcePack",
                    "lumien.resourceloader.loader.NormalResourceLoader" -> "resources";
            case "lumien.resourceloader.loader.OverridingResourceLoader" -> "oresources";
            default -> null;
        };
    }

    private static boolean citDefinition(String path) {
        if (path.endsWith(".properties")) {
            return path.startsWith("optifine/cit/") || path.startsWith("mcpatcher/cit/")
                    || path.equals("optifine/cit.properties") || path.equals("mcpatcher/cit.properties");
        }
        return path.endsWith(".png") && (path.startsWith("optifine/cit/potion/") || path.startsWith("mcpatcher/cit/potion/"));
    }

    public static List<IResourcePack> prepare(List<IResourcePack> packs) {
        SOURCES.clear();
        MODELS.clear();
        RESOLVED.clear();
        REGISTERED.clear();
        SPRITES.clear();
        EXTRA_SPRITE_SUFFIXES.clear();
        originalPacks = List.of();
        CitAnimations.clear();
        boolean cit = false;
        boolean ctm = false;
        List<IResourcePack> result = new ArrayList<>(packs.size() + 1);
        for (IResourcePack pack : packs) {
            if (pack == ALIASES) continue;
            int priority = result.size();
            result.add(pack);
            File root;
            String loose = looseDirectory(pack);
            if (loose != null) {
                root = new File(Minecraft.getMinecraft().gameDir, loose);
            } else if (pack instanceof CitResourcePackAccessor accessor) {
                root = accessor.celeritas$citPackFile();
            } else {
                continue;
            }
            try {
                Source source = new Source(pack, priority);
                for (String name : CitPackFiles.scan(root, loose != null)) {
                    int slash = name.indexOf('/');
                    String path = name.substring(slash + 1);
                    ResourceLocation id = new ResourceLocation(name.substring(0, slash), path);
                    if (!cit && citDefinition(path)) cit = true;
                    if (!ctm && isCtmPath(path) && path.endsWith(".properties")) ctm = true;
                    SOURCES.put(id, source);
                }
            } catch (IOException exception) {
                CeleritasVintage.logger().warn("Unable to scan resource pack {}", root, exception);
            }
        }
        CitRegistry.beginReload(cit);
        rulesPending = cit;
        if (!cit && !ctm) return result;
        originalPacks = List.copyOf(result);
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
            if (!citDefinition(path)) continue;
            if (path.endsWith(".png")) {
                try {
                    rules.addAll(CitPotionRules.create(id));
                } catch (IllegalArgumentException exception) {
                    CeleritasVintage.logger().warn("Unable to load CIT potion texture {}", id, exception);
                }
                continue;
            }
            boolean global = path.equals("optifine/cit.properties") || path.equals("mcpatcher/cit.properties")
                    || path.equals("optifine/cit/cit.properties") || path.equals("mcpatcher/cit/cit.properties");
            try (InputStream stream = entry.getValue().pack.getInputStream(id)) {
                Properties properties = new Properties();
                properties.load(stream);
                if (global) {
                    if (entry.getValue().priority >= globalPriority) {
                        useGlint = Boolean.parseBoolean(properties.getProperty("useGlint", "true"));
                        globalPriority = entry.getValue().priority;
                    }
                } else {
                    if (path.endsWith(".cit.properties") && "resources".equals(looseDirectory(entry.getValue().pack))
                            && properties.getProperty("type", "item").equals("item") && Loader.isModLoaded("citnbt")) continue;
                    rules.add(CitRule.parse(id, properties));
                }
            } catch (IOException | IllegalArgumentException exception) {
                CeleritasVintage.logger().warn("Unable to load CIT rule {} from {}", id, entry.getValue().pack.getPackName(), exception);
            }
        }
        for (CitRule rule : rules) {
            if (rule.texture != null) registerRuleTexture(rule.type, rule.texture);
            for (ResourceLocation texture : rule.textures.values()) registerRuleTexture(rule.type, texture);
        }
        rules.sort(CitRule.ORDER);
        CitRegistry.replace(rules, useGlint);
        rulesPending = false;
    }

    private static boolean implicitAlias(String path, int offset) {
        if (!CitRegistry.enabled()) return isCtmPath(path, offset);
        return path.startsWith("optifine/", offset) || path.startsWith("mcpatcher/", offset);
    }

    private static void registerRuleTexture(CitRule.Type type, ResourceLocation texture) {
        if (type == CitRule.Type.ITEM) {
            registerSpriteAlias(texture);
        } else {
            ResourceLocation direct = CitArmorContext.texture(texture);
            String path = direct.getPath();
            if (!path.startsWith("textures/")) return;
            if (type == CitRule.Type.ARMOR || type == CitRule.Type.ELYTRA) {
                registerSpriteAlias(new ResourceLocation(direct.getNamespace(),
                        path.substring("textures/".length(), path.length() - ".png".length())));
            } else {
                registerTextureAlias(direct);
            }
        }
    }

    public static void registerCtmSpriteAlias(ResourceLocation sprite) {
        registerSpriteAlias(sprite);
    }

    static void registerSpriteAlias(ResourceLocation sprite) {
        if (implicitAlias(sprite.getPath(), 0) || !SPRITES.add(sprite)) return;
        registerSpriteFile(sprite, "");
        registerSpriteFile(sprite, "_n");
        registerSpriteFile(sprite, "_s");
        for (String suffix : EXTRA_SPRITE_SUFFIXES) registerSpriteFile(sprite, suffix);
    }

    public static void registerSpriteSuffix(String suffix) {
        if (!EXTRA_SPRITE_SUFFIXES.add(suffix)) return;
        for (ResourceLocation sprite : SPRITES) registerSpriteFile(sprite, suffix);
    }

    private static void registerSpriteFile(ResourceLocation sprite, String suffix) {
        registerTextureAlias(new ResourceLocation(sprite.getNamespace(), "textures/" + sprite.getPath() + suffix + ".png"));
    }

    private static void registerTextureAlias(ResourceLocation texture) {
        REGISTERED.add(texture);
        REGISTERED.add(new ResourceLocation(texture.getNamespace(), texture.getPath() + ".mcmeta"));
    }

    private static Optional<Alias> alias(ResourceLocation location) {
        String path = location.getPath();
        if (path.startsWith("textures/")) {
            if (!REGISTERED.contains(location) && !implicitAlias(path, "textures/".length())) return Optional.empty();
        } else if (!path.startsWith("models/") || !implicitAlias(path, "models/".length())) {
            return Optional.empty();
        }
        return RESOLVED.computeIfAbsent(location, CitResources::resolveAlias);
    }

    private static Optional<Alias> resolveAlias(ResourceLocation location) {
        String path = location.getPath();
        ResourceLocation raw = new ResourceLocation(location.getNamespace(), path.substring(path.indexOf('/') + 1));
        for (int i = originalPacks.size() - 1; i >= 0; i--) {
            IResourcePack pack = originalPacks.get(i);
            if (!pack.resourceExists(raw)) continue;
            for (int j = originalPacks.size() - 1; j >= i; j--) {
                if (originalPacks.get(j).resourceExists(location)) return Optional.empty();
            }
            return Optional.of(new Alias(raw, pack));
        }
        return Optional.empty();
    }

    @Override
    public InputStream getInputStream(ResourceLocation id) throws IOException {
        Alias source = alias(id).orElseThrow(() -> new FileNotFoundException(id.toString()));
        ResourceLocation raw = source.raw;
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
        return alias(location).isPresent();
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
