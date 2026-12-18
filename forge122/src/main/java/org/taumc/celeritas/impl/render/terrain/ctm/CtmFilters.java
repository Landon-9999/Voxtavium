package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.property.IExtendedBlockState;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CtmFilters {
    private static final int ALL_FACES = 0x3f;
    private static final int ALL_META = 0xffff;
    private static final String NUMBER = "(\\(-?\\d+\\)|-?\\d+)";
    private static final Pattern HEIGHT = Pattern.compile(NUMBER + "(?:-" + NUMBER + "?)?");
    private static final Pattern IDS = Pattern.compile("\\d+(?:-\\d+)?(?:,\\d+(?:-\\d+)?)*");
    private static final Pattern COLORED = Pattern.compile("([a-z_]+)_(stained_glass_pane|stained_glass|wool|carpet|terracotta|concrete|concrete_powder)");
    private static final Pattern WOOD = Pattern.compile("(oak|spruce|birch|jungle|acacia|dark_oak)_(planks|slab|log|wood|leaves|sapling)");

    private final BlockFilter source;
    private final BlockFilter neighbors;
    private final int metadata;
    private final int faces;
    private final int[] heights;
    private final Set<Biome> biomes;
    private final boolean invertBiomes;
    private final IBlockState tintBlock;

    static CtmFilters parse(Properties props) {
        return new CtmFilters(props);
    }

    private CtmFilters(Properties props) {
        String blocks = props.getProperty("matchBlocks", props.getProperty("blocks"));
        this.metadata = metadata(props.getProperty("metadata", "*"));
        this.source = blocks == null ? null : BlockFilter.parse(blocks, this.metadata);
        if (this.source != null && this.source.states.isEmpty()) {
            throw new IllegalArgumentException("No matching block states for '" + blocks + "'");
        }
        String connect = props.getProperty("connectBlocks");
        this.neighbors = connect == null ? null : BlockFilter.parse(connect, ALL_META);
        String tint = props.getProperty("tintBlock");
        this.tintBlock = tint == null ? null : BlockFilter.parse(tint, ALL_META).tintState();
        this.faces = faces(props.getProperty("faces", "all"));
        this.heights = heights(props);
        String biomes = props.getProperty("biomes", "").trim();
        this.invertBiomes = biomes.startsWith("!");
        this.biomes = biomes.isEmpty() ? null : biomes(this.invertBiomes ? biomes.substring(1).trim() : biomes);
    }

    Set<Block> blocks() {
        return this.source == null ? Set.of() : this.source.states.keySet();
    }

    static final class Sample {
        final IBlockAccess world;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        IBlockState state;
        private IBlockState actual;

        Sample(IBlockAccess world) {
            this.world = world;
        }

        void set(IBlockState state) {
            this.state = state;
            this.actual = null;
        }

        IBlockState actual() {
            if (actual == null) actual = state.getActualState(world, pos);
            return actual;
        }
    }

    boolean matches(Sample sample, EnumFacing face) {
        if (this.faces != ALL_FACES && (face == null || (this.faces & bit(face)) == 0)) return false;
        if (this.heights != null && !contains(this.heights, sample.pos.getY())) return false;
        if (this.source != null) {
            if (!this.source.matches(sample)) return false;
        } else if (!matchesMetadata(sample.state, this.metadata)) {
            return false;
        }
        if (this.biomes == null) return true;
        return (!this.biomes.isEmpty() && this.biomes.contains(sample.world.getBiome(sample.pos))) != this.invertBiomes;
    }

    boolean hasConnectBlocks() {
        return this.neighbors != null;
    }

    boolean connects(Sample sample) {
        return this.neighbors == null || this.neighbors.matches(sample);
    }

    IBlockState tintBlock() {
        return this.tintBlock;
    }

    private static int bit(EnumFacing face) {
        return 1 << face.getIndex();
    }

    private static int faces(String value) {
        int mask = 0;
        for (String token : value.trim().toLowerCase(Locale.ROOT).split("[\\s,]+")) {
            mask |= switch (token) {
                case "all" -> ALL_FACES;
                case "sides" -> ALL_FACES & ~(bit(EnumFacing.UP) | bit(EnumFacing.DOWN));
                case "top" -> bit(EnumFacing.UP);
                case "bottom" -> bit(EnumFacing.DOWN);
                default -> {
                    EnumFacing face = EnumFacing.byName(token);
                    if (face == null) throw new IllegalArgumentException("Invalid CTM face '" + token + "'");
                    yield bit(face);
                }
            };
        }
        return mask;
    }

    private static int[] heights(Properties props) {
        String heights = props.getProperty("heights");
        if (heights == null) {
            String min = props.getProperty("minHeight");
            String max = props.getProperty("maxHeight");
            if (min == null && max == null) return null;
            int low = min == null ? Integer.MIN_VALUE : Integer.parseInt(min.trim());
            int high = max == null ? Integer.MAX_VALUE : Integer.parseInt(max.trim());
            if (low > high) throw new IllegalArgumentException("minHeight exceeds maxHeight");
            return new int[]{low, high};
        }
        String[] tokens = heights.trim().split("[\\s,]+");
        int[] ranges = new int[tokens.length * 2];
        int index = 0;
        for (String token : tokens) {
            Matcher matcher = HEIGHT.matcher(token);
            if (!matcher.matches()) throw new IllegalArgumentException("Invalid height '" + token + "'");
            int low = number(matcher.group(1));
            int high = token.endsWith("-") ? Integer.MAX_VALUE : matcher.group(2) == null ? low : number(matcher.group(2));
            if (low > high) throw new IllegalArgumentException("Invalid height range '" + token + "'");
            ranges[index++] = low;
            ranges[index++] = high;
        }
        return ranges;
    }

    private static int number(String token) {
        return token.startsWith("(") ? Integer.parseInt(token, 1, token.length() - 1, 10) : Integer.parseInt(token);
    }

    private static boolean contains(int[] ranges, int height) {
        for (int i = 0; i < ranges.length; i += 2) {
            if (height >= ranges[i] && height <= ranges[i + 1]) return true;
        }
        return false;
    }

    private static Set<Biome> biomes(String value) {
        Set<String> names = new HashSet<>();
        for (String token : value.toLowerCase(Locale.ROOT).split("[\\s,]+")) {
            if (token.isEmpty() || token.contains("!")) throw new IllegalArgumentException("Invalid biome '" + token + "'");
            names.add(token);
            if (!token.contains(":")) names.add(token.replace("_", ""));
        }
        Set<Biome> matches = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Biome biome : Biome.REGISTRY) {
            ResourceLocation key = Biome.REGISTRY.getNameForObject(biome);
            if (names.contains(Integer.toString(Biome.getIdForBiome(biome)))
                    || names.contains(biome.getBiomeName().toLowerCase(Locale.ROOT).replace(" ", "").replace("_", ""))
                    || key != null && (names.contains(key.toString()) || key.getNamespace().equals("minecraft") && names.contains(key.getPath()))) {
                matches.add(biome);
            }
        }
        return matches;
    }

    private static int metadata(String value) {
        if (value.trim().equals("*")) return ALL_META;
        int mask = 0;
        for (String token : value.trim().split("[\\s,]+")) {
            int dash = token.indexOf('-');
            int low = dash < 0 ? Integer.parseInt(token) : Integer.parseInt(token, 0, dash, 10);
            int high = dash < 0 ? low : Integer.parseInt(token, dash + 1, token.length(), 10);
            if (low > high || high > 15) throw new IllegalArgumentException("Invalid metadata '" + token + "'");
            mask |= (2 << high) - (1 << low);
        }
        return mask;
    }

    private static boolean matchesMetadata(IBlockState state, int mask) {
        return mask == ALL_META || (mask & (1 << state.getBlock().getMetaFromState(state))) != 0;
    }

    private static final class AllowedStates {
        static final AllowedStates ALL = new AllowedStates(Set.of());
        final Set<IBlockState> states;
        boolean properties;

        AllowedStates(Set<IBlockState> states) {
            this.states = states;
        }

        boolean contains(IBlockState state) {
            return this == ALL || states.contains(state instanceof IExtendedBlockState extended ? extended.getClean() : state);
        }
    }

    private record BlockFilter(Map<Block, AllowedStates> states) {
        static BlockFilter parse(String value, int metadata) {
            Map<Block, AllowedStates> matches = new HashMap<>();
            for (String token : value.trim().split("\\s+")) {
                if (!token.isEmpty()) add(matches, token, metadata);
            }
            return new BlockFilter(Map.copyOf(matches));
        }

        boolean matches(Sample sample) {
            AllowedStates allowed = this.states.get(sample.state.getBlock());
            return allowed != null && allowed.contains(allowed.properties ? sample.actual() : sample.state);
        }

        IBlockState tintState() {
            if (this.states.isEmpty()) return null;
            if (this.states.size() != 1) throw new IllegalArgumentException("Expected a single tintBlock");
            Block block = this.states.keySet().iterator().next();
            AllowedStates allowed = this.states.get(block);
            if (allowed.contains(block.getDefaultState())) return block.getDefaultState();
            for (IBlockState state : block.getBlockState().getValidStates()) {
                if (allowed.contains(state)) return state;
            }
            return null;
        }

        private static void add(Map<Block, AllowedStates> matches, String token, int metadata) {
            String[] parts = token.split(":", -1);
            if (IDS.matcher(parts[0]).matches()) {
                for (String range : parts[0].split(",")) {
                    int dash = range.indexOf('-');
                    if (dash < 0) {
                        int id = Integer.parseInt(range);
                        Block block = Block.REGISTRY.getObjectById(id);
                        if (block != null && Block.getIdFromBlock(block) == id) addStates(matches, block, parts, 1, metadata);
                    } else {
                        int low = Integer.parseInt(range, 0, dash, 10);
                        int high = Integer.parseInt(range, dash + 1, range.length(), 10);
                        for (Block block : Block.REGISTRY) {
                            int id = Block.getIdFromBlock(block);
                            if (id >= low && id <= high) addStates(matches, block, parts, 1, metadata);
                        }
                    }
                }
                return;
            }
            boolean qualified = parts.length > 1 && !parts[1].contains("=") && !parts[1].equals("*") && !IDS.matcher(parts[1]).matches();
            ResourceLocation id = qualified ? new ResourceLocation(parts[0], parts[1]) : new ResourceLocation(parts[0]);
            if (Block.REGISTRY.containsKey(id)) {
                addStates(matches, Block.REGISTRY.getObject(id), parts, qualified ? 2 : 1, metadata);
            } else if (id.getNamespace().equals("minecraft")) {
                String alias = alias(id.getPath());
                if (alias == null) return;
                String suffix = token.substring(qualified ? parts[0].length() + 1 + parts[1].length() : parts[0].length());
                for (String replacement : alias.split(" ")) add(matches, replacement + suffix, metadata);
            }
        }

        private static void addStates(Map<Block, AllowedStates> matches, Block block, String[] parts, int start, int metadata) {
            AllowedStates allowed = matches.get(block);
            if (allowed == AllowedStates.ALL) return;
            Predicate<IBlockState> properties = null;
            for (int i = start; i < parts.length; i++) {
                String part = parts[i];
                int equals = part.indexOf('=');
                if (equals < 0) {
                    metadata &= metadata(part);
                    continue;
                }
                IProperty<?> property = block.getBlockState().getProperty(part.substring(0, equals));
                if (property == null) return;
                Set<Comparable<?>> values = new HashSet<>();
                for (String name : part.substring(equals + 1).split(",")) {
                    var parsed = property.parseValue(name);
                    if (parsed.isPresent()) values.add(parsed.get());
                }
                if (values.isEmpty()) return;
                Predicate<IBlockState> test = state -> values.contains(state.getValue(property));
                properties = properties == null ? test : properties.and(test);
            }
            if (metadata == ALL_META && properties == null) {
                matches.put(block, AllowedStates.ALL);
                return;
            }
            for (IBlockState state : block.getBlockState().getValidStates()) {
                if (!matchesMetadata(state, metadata) || properties != null && !properties.test(state)) continue;
                if (allowed == null) {
                    allowed = new AllowedStates(Collections.newSetFromMap(new IdentityHashMap<>()));
                    matches.put(block, allowed);
                }
                allowed.properties |= properties != null;
                allowed.states.add(state);
                if (allowed.states.size() == block.getBlockState().getValidStates().size()) {
                    matches.put(block, AllowedStates.ALL);
                    return;
                }
            }
        }
    }

    private static String alias(String name) {
        Matcher colored = COLORED.matcher(name);
        if (colored.matches() && !name.endsWith("_glazed_terracotta")) {
            String color = colored.group(1);
            String block = colored.group(2);
            if (block.equals("terracotta")) block = "stained_hardened_clay";
            return block + ":color=" + (color.equals("light_gray") ? "silver" : color);
        }
        Matcher wood = WOOD.matcher(name);
        if (wood.matches()) {
            String type = wood.group(1);
            String variant = ":variant=" + type;
            String suffix = type.equals("acacia") || type.equals("dark_oak") ? "2" : "";
            return switch (wood.group(2)) {
                case "planks" -> "planks" + variant;
                case "slab" -> "wooden_slab" + variant + " double_wooden_slab" + variant;
                case "leaves" -> "leaves" + suffix + variant;
                case "sapling" -> "sapling:type=" + type;
                case "log" -> "log" + suffix + variant + ":axis=x,y,z";
                default -> "log" + suffix + variant + ":axis=none";
            };
        }
        return switch (name) {
            case "grass_block" -> "grass";
            case "dirt_path" -> "grass_path";
            case "magma_block" -> "magma";
            case "sugar_cane" -> "reeds";
            case "spawner" -> "mob_spawner";
            case "nether_portal" -> "portal";
            case "bricks" -> "brick_block";
            case "nether_bricks" -> "nether_brick";
            case "red_nether_bricks" -> "red_nether_brick";
            case "terracotta" -> "hardened_clay";
            case "light_gray_glazed_terracotta" -> "silver_glazed_terracotta";
            case "oak_fence" -> "fence";
            case "oak_fence_gate" -> "fence_gate";
            case "oak_button" -> "wooden_button";
            case "oak_pressure_plate" -> "wooden_pressure_plate";
            case "oak_door" -> "wooden_door";
            case "oak_trapdoor" -> "trapdoor";
            case "coarse_dirt" -> "dirt:1";
            case "podzol" -> "dirt:2";
            case "red_sand" -> "sand:1";
            case "granite", "diorite", "andesite" -> "stone:variant=" + name;
            case "polished_granite", "polished_diorite", "polished_andesite" -> "stone:variant=smooth_" + name.substring(9);
            case "chiseled_sandstone" -> "sandstone:1";
            case "cut_sandstone" -> "sandstone:2";
            case "chiseled_red_sandstone" -> "red_sandstone:1";
            case "cut_red_sandstone" -> "red_sandstone:2";
            case "stone_bricks" -> "stonebrick:0";
            case "mossy_stone_bricks" -> "stonebrick:1";
            case "cracked_stone_bricks" -> "stonebrick:2";
            case "chiseled_stone_bricks" -> "stonebrick:3";
            case "infested_stone" -> "monster_egg:0";
            case "infested_cobblestone" -> "monster_egg:1";
            case "infested_stone_bricks" -> "monster_egg:2";
            case "infested_mossy_stone_bricks" -> "monster_egg:3";
            case "infested_cracked_stone_bricks" -> "monster_egg:4";
            case "infested_chiseled_stone_bricks" -> "monster_egg:5";
            default -> null;
        };
    }
}
