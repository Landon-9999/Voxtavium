package org.taumc.celeritas.impl.render.sky.custom;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.AbstractResourcePack;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.citnbt.CitPackFiles;
import org.taumc.celeritas.impl.compat.citnbt.CitPaths;
import org.taumc.celeritas.mixin.compat.citnbt.CitResourcePackAccessor;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CustomSkyResources {
    private static final Pattern PROPERTIES = Pattern.compile("(optifine|mcpatcher)/sky/world(-?[0-9]+)/(sky([0-9]+)|sun|moon_phases)\\.properties");
    private static final Comparator<Candidate> ORDER = Comparator.comparingInt(Candidate::dimension)
            .thenComparingInt(Candidate::celestial)
            .thenComparing(Candidate::number)
            .thenComparing(candidate -> candidate.properties.toString());
    private static volatile Int2ObjectMap<Dimension> dimensions = Int2ObjectMaps.emptyMap();

    public record Layer(ResourceLocation texture, CustomSkyLayer settings) {
    }

    private record Key(String namespace, int dimension, String name) {
    }

    private record Candidate(ResourceLocation properties, int dimension, BigInteger number, int celestial,
                             int priority, boolean modern) {
    }

    private record TextureSize(int width, int height) {
    }

    private record Dimension(List<Layer> layers, Layer sun, Layer moon) {
    }

    private static final class DimensionBuilder {
        private final List<Layer> layers = new ArrayList<>();
        private Layer sun;
        private Layer moon;
    }

    private CustomSkyResources() {
    }

    public static List<Layer> layers(int dimension) {
        Dimension value = dimensions.get(dimension);
        return value == null ? List.of() : value.layers;
    }

    public static Layer celestial(int dimension, boolean moon) {
        Dimension value = dimensions.get(dimension);
        return value == null ? null : moon ? value.moon : value.sun;
    }

    public static void reload(List<IResourcePack> packs, IResourceManager resources) {
        dimensions = Int2ObjectMaps.emptyMap();
        Map<Key, Candidate> candidates = new HashMap<>();
        for (int priority = 0; priority < packs.size(); priority++) {
            IResourcePack pack = packs.get(priority);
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
                    String namespace = name.substring(0, slash);
                    String path = name.substring(slash + 1);
                    Matcher matcher = PROPERTIES.matcher(path);
                    if (!matcher.matches()) continue;
                    int dimension;
                    try {
                        dimension = Integer.parseInt(matcher.group(2));
                    } catch (NumberFormatException exception) {
                        CeleritasVintage.logger().warn("Invalid custom sky dimension in {}", name);
                        continue;
                    }
                    String layerName = matcher.group(3);
                    int celestial = layerName.equals("sun") ? 1 : layerName.equals("moon_phases") ? 2 : 0;
                    BigInteger number = celestial == 0 ? new BigInteger(matcher.group(4)) : BigInteger.ZERO;
                    Candidate candidate = new Candidate(new ResourceLocation(namespace, path), dimension, number,
                            celestial, priority, matcher.group(1).equals("optifine"));
                    Key key = new Key(namespace, dimension, layerName);
                    Candidate previous = candidates.get(key);
                    if (previous == null || candidate.priority > previous.priority
                            || candidate.priority == previous.priority && candidate.modern && !previous.modern) {
                        candidates.put(key, candidate);
                    }
                }
            } catch (IOException exception) {
                CeleritasVintage.logger().warn("Unable to scan custom skies in {}", root, exception);
            }
        }
        List<Candidate> ordered = new ArrayList<>(candidates.values());
        ordered.sort(ORDER);
        Map<Integer, DimensionBuilder> loaded = new HashMap<>();
        Map<ResourceLocation, TextureSize> textures = new HashMap<>();
        for (Candidate candidate : ordered) {
            try {
                Properties properties = new Properties();
                try (var resource = resources.getResource(candidate.properties);
                     var stream = resource.getInputStream()) {
                    properties.load(stream);
                }
                CustomSkyLayer settings = CustomSkyLayer.parse(properties);
                ResourceLocation texture = source(candidate.properties, settings.source);
                TextureSize size = textures.get(texture);
                if (size == null) {
                    try {
                        size = textureSize(resources, texture);
                    } catch (FileNotFoundException exception) {
                        if (settings.source != null || candidate.celestial == 0) throw exception;
                        texture = new ResourceLocation("minecraft", candidate.celestial == 1
                                ? "textures/environment/sun.png" : "textures/environment/moon_phases.png");
                        size = textures.get(texture);
                        if (size == null) size = textureSize(resources, texture);
                    }
                    textures.put(texture, size);
                }
                if (candidate.celestial == 0) validateLayout(texture, size);
                Layer layer = new Layer(texture, settings);
                DimensionBuilder dimension = loaded.computeIfAbsent(candidate.dimension, ignored -> new DimensionBuilder());
                if (candidate.celestial == 1) {
                    dimension.sun = layer;
                } else if (candidate.celestial == 2) {
                    dimension.moon = layer;
                } else {
                    dimension.layers.add(layer);
                }
            } catch (IOException | IllegalArgumentException exception) {
                CeleritasVintage.logger().warn("Unable to load custom sky layer {}", candidate.properties, exception);
            }
        }
        Int2ObjectMap<Dimension> replacement = new Int2ObjectOpenHashMap<>();
        for (var entry : loaded.entrySet()) {
            DimensionBuilder value = entry.getValue();
            replacement.put(entry.getKey().intValue(), new Dimension(List.copyOf(value.layers), value.sun, value.moon));
        }
        dimensions = Int2ObjectMaps.unmodifiable(replacement);
    }

    private static ResourceLocation source(ResourceLocation properties, String source) {
        if (source == null) {
            String path = properties.getPath();
            return new ResourceLocation(properties.getNamespace(), path.substring(0, path.length() - 11) + ".png");
        }
        String path = source.trim();
        if (path.isEmpty()) throw new IllegalArgumentException("Empty custom sky texture path");
        for (String segment : path.split("/")) {
            if (segment.equals("..")) throw new IllegalArgumentException("Invalid custom sky texture path: " + source);
        }
        if (path.startsWith("/assets/")) path = path.substring(1);
        if (path.startsWith("~/") && properties.getPath().startsWith("mcpatcher/")) {
            path = "/mcpatcher/" + path.substring(2);
        } else if (path.indexOf(':') < 0 && path.indexOf('/') < 0) {
            path = '/' + path;
        }
        ResourceLocation result = new ResourceLocation(CitPaths.resolveResource(properties.toString(), path));
        if (!result.getPath().matches("[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("Invalid custom sky texture path: " + source);
        }
        return result;
    }

    private static TextureSize textureSize(IResourceManager resources, ResourceLocation texture) throws IOException {
        try (var resource = resources.getResource(texture);
             var stream = resource.getInputStream();
             var input = new MemoryCacheImageInputStream(stream)) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unsupported custom sky image: " + texture);
            ImageReader reader = readers.next();
            try {
                if (!reader.getFormatName().equalsIgnoreCase("png")) {
                    throw new IOException("Custom sky texture is not a PNG: " + texture);
                }
                reader.setInput(input, true, true);
                return new TextureSize(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private static void validateLayout(ResourceLocation texture, TextureSize size) throws IOException {
        if (size.width <= 0 || size.height <= 0 || size.width % 3 != 0 || size.height % 2 != 0
                || size.width / 3 != size.height / 2) {
            throw new IOException("Invalid custom sky texture layout for " + texture
                    + ": expected 3x2 square cells, found " + size.width + 'x' + size.height);
        }
    }
}
