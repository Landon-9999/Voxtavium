package org.taumc.celeritas.impl.shaders;

import com.google.gson.JsonParseException;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

final class ShaderMappingConfig {
    static final Pattern RESOURCE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private ShaderMappingConfig() {
    }

    static void read(Path file, String defaults, BiConsumer<String, String> add) throws IOException {
        try (var json = new JsonReader(open(file, defaults))) {
            if (json.peek() != JsonToken.BEGIN_OBJECT) throw new JsonParseException("Expected a JSON object");
            json.beginObject();
            while (json.hasNext()) {
                String key = json.nextName();
                if (json.peek() != JsonToken.STRING) {
                    json.skipValue();
                    IRIS_LOGGER.warn("Skipping '{}' in {}: expected a namespaced ID string", key, file);
                    continue;
                }
                String target = json.nextString();
                if (!RESOURCE_ID.matcher(target).matches()) {
                    IRIS_LOGGER.warn("Skipping '{}' in {}: '{}' is not a namespaced ID", key, file, target);
                    continue;
                }
                add.accept(key, target);
            }
            json.endObject();
            if (json.peek() != JsonToken.END_DOCUMENT) throw new JsonParseException("Unexpected trailing content");
        }
    }

    private static Reader open(Path file, String defaults) throws IOException {
        try {
            return Files.newBufferedReader(file);
        } catch (NoSuchFileException missing) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try {
                Files.writeString(file, defaults, StandardOpenOption.CREATE_NEW);
                return new StringReader(defaults);
            } catch (FileAlreadyExistsException existing) {
                return Files.newBufferedReader(file);
            }
        }
    }
}
