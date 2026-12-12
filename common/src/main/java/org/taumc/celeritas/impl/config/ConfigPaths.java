package org.taumc.celeritas.impl.config;

import java.nio.file.Path;

public final class ConfigPaths {
    public static final String OPTIONS_FILE = "options.json";
    public static final String SHADERS_FILE = "shaders.properties";
    public static final String SHADER_DIMENSIONS_FILE = "shader-dimensions.json";
    public static final String SHADER_BLOCKS_FILE = "shader-blocks.json";
    public static final String SHADER_ITEMS_FILE = "shader-items.json";
    public static final String DYNAMIC_LIGHTS_FILE = "dynamic-lights.json";
    public static final String MIXINS_FILE = "mixins.properties";

    private ConfigPaths() {
    }

    public static Path resolve(Path configRoot, String fileName) {
        return configRoot.resolve("voxtavium").resolve(fileName);
    }
}
