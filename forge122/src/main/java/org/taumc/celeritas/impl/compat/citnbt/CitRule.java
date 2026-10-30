package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

public final class CitRule {
    public enum Type { ITEM, ARMOR, ELYTRA, ENCHANTMENT }
    private static final NBTTagList EMPTY_ENCHANTMENTS = new NBTTagList();

    public static final Comparator<CitRule> ORDER = Comparator.comparingInt((CitRule rule) -> rule.packPriority).reversed()
            .thenComparing(Comparator.comparingInt((CitRule rule) -> rule.weight).reversed())
            .thenComparing(rule -> filename(rule.id))
            .thenComparing(rule -> rule.id.toString());

    public final ResourceLocation id;
    public final Type type;
    public final Set<Item> items;
    public final ResourceLocation texture;
    public final ResourceLocation model;
    public final Map<String, ResourceLocation> textures;
    public final Map<String, ResourceLocation> models;
    public final int weight;
    public final int layer;
    public final int packPriority;
    public final float speed;
    public final float rotation;
    public final float duration;
    public final String blend;

    private final CitRanges damage;
    private final boolean percentageDamage;
    private final int damageMask;
    private final CitRanges stackSize;
    private final int[] enchantments;
    private final CitRanges enchantmentLevels;
    private final EnumHand hand;
    private final CitNbtMatcher[] nbt;

    private CitRule(ResourceLocation id, Properties properties, int packPriority) {
        this.id = id;
        this.packPriority = packPriority;
        String type = properties.getProperty("type", "item").trim();
        this.type = switch (type) {
            case "item" -> Type.ITEM;
            case "armor" -> Type.ARMOR;
            case "elytra" -> Type.ELYTRA;
            case "enchantment" -> Type.ENCHANTMENT;
            default -> throw new IllegalArgumentException("Unknown type '" + type + "'; expected item, armor, elytra or enchantment");
        };
        this.items = parseItems(id, properties, this.type);
        this.models = assets(id, properties, "model.", true);
        this.textures = assets(id, properties, "texture.", false);
        this.model = asset(id, properties.getProperty("model"), true);
        String texture = properties.getProperty("texture", properties.getProperty("tile"));
        if (texture == null && this.model == null && this.models.isEmpty() && this.textures.isEmpty()) {
            texture = "./" + basename(id);
        }
        this.texture = asset(id, texture, false);
        if (this.type == Type.ENCHANTMENT && this.texture == null) {
            throw new IllegalArgumentException("Enchantment rules require a primary texture/tile");
        }
        this.weight = integer(properties, "weight", 0);
        this.layer = integer(properties, "layer", 0);
        this.speed = decimal(properties, "speed", 0);
        this.rotation = decimal(properties, "rotation", 0);
        this.duration = decimal(properties, "duration", 1);
        if (this.duration <= 0) throw new IllegalArgumentException("duration must be positive");
        this.blend = blend(properties.getProperty("blend", "add").trim());
        String damage = properties.getProperty("damage");
        this.percentageDamage = damage != null && damage.indexOf('%') >= 0;
        if (this.percentageDamage) {
            for (String token : damage.trim().split("\\s+")) {
                if (token.indexOf('%') >= 0 && (!token.endsWith("%") || token.indexOf('%') != token.length() - 1)) {
                    throw new IllegalArgumentException("Invalid damage percentage '" + damage + "'");
                }
            }
            damage = damage.replace("%", "");
        }
        this.damage = damage == null ? null : CitRanges.parse(damage, "damage", 0, this.percentageDamage ? 100 : 65535);
        this.damageMask = integer(properties, "damageMask", -1);
        this.stackSize = ranges(properties, "stackSize", 65535);
        this.enchantmentLevels = ranges(properties, "enchantmentLevels", 65535);
        this.enchantments = parseEnchantments(properties);
        String hand = properties.getProperty("hand", "any").trim();
        this.hand = switch (hand) {
            case "any" -> null;
            case "main" -> EnumHand.MAIN_HAND;
            case "off" -> EnumHand.OFF_HAND;
            default -> throw new IllegalArgumentException("Invalid hand '" + hand + "'; expected any, main or off");
        };
        List<CitNbtMatcher> nbt = new ArrayList<>();
        for (String key : new TreeSet<>(properties.stringPropertyNames())) {
            if (key.startsWith("nbt.")) nbt.add(new CitNbtMatcher(key.substring(4), properties.getProperty(key)));
        }
        this.nbt = nbt.toArray(new CitNbtMatcher[0]);
    }

