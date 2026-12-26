package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.taumc.celeritas.impl.compat.citnbt.CitPaths;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.impl.extensions.SpriteExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

final class CtmRule {
    enum Method {
        CTM, CTM_COMPACT, HORIZONTAL, VERTICAL, HORIZONTAL_VERTICAL, VERTICAL_HORIZONTAL,
        TOP, FIXED, REPEAT, RANDOM, OVERLAY
    }

    enum Connect { BLOCK, TILE, MATERIAL, STATE }

    private static final Pattern RANGE = Pattern.compile("(\\d+)-(\\d+)");
    private static final int MAX_TILES = 4096;
    final CtmFilters filters;
    final Set<String> matchTiles;
    final Set<String> connectTiles;
    final Method method;
    final Connect connect;
    final boolean innerSeams;
    final BlockRenderLayer overlayLayer;
    final int tintIndex;
    final TextureAtlasSprite[] tiles;
    final boolean[] skip;
    final int[] compactOverrides;
    private final int width, height;
    private final int[] weights;
    private final int symmetry, randomLoops;

    CtmRule(ResourceLocation id, Properties props, TextureMap atlas) {
        String path = id.getPath();
        if (!props.containsKey("matchBlocks") && !props.containsKey("blocks") && !props.containsKey("matchTiles")) {
            String stem = path.substring(path.lastIndexOf('/') + 1, path.length() - ".properties".length());
            if (stem.matches("block[0-9]+")) props.setProperty("matchBlocks", stem.substring(5));
            else props.setProperty("matchTiles", stem);
        }
        filters = CtmFilters.parse(props);
        matchTiles = matches(id, props.getProperty("matchTiles"));
        connectTiles = matches(id, props.getProperty("connectTiles"));
        if (filters.blocks().isEmpty() && matchTiles.isEmpty()) throw new IllegalArgumentException("Missing match criteria");
        String name = props.getProperty("method", "ctm").trim().toLowerCase(Locale.ROOT).replace('+', '_');
        boolean overlay = name.equals("overlay") || name.startsWith("overlay_");
        if (name.startsWith("overlay_")) name = name.substring(8);
        method = switch (name) {
            case "glass" -> Method.CTM;
            case "bookshelf" -> Method.HORIZONTAL;
            case "h_v" -> Method.HORIZONTAL_VERTICAL;
            case "v_h" -> Method.VERTICAL_HORIZONTAL;
            case "compact" -> Method.CTM_COMPACT;
            default -> Method.valueOf(name.toUpperCase(Locale.ROOT));
        };
        if (overlay && method == Method.CTM_COMPACT) throw new IllegalArgumentException("Invalid overlay method");
        overlayLayer = !overlay ? null : switch (props.getProperty("layer", "cutout_mipped").trim()) {
            case "cutout" -> BlockRenderLayer.CUTOUT;
            case "cutout_mipped", "cutoutMipped" -> BlockRenderLayer.CUTOUT_MIPPED;
            case "translucent", "transparency" -> BlockRenderLayer.TRANSLUCENT;
            default -> throw new IllegalArgumentException("Invalid overlay layer");
        };
        tintIndex = number(props, "tintIndex", -1);
        connect = Connect.valueOf(props.getProperty("connect", filters.blocks().isEmpty() ? "tile" : "block").trim().toUpperCase(Locale.ROOT));
        innerSeams = Boolean.parseBoolean(props.getProperty("innerSeams", "false").trim());
        width = number(props, "width", 0);
        height = number(props, "height", 0);
        if (method == Method.REPEAT && (width <= 0 || height <= 0 || (long) width * height > MAX_TILES)) {
            throw new IllegalArgumentException("Invalid repeat dimensions");
        }
        symmetry = switch (props.getProperty("symmetry", "none").trim()) {
            case "none" -> 1;
            case "opposite" -> 2;
            case "all" -> 6;
            default -> throw new IllegalArgumentException("Invalid symmetry");
        };
        randomLoops = number(props, "randomLoops", 0);
        if (randomLoops < 0 || randomLoops > 9) throw new IllegalArgumentException("Invalid randomLoops");
        int size = switch (method) {
            case CTM -> 47;
            case CTM_COMPACT -> 5;
            case HORIZONTAL, VERTICAL -> 4;
            case HORIZONTAL_VERTICAL, VERTICAL_HORIZONTAL -> 7;
            case TOP, FIXED -> 1;
            case REPEAT -> width * height;
            case RANDOM -> 0;
            case OVERLAY -> 17;
        };
        String list = props.getProperty("tiles");
        if (list == null) {
            list = switch (method) {
                case CTM -> CitResources.entries().contains(new ResourceLocation(CitPaths.resolveResource(id.toString(), "58")))
                        ? "0-11 16-27 32-43 48-58" : "0-46";
                case HORIZONTAL -> "12-15";
                case VERTICAL -> "0-3";
                case TOP -> "66";
                default -> throw new IllegalArgumentException("Missing tiles");
            };
        }
        List<String> names = expand(list);
        if (names.isEmpty() || (size != 0 && names.size() != size && !(method == Method.CTM_COMPACT && names.size() > size))) {
            throw new IllegalArgumentException("Invalid tile count for " + method);
        }
        compactOverrides = method == Method.CTM_COMPACT ? overrides(props, names.size()) : null;
        weights = method == Method.RANDOM ? weights(props.getProperty("weights"), names.size()) : null;
        tiles = new TextureAtlasSprite[names.size()];
        skip = new boolean[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            String token = names.get(i);
            if (token.equals("<skip>")) skip[i] = true;
            else if (!token.equals("<default>")) {
                ResourceLocation sprite = texture(id, token, false);
                CitResources.registerCtmSpriteAlias(sprite);
                tiles[i] = atlas.registerSprite(sprite);
                ((SpriteExtension) tiles[i]).celeritas$registerCtmTile(overlayLayer == BlockRenderLayer.TRANSLUCENT);
            }
        }
    }

