package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.features.FeatureFlags;
import net.irisshaders.iris.gl.shader.StandardMacros;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.IrisDefines;
import net.irisshaders.iris.shaderpack.LanguageMap;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import net.irisshaders.iris.shaderpack.include.IncludeGraph;
import net.irisshaders.iris.shaderpack.include.ShaderPackSourceNames;
import net.irisshaders.iris.shaderpack.option.OrderBackedProperties;
import net.irisshaders.iris.shaderpack.option.ProfileSet;
import net.irisshaders.iris.shaderpack.option.ShaderPackOptions;
import net.irisshaders.iris.shaderpack.option.menu.OptionMenuContainer;
import net.irisshaders.iris.shaderpack.preprocessor.PropertiesPreprocessor;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

record ShaderPackSettingsData(ShaderPackOptions options, OptionMenuContainer menu, LanguageMap language) {
    static ShaderPackSettingsData from(ShaderPack pack) {
        return new ShaderPackSettingsData(pack.getShaderPackOptions(), pack.getMenuContainer(), pack.getLanguageMap());
    }

    static ImmutableList<StringPair> environmentDefines() {
        return ImmutableList.<StringPair>builder().addAll(StandardMacros.createStandardEnvironmentDefines())
                .addAll(IrisDefines.createIrisReplacements()).build();
    }

    static ShaderPackSettingsData load(String name, ImmutableList<StringPair> environmentDefines) throws IOException {
        Path source = IrisCommon.getShaderpacksDirectory().resolve(name);
        Map<String, String> values = new HashMap<>();
        Properties saved = readValues(IrisCommon.getShaderPackConfigPath(name));
        for (String key : saved.stringPropertyNames()) values.put(key, saved.getProperty(key));
        if (Files.isDirectory(source)) return parse(source.resolve("shaders"), values, environmentDefines);
        try (FileSystem zip = FileSystems.newFileSystem(source, ShaderPackSettingsData.class.getClassLoader())) {
            Path root = zip.getPath("/shaders");
            if (!Files.isDirectory(root)) {
                try (Stream<Path> paths = Files.walk(zip.getPath("/"))) {
                    root = paths.filter(Files::isDirectory).filter(path -> path.endsWith("shaders"))
                            .findFirst().orElseThrow(() -> new IOException("No shaders directory in " + name));
                }
            }
            return parse(root, values, environmentDefines);
        }
    }

    private static ShaderPackSettingsData parse(Path root, Map<String, String> values,
                                                ImmutableList<StringPair> environmentDefines) throws IOException {
        if (!Files.isDirectory(root)) throw new IOException("Missing shaders directory: " + root);
        ImmutableList.Builder<AbsolutePackPath> starts = ImmutableList.builder();
        ShaderPackSourceNames.findPresentSources(starts, root, AbsolutePackPath.fromAbsolutePath("/"),
                ShaderPackSourceNames.POTENTIAL_STARTS);
        String dimensionSource = readText(root.resolve("dimension.properties"));
        Properties dimensions = new OrderBackedProperties();
        if (dimensionSource != null) {
            dimensions.load(new StringReader(PropertiesPreprocessor.preprocessSource(dimensionSource, environmentDefines)));
        }
        List<String> directories = new ArrayList<>();
        if (dimensions.isEmpty()) {
            directories.add("world0");
            directories.add("world-1");
            directories.add("world1");
        } else {
            dimensions.forEach((key, value) -> {
                String dimension = (String) key;
                if (dimension.startsWith("dimension.")) directories.add(dimension.substring("dimension.".length()));
            });
        }
        for (String directory : directories) {
            ShaderPackSourceNames.findPresentSources(starts, root, AbsolutePackPath.fromAbsolutePath("/" + directory),
                    ShaderPackSourceNames.POTENTIAL_STARTS);
        }
        IncludeGraph graph = new IncludeGraph(root, starts.build());
        if (!graph.getFailures().isEmpty()) {
            throw new IOException("Failed to read shader includes: " + graph.getFailures().values());
        }
        ShaderPackOptions options = new ShaderPackOptions(graph, values);
        List<StringPair> defines = new ArrayList<>(environmentDefines);
        for (FeatureFlags flag : FeatureFlags.values()) {
            if (!flag.isUsable()) continue;
            defines.add(new StringPair("IRIS_FEATURE_" + flag.name(), ""));
            if (flag == FeatureFlags.TESSELLATION_SHADERS) {
                defines.add(new StringPair("IRIS_FEATURE_TESSELATION_SHADERS", ""));
            }
        }
        String propertySource = readText(root.resolve("shaders.properties"));
        ShaderProperties properties = propertySource == null ? ShaderProperties.empty()
                : new ShaderProperties(propertySource, options, defines);
        ProfileSet profiles = ProfileSet.fromTree(properties.getProfiles(), options.getOptionSet());
        return new ShaderPackSettingsData(options, new OptionMenuContainer(properties, options, profiles),
                new LanguageMap(root.resolve("lang")));
    }

    Map<String, String> values() {
        Map<String, String> values = new LinkedHashMap<>();
        var applied = this.options.getOptionValues();
        this.options.getOptionSet().getBooleanOptions().forEach((key, option) ->
                values.put(key, Boolean.toString(applied.getBooleanValueOrDefault(key))));
        this.options.getOptionSet().getStringOptions().forEach((key, option) ->
                values.put(key, applied.getStringValueOrDefault(key)));
        return values;
    }

    static void save(String name, Map<String, String> changes) throws IOException {
        Path path = IrisCommon.getShaderPackConfigPath(name);
        Properties values = readValues(path);
        values.putAll(changes);
        Files.createDirectories(path.getParent());
        try (OutputStream output = Files.newOutputStream(path)) {
            values.store(output, null);
        }
    }

    private static Properties readValues(Path path) throws IOException {
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            values.load(input);
        } catch (NoSuchFileException ignored) {
            return values;
        }
        return values;
    }

    private static String readText(Path path) throws IOException {
        try {
            return Files.readString(path, StandardCharsets.ISO_8859_1);
        } catch (NoSuchFileException ignored) {
            return null;
        }
    }
}