    public static CitRule parse(ResourceLocation id, Properties properties, int packPriority) {
        try {
            return new CitRule(id, properties, packPriority);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(id + ": " + exception.getMessage(), exception);
        }
    }

    public boolean matches(ItemStack stack, EnumHand hand) {
        if (stack.isEmpty() || (!this.items.isEmpty() && !this.items.contains(stack.getItem()))) return false;
        if (this.hand != null && this.hand != hand) return false;
        if (this.stackSize != null && !this.stackSize.contains(stack.getCount())) return false;
        if (this.damage != null) {
            long damage = stack.getItemDamage() & this.damageMask;
            if (this.percentageDamage) {
                int maximum = stack.getMaxDamage();
                if (maximum <= 0) return false;
                damage = damage * 100 / maximum;
            }
            if (!this.damage.contains(damage)) return false;
        }
        if ((this.enchantments != null || this.enchantmentLevels != null)
                && !CitEnchantments.matches(enchantments(stack), this.enchantments, this.enchantmentLevels)) return false;
        for (CitNbtMatcher matcher : this.nbt) {
            if (!matcher.matches(stack.getTagCompound())) return false;
        }
        return true;
    }

    public int enchantmentLevel(ItemStack stack) {
        return CitEnchantments.level(enchantments(stack), this.enchantments, this.enchantmentLevels);
    }

