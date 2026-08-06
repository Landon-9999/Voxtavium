package net.irisshaders.iris.shaderpack;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.shaderpack.option.OptionSet;
import net.irisshaders.iris.shaderpack.option.values.OptionValues;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ShaderCloudDetector {
    private static final Pattern CLOUD_IDENTIFIER = Pattern.compile("\\b([A-Za-z_][A-Za-z0-9_]*cloud[A-Za-z0-9_]*)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOUD_FUNCTION = Pattern.compile("\\b([A-Za-z_][A-Za-z0-9_]*cloud[A-Za-z0-9_]*)\\s*\\(", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOUD_LAYER_OPTION = Pattern.compile("CLOUDS?_?LAYER_?\\d+_?(?:ENABLED)?");

    private ShaderCloudDetector() {
    }

    public static boolean detect(ProgramSet programSet) {
        Optional<Boolean> configured = detectConfiguredClouds(programSet.getPack());
        if (configured.isPresent()) {
            return configured.get();
        }

        Counter counter = new Counter();
        scan(programSet.getBegin(), counter);
        scan(programSet.getPrepare(), counter);
        scan(programSet.getDeferred(), counter);
        scan(programSet.getComposite(), counter);
        programSet.getCompositeFinal().ifPresent(source -> scan(source, counter));
        return counter.functions >= 2 && counter.identifiers >= 12;
    }

    private static Optional<Boolean> detectConfiguredClouds(ShaderPack pack) {
        OptionSet options = pack.getShaderPackOptions().getOptionSet();
        OptionValues values = pack.getShaderPackOptions().getOptionValues();
        boolean found = false;
        boolean resolved = false;
        boolean enabled = false;

        for (String name : options.getBooleanOptions().keySet()) {
            if (!isCloudMasterOption(name)) {
                continue;
            }
            found = true;
            resolved = true;
            enabled |= values.getBooleanValueOrDefault(name);
        }

        for (String name : options.getStringOptions().keySet()) {
            if (!isCloudMasterOption(name)) {
                continue;
            }
            found = true;
            Optional<Boolean> value = getStringOptionValue(name, values.getStringValueOrDefault(name));
            if (value.isPresent()) {
                resolved = true;
                enabled |= value.get();
            }
        }

        return found && resolved ? Optional.of(enabled) : Optional.empty();
    }

    private static boolean isCloudMasterOption(String name) {
        String normalized = name.toUpperCase(Locale.ROOT).replace('-', '_');
        return normalized.equals("CLOUDS")
                || normalized.equals("VOLUMETRIC_CLOUDS")
                || normalized.equals("VOLUMETRICCLOUDS")
                || normalized.equals("PLANAR_CLOUDS")
                || normalized.equals("SHADER_CLOUDS")
                || normalized.equals("CLOUD_STYLE")
                || normalized.equals("CLOUD_STYLE_DEFINE")
                || normalized.equals("CLOUD_TYPE")
                || normalized.equals("CLOUD_MODE")
                || CLOUD_LAYER_OPTION.matcher(normalized).matches();
    }

    private static Optional<Boolean> getStringOptionValue(String name, String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (name.equalsIgnoreCase("CLOUD_STYLE_DEFINE") && normalized.equals("-1")) {
            return Optional.empty();
        }
        return Optional.of(!normalized.equals("0")
                && !(name.equalsIgnoreCase("CLOUD_STYLE_DEFINE") && normalized.equals("50"))
                && !normalized.equals("off")
                && !normalized.equals("false")
                && !normalized.equals("none")
                && !normalized.equals("disabled")
                && !normalized.equals("vanilla"));
    }

    private static void scan(ProgramSource[] sources, Counter counter) {
        for (ProgramSource source : sources) {
            if (source != null && source.isValid()) {
                scan(source, counter);
            }
        }
    }

    private static void scan(ProgramSource source, Counter counter) {
        String fragment = source.getSource(ShaderType.FRAGMENT).orElse("");
        Matcher identifiers = CLOUD_IDENTIFIER.matcher(fragment);
        while (identifiers.find()) {
            String identifier = identifiers.group(1).toLowerCase(Locale.ROOT);
            if (!identifier.contains("shadow") && !identifier.contains("fog")) {
                counter.identifiers++;
            }
        }

        Matcher functions = CLOUD_FUNCTION.matcher(fragment);
        while (functions.find()) {
            String function = functions.group(1).toLowerCase(Locale.ROOT);
            if (!function.contains("shadow") && !function.contains("fog")) {
                counter.functions++;
            }
        }
    }

    private static final class Counter {
        private int identifiers;
        private int functions;
    }
}