    private static int number(Properties props, String key, int fallback) {
        String value = props.getProperty(key);
        return value == null ? fallback : Integer.parseInt(value.trim());
    }

    private static int[] overrides(Properties props, int size) {
        int[] result = new int[47];
        Arrays.fill(result, -1);
        for (int i = 0; i < result.length; i++) {
            int index = number(props, "ctm." + i, -1);
            if (index < -1 || index >= size) throw new IllegalArgumentException("Invalid compact tile index");
            result[i] = index;
        }
        return result;
    }

    private static List<String> expand(String list) {
        List<String> result = new ArrayList<>();
        for (String token : list.trim().split("[\\s,]+")) {
            var range = RANGE.matcher(token);
            if (range.matches()) {
                int low = Integer.parseInt(range.group(1)), high = Integer.parseInt(range.group(2));
                if (low > high || high - low >= MAX_TILES - result.size()) throw new IllegalArgumentException("Invalid tile range");
                for (int n = 0; n <= high - low; n++) result.add(Integer.toString(low + n));
            } else {
                if (token.isEmpty() || result.size() == MAX_TILES) throw new IllegalArgumentException("Invalid tile list");
                result.add(token);
            }
        }
        return result;
    }

    private static Set<String> matches(ResourceLocation id, String list) {
        if (list == null) return Set.of();
        Set<String> names = new HashSet<>();
        for (String token : list.trim().split("\\s+")) names.add(texture(id, token, true).toString());
        return Set.copyOf(names);
    }

    private static ResourceLocation texture(ResourceLocation id, String token, boolean match) {
        int colon = token.indexOf(':');
        String path = token.substring(colon + 1);
        if (path.isEmpty()) throw new IllegalArgumentException("Empty tile name");
        if ((match || colon >= 0) && path.indexOf('/') < 0) path = "blocks/" + path;
        else if (colon < 0 && !path.startsWith("/") && !path.startsWith("~/") && !path.startsWith("textures/")
                && !path.startsWith("blocks/") && !path.startsWith("block/") && !path.startsWith("assets/")
                && !path.startsWith("optifine/") && !path.startsWith("mcpatcher/")) path = "./" + path;
        var name = new ResourceLocation(CitPaths.resolve(id.toString(), token.substring(0, colon + 1) + path, false));
        String resolved = name.getPath();
        if (resolved.startsWith("block/")) resolved = "blocks/" + resolved.substring(6);
        if (name.getNamespace().equals("minecraft") && resolved.startsWith("blocks/")) {
            String tile = resolved.substring(7);
            String legacy = switch (tile) {
                case "grass_block_top" -> "grass_top";
                case "grass_block_side" -> "grass_side";
                case "dirt_path_top" -> "grass_path_top";
                case "dirt_path_side" -> "grass_path_side";
                case "bricks" -> "brick";
                case "nether_bricks" -> "nether_brick";
                case "stone_bricks" -> "stonebrick";
                case "mossy_stone_bricks" -> "stonebrick_mossy";
                case "cracked_stone_bricks" -> "stonebrick_cracked";
                case "chiseled_stone_bricks" -> "stonebrick_carved";
                case "terracotta" -> "hardened_clay";
                case "sandstone", "red_sandstone" -> tile + "_normal";
                case "oak_log", "birch_log", "spruce_log", "jungle_log", "dark_oak_log", "acacia_log" ->
                        "log_" + tile.substring(0, tile.length() - 4).replace("dark_oak", "big_oak");
                case "oak_planks", "birch_planks", "spruce_planks", "jungle_planks", "dark_oak_planks", "acacia_planks" ->
                        "planks_" + tile.substring(0, tile.length() - 7).replace("dark_oak", "big_oak");
                default -> tile;
            };
            resolved = "blocks/" + legacy;
        }
        return new ResourceLocation(name.getNamespace(), resolved);
    }

    private static int[] weights(String list, int size) {
        if (list == null) return null;
        List<String> values = expand(list);
        if (values.isEmpty()) throw new IllegalArgumentException("Empty weight list");
        int[] sums = new int[size];
        long sum = 0;
        for (int i = 0; i < size || i < values.size(); i++) {
            int weight = i < values.size() ? Integer.parseInt(values.get(i)) : (int) (sum / i);
            if (weight < 0) throw new IllegalArgumentException("Negative weight");
            if (i >= size) continue;
            if ((sum += weight) > Integer.MAX_VALUE) throw new IllegalArgumentException("Weight sum too large");
            sums[i] = (int) sum;
        }
        if (sum == 0) throw new IllegalArgumentException("Zero total weight");
        return sums;
    }

    int random(BlockPos pos, EnumFacing face) {
        int seed = mix(face.getIndex() / symmetry + 37);
        seed = mix(seed + pos.getX());
        seed = mix(seed + pos.getZ());
        seed = mix(seed + pos.getY());
        for (int i = 0; i < randomLoops; i++) seed = mix(seed);
        seed &= Integer.MAX_VALUE;
        if (weights == null) return seed % tiles.length;
        int pick = seed % weights[weights.length - 1];
        int index = 0;
        while (pick >= weights[index]) index++;
        return index;
    }

    private static int mix(int value) {
        value ^= value >>> 16;
        value *= 0x7feb352d;
        value ^= value >>> 15;
        value *= 0x846ca68b;
        return value ^ (value >>> 16);
    }

    int repeat(int x, int y) {
        return Math.floorMod(y, height) * width + Math.floorMod(x, width);
    }
}
