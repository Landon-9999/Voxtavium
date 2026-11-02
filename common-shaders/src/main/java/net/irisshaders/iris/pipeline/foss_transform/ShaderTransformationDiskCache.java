package net.irisshaders.iris.pipeline.foss_transform;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonSerializer;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.taumc.glsl.ShaderParser;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.embeddedt.embeddium.compat.mc.PlatformUtilService.PLATFORM_UTIL;

public class ShaderTransformationDiskCache {
    private static final Gson GSON = new GsonBuilder()
            .registerTypeHierarchyAdapter(ChunkVertexType.class, (JsonSerializer<ChunkVertexType>) (type, ignored, context) -> {
                JsonObject data = new JsonObject();
                data.addProperty("class", type.getClass().getName());
                data.add("defines", context.serialize(type.getDefines()));
                return data;
            }).create();

    private final Path directory;

    ShaderTransformationDiskCache(Path root, String implementationFingerprint) {
        this.directory = root.resolve(implementationFingerprint);
    }

    public static Map<ShaderType, String> transformIfAbsent(ShaderTransformer.TransformKey<?> key,
                                                           Supplier<Map<ShaderType, String>> transformFn) {
        if (!ShaderTransformer.useCache || Holder.CACHE == null) {
            return transformFn.get();
        }
        return Holder.CACHE.getOrTransform(key, transformFn);
    }

