// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaderpack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public final class ShaderPackBlacklist {
    private static final List<NamedEntry> PACKS = List.of(
            named("noble", "noble"),
            named("makeup[-_\\s]*ultra[-_\\s]*fast", "makeup"),
            named("shrimple", "shrimple"),
            named("just[-_\\s]*colored[-_\\s]*lighting", "just_colored_lighting"),
            named("arc", "arc"),
            named("aurora", "aurora"),
            named("ebin", "ebin"),
            named("glimmer", "glimmer"),
            named("insanity", "insanity"),
            named("pegasus", "pegasus"),
            named("pixel[-_\\s]*perfect", "pixel_perfect"),
            named("red[-_\\s]*hat", "redhat"),
            named("render[-_\\s]*pearl", "renderpearl"),
            named("re[-_\\s]*shaded", "reshaded"),
            named("reverie[-_\\s]+beta", "reverie_beta"),
            named("soft[-_\\s]*voxels[-_\\s]*lite", "softvoxelslite"),
            named("stereo(?:['’]s|s)?[-_\\s]+default", "stereos_default"),
            named("visual[-_\\s]*vibrance", "visual_vibrance"),
            named("voyager", "voyager"));
    private static final Pattern NOBLE_IDENTITY = Pattern.compile(
            "(?im)^\\h*(?:#|/\\*)\\h*Noble\\h+Shaders\\h*(?:#|\\*/)?\\h*$");
    private static final List<Entry> ENTRIES = List.of(
            new Entry("shaders.properties", NOBLE_IDENTITY, "celeritas.shaders.blocked_noble"),
            new Entry("settings.glsl", NOBLE_IDENTITY, "celeritas.shaders.blocked_noble"));

    private ShaderPackBlacklist() {
    }

    private static NamedEntry named(String pattern, String key) {
        return new NamedEntry(Pattern.compile("(?i)^" + pattern + "(?=$|[^a-z]|v[0-9])"),
                "celeritas.shaders.blocked_" + key);
    }

    public static Optional<String> getPackNameBlockReason(String name, boolean bypass) {
        if (bypass) {
            return Optional.empty();
        }
        String path = name.replace('\\', '/');
        String normalized = path.substring(path.lastIndexOf('/') + 1).replaceAll("§.", "").strip();
        for (NamedEntry entry : PACKS) {
            if (entry.name().matcher(normalized).find()) {
                return Optional.of(entry.reason());
            }
        }
        return Optional.empty();
    }

    public static Optional<String> getShaderDirectoryBlockReason(Path shaders) throws IOException {
        return getShaderDirectoryBlockReason(shaders, false);
    }

    public static Optional<String> getShaderDirectoryBlockReason(Path shaders, boolean bypass) throws IOException {
        if (bypass) {
            return Optional.empty();
        }
        Path parent = shaders.getParent();
        if (parent != null && parent.getFileName() != null) {
            Optional<String> named = getPackNameBlockReason(parent.getFileName().toString(), false);
            if (named.isPresent()) {
                return named;
            }
        }
        for (Entry entry : ENTRIES) {
            Path source = shaders.resolve(entry.source());
            if (Files.isRegularFile(source) && matches(Files.readString(source), entry)) {
                return Optional.of(entry.reason());
            }
        }
        return Optional.empty();
    }

    public static Optional<String> getPackBlockReason(Path pack) throws IOException {
        return getPackBlockReason(pack, false);
    }

    public static Optional<String> getPackBlockReason(Path pack, boolean bypass) throws IOException {
        if (bypass) {
            return Optional.empty();
        }
        Optional<String> named = getPackNameBlockReason(pack.getFileName().toString(), false);
        if (named.isPresent()) {
            return named;
        }
        if (Files.isDirectory(pack)) {
            return getShaderDirectoryBlockReason(pack.resolve("shaders"));
        }
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var files = zip.entries();
            while (files.hasMoreElements()) {
                var file = files.nextElement();
                for (String component : file.getName().split("/")) {
                    Optional<String> nestedName = getPackNameBlockReason(component, false);
                    if (nestedName.isPresent() && file.getName().contains("/shaders/")) {
                        return nestedName;
                    }
                    if (component.equals("shaders")) {
                        break;
                    }
                }
                for (Entry entry : ENTRIES) {
                    String suffix = "shaders/" + entry.source();
                    if (!file.isDirectory() && (file.getName().equals(suffix) || file.getName().endsWith("/" + suffix))) {
                        try (var input = zip.getInputStream(file)) {
                            if (matches(new String(input.readAllBytes(), StandardCharsets.UTF_8), entry)) {
                                return Optional.of(entry.reason());
                            }
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static boolean matches(String source, Entry entry) {
        return entry.identity().matcher(source).find();
    }

    private record Entry(String source, Pattern identity, String reason) {
    }

    private record NamedEntry(Pattern name, String reason) {
    }
}