    private static NBTTagList enchantments(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) return EMPTY_ENCHANTMENTS;
        NBTBase stored = tag.getTag("StoredEnchantments");
        NBTBase value = stored instanceof NBTTagList ? stored : tag.getTag("ench");
        return value instanceof NBTTagList list && (list.isEmpty() || list.getTagType() == 10) ? list : EMPTY_ENCHANTMENTS;
    }

    private static Set<Item> parseItems(ResourceLocation id, Properties properties, Type type) {
        String value = properties.getProperty("items", properties.getProperty("matchItems"));
        if (value != null) return CitItems.parse(value, CitRule::item, () -> Item.REGISTRY, Item::getIdFromItem);
        if (type == Type.ENCHANTMENT) return Collections.emptySet();
        String name = type == Type.ELYTRA ? "minecraft:elytra" : id.getNamespace() + ':' + basename(id);
        Item inferred = item(name);
        if (inferred == null) inferred = item(basename(id));
        if (inferred == null) throw new IllegalArgumentException("Missing items/matchItems and filename does not identify a registered item");
        return Collections.singleton(inferred);
    }

    private static Item item(String name) {
        if (name.matches("\\d+")) {
            try {
                int id = Integer.parseInt(name);
                Item item = Item.getItemById(id);
                return item != null && Item.getIdFromItem(item) == id ? item : null;
            } catch (NumberFormatException exception) {
                return null;
            }
        }
        ResourceLocation id = new ResourceLocation(name);
        return Item.REGISTRY.containsKey(id) ? Item.REGISTRY.getObject(id) : null;
    }

    private static int[] parseEnchantments(Properties properties) {
        String value = properties.getProperty("enchantments", properties.getProperty("enchantmentIDs"));
        if (value == null) return null;
        if (value.trim().isEmpty()) throw new IllegalArgumentException("enchantments/enchantmentIDs must not be empty");
        Set<Integer> ids = new TreeSet<>();
        for (String token : value.trim().split("\\s+")) {
            if (token.matches("(?:\\d+-\\d*|-\\d+)")) {
                CitRanges range = CitRanges.parse(token, "enchantmentIDs", 0, 65535);
                boolean found = false;
                for (Enchantment enchantment : Enchantment.REGISTRY) {
                    int id = Enchantment.getEnchantmentID(enchantment);
                    if (range.contains(id)) {
                        ids.add(id);
                        found = true;
                    }
                }
                if (!found) throw new IllegalArgumentException("No registered enchantments in ID range '" + token + "'");
            } else {
                Enchantment enchantment;
                if (token.matches("\\d+")) {
                    try {
                        enchantment = Enchantment.getEnchantmentByID(Integer.parseInt(token));
                    } catch (NumberFormatException exception) {
                        enchantment = null;
                    }
                } else {
                    enchantment = Enchantment.getEnchantmentByLocation(token);
                }
                if (enchantment == null) throw new IllegalArgumentException("Unknown enchantment '" + token + "'");
                ids.add(Enchantment.getEnchantmentID(enchantment));
            }
        }
        int[] result = new int[ids.size()];
        int index = 0;
        for (int id : ids) result[index++] = id;
        return result;
    }

    private Map<String, ResourceLocation> assets(ResourceLocation id, Properties properties, String prefix, boolean model) {
        Map<String, ResourceLocation> result = new LinkedHashMap<>();
        for (String key : new TreeSet<>(properties.stringPropertyNames())) {
            if (!key.startsWith(prefix)) continue;
            if (key.length() == prefix.length()) throw new IllegalArgumentException("Missing alternate asset name after " + prefix);
            result.put(key.substring(prefix.length()), asset(id, properties.getProperty(key), model));
        }
        return Collections.unmodifiableMap(result);
    }

    private ResourceLocation asset(ResourceLocation id, String value, boolean model) {
        if (value == null) return null;
        return new ResourceLocation(!model && this.type != Type.ITEM
                ? CitPaths.resolveResource(id.toString(), value)
                : CitPaths.resolve(id.toString(), value, model));
    }

    private static CitRanges ranges(Properties properties, String key, int maximum) {
        String value = properties.getProperty(key);
        return value == null ? null : CitRanges.parse(value, key, 0, maximum);
    }

    private static int integer(Properties properties, String key, int fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid integer for " + key + ": '" + value + "'", exception);
        }
    }

    private static float decimal(Properties properties, String key, float fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        try {
            float result = Float.parseFloat(value.trim());
            if (Float.isFinite(result)) return result;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid number for " + key + ": '" + value + "'", exception);
        }
        throw new IllegalArgumentException("Non-finite number for " + key + ": '" + value + "'");
    }

    private static String blend(String value) {
        if (value.matches("(?:alpha|add|subtract|multiply|dodge|burn|screen|overlay|replace)")) return value;
        String[] factors = value.split("\\s+");
        if (factors.length == 2 || factors.length == 4) {
            for (int index = 0; index < factors.length; index++) {
                String factor = factors[index];
                int number;
                try {
                    number = Integer.parseInt(factor);
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Invalid blend factor '" + factor + "'", exception);
                }
                boolean valid = number == 0 || number == 1;
                if (index < 2) {
                    valid |= (number >= 768 && number <= (index == 0 ? 776 : 775)) || (number >= 32769 && number <= 32772);
                } else {
                    valid |= (number >= 770 && number <= 773) || number == 32771 || number == 32772;
                }
                if (!valid) {
                    throw new IllegalArgumentException("Invalid OpenGL blend factor '" + factor + "' at " + (index < 2 ? "RGB " : "alpha ") + (index % 2 == 0 ? "source" : "destination"));
                }
            }
            return String.join(" ", factors);
        }
        throw new IllegalArgumentException("Unknown blend mode '" + value + "'");
    }

    private static String filename(ResourceLocation id) {
        String path = id.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String basename(ResourceLocation id) {
        String filename = filename(id);
        return filename.endsWith(".properties") ? filename.substring(0, filename.length() - 11) : filename;
    }
}