    Map<ShaderType, String> getOrTransform(ShaderTransformer.TransformKey<?> key,
                                          Supplier<Map<ShaderType, String>> transformFn) {
        Path path = directory.resolve(cacheKey(key) + ".dat");
        try (var reader = new BufferedReader(new InputStreamReader(
                new InflaterInputStream(Files.newInputStream(path)), StandardCharsets.UTF_8))) {
            JsonElement data = JsonParser.parseReader(reader);
            if (!data.isJsonObject() || data.getAsJsonObject().size() != key.inputs().size()) {
                throw new IOException("Cached shader stages do not match the program");
            }
            Map<ShaderType, String> result = new EnumMap<>(ShaderType.class);
            for (ShaderType stage : key.inputs().keySet()) {
                JsonElement source = data.getAsJsonObject().get(stage.name());
                if (source == null || !source.isJsonPrimitive() || !source.getAsJsonPrimitive().isString()
                        || source.getAsString().isBlank()) {
                    throw new IOException("Missing or invalid cached shader source for " + stage);
                }
                result.put(stage, source.getAsString());
            }
            return result;
        } catch (NoSuchFileException ignored) {
        } catch (IOException | JsonParseException | SecurityException e) {
            IRIS_LOGGER.warn("Unable to read transformed shader cache entry, regenerating {}", path, e);
        }

        Map<ShaderType, String> result = transformFn.get();
        if (result == null || !result.keySet().equals(key.inputs().keySet())
                || result.values().stream().anyMatch(source -> source == null || source.isBlank())) {
            return result;
        }
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, "shader-", ".tmp");
            try (var writer = new BufferedWriter(new OutputStreamWriter(
                    new DeflaterOutputStream(Files.newOutputStream(temporary)), StandardCharsets.UTF_8))) {
                GSON.toJson(result, writer);
            }
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | SecurityException e) {
            IRIS_LOGGER.warn("Unable to write transformed shader cache entry {}", path, e);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException | SecurityException e) {
                    IRIS_LOGGER.warn("Unable to remove temporary shader cache entry {}", temporary, e);
                }
            }
        }
        return result;
    }

    private static String cacheKey(ShaderTransformer.TransformKey<?> key) {
        JsonObject data = new JsonObject();
        data.addProperty("patch", key.patchType().name());
        data.add("inputs", GSON.toJsonTree(key.inputs()));
        data.addProperty("parameterClass", key.params().getClass().getName());
        JsonObject parameters = GSON.toJsonTree(key.params()).getAsJsonObject();
        parameters.remove("type");
        parameters.remove("textureMap");
        if (key.params().getTextureMap() != null) {
            Map<String, String> textures = new TreeMap<>();
            key.params().getTextureMap().forEach((texture, replacement) -> textures.put(GSON.toJson(texture), replacement));
            parameters.add("textureMap", GSON.toJsonTree(textures));
        }
        data.add("parameters", parameters);
        return HexFormat.of().formatHex(digest().digest(GSON.toJson(canonicalize(data)).getBytes(StandardCharsets.UTF_8)));
    }

    private static JsonElement canonicalize(JsonElement value) {
        if (value.isJsonObject()) {
            JsonObject result = new JsonObject();
            Map<String, JsonElement> fields = new TreeMap<>();
            value.getAsJsonObject().entrySet().forEach(entry -> fields.put(entry.getKey(), entry.getValue()));
            fields.forEach((name, field) -> result.add(name, canonicalize(field)));
            return result;
        }
        if (value.isJsonArray()) {
            JsonArray result = new JsonArray();
            value.getAsJsonArray().forEach(element -> result.add(canonicalize(element)));
            return result;
        }
        return value;
    }

    static String fingerprint(List<Path> origins) throws IOException {
        MessageDigest digest = digest();
        digest.update("voxtavium-glsl-cache-1\0".getBytes(StandardCharsets.UTF_8));
        byte[] buffer = new byte[8192];
        for (Path origin : origins) {
            if (Files.isDirectory(origin)) {
                digest.update((byte) 'D');
                try (var paths = Files.walk(origin)) {
                    for (Path file : paths.filter(Files::isRegularFile).sorted().toList()) {
                        digest.update(origin.relativize(file).toString().replace('\\', '/').getBytes(StandardCharsets.UTF_8));
                        digest.update((byte) 0);
                        hashFile(digest, file, buffer);
                    }
                }
            } else {
                digest.update((byte) 'F');
                hashFile(digest, origin, buffer);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void hashFile(MessageDigest digest, Path file, byte[] buffer) throws IOException {
        digest.update(Long.toString(Files.size(file)).getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        try (var input = Files.newInputStream(file)) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path fileOrigin(URL location) throws IOException, URISyntaxException {
        while (location.openConnection() instanceof JarURLConnection jar) {
            location = jar.getJarFileURL();
        }
        if (!"file".equals(location.getProtocol())) {
            throw new IOException("Unsupported shader implementation origin " + location);
        }
        return Path.of(location.toURI());
    }

    static String implementationFingerprint() throws IOException, URISyntaxException {
        var origins = new LinkedHashSet<Path>();
        for (Class<?> type : List.of(ShaderTransformer.class, ShaderParser.class, ChunkVertexType.class)) {
            var source = type.getProtectionDomain().getCodeSource();
            if (source == null) {
                throw new IOException("Unknown code origin for " + type.getName());
            }
            origins.add(fileOrigin(source.getLocation()));
        }
        String resource = "assets/sodium/shaders/include/chunk_vertex.glsl";
        URL url = ShaderLoader.class.getResource("/" + resource);
        if (url == null) {
            throw new IOException("Missing bundled shader resource " + resource);
        }
        if (url.openConnection() instanceof JarURLConnection jar) {
            origins.add(fileOrigin(jar.getJarFileURL()));
        } else {
            Path root = fileOrigin(url);
            for (String ignored : resource.split("/")) {
                root = root.getParent();
            }
            origins.add(root);
        }
        return fingerprint(List.copyOf(origins));
    }

    private static ShaderTransformationDiskCache createCache() {
        try {
            return new ShaderTransformationDiskCache(PLATFORM_UTIL.getGameDir().resolve("voxtavium_shader_cache"),
                    implementationFingerprint());
        } catch (IOException | UncheckedIOException | URISyntaxException | IllegalArgumentException | SecurityException e) {
            IRIS_LOGGER.warn("Unable to fingerprint shader transformers; disk caching is disabled", e);
            return null;
        }
    }

    private static class Holder {
        private static final ShaderTransformationDiskCache CACHE = createCache();
    }
}
