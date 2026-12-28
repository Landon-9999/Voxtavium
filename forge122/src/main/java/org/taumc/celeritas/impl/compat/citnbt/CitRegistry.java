package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CitRegistry {
    private static boolean enabled;
    private static List<CitRule> rules = List.of();
    private static final Map<CitRule.Type, Map<Item, List<CitRule>>> BY_ITEM = new EnumMap<>(CitRule.Type.class);
    private static List<CitRule> enchantments = List.of();
    private static boolean useGlint = true;
    private static EnumHand hand = EnumHand.MAIN_HAND;

    private CitRegistry() {
    }

    public static boolean enabled() {
        return enabled;
    }

    static void beginReload(boolean active) {
        enabled = active;
        rules = List.of();
        BY_ITEM.clear();
        enchantments = List.of();
        useGlint = true;
    }

    public static List<CitRule> rules() {
        return rules;
    }

    static void replace(List<CitRule> replacement, boolean defaultGlint) {
        rules = List.copyOf(replacement);
        List<CitRule> effects = new ArrayList<>();
        for (CitRule rule : replacement) {
            if (rule.type == CitRule.Type.ENCHANTMENT) effects.add(rule);
            Map<Item, List<CitRule>> items = BY_ITEM.computeIfAbsent(rule.type, type -> new HashMap<>());
            for (Item item : rule.items) items.computeIfAbsent(item, key -> new ArrayList<>()).add(rule);
        }
        effects.sort(Comparator.comparingInt((CitRule rule) -> rule.layer).thenComparing(CitRule.ORDER));
        enchantments = List.copyOf(effects);
        useGlint = defaultGlint;
    }

    public static CitRule find(CitRule.Type type, ItemStack stack, EnumHand hand) {
        for (CitRule rule : candidates(type, stack)) {
            if (rule.matches(stack, hand)) return rule;
        }
        return null;
    }

    public static List<CitRule> candidates(CitRule.Type type, ItemStack stack) {
        if (stack.isEmpty()) return List.of();
        Map<Item, List<CitRule>> items = BY_ITEM.get(type);
        return items == null ? List.of() : items.getOrDefault(stack.getItem(), List.of());
    }

    public static boolean hasEnchantment(ItemStack stack, EnumHand hand) {
        if (stack.isEmpty()) return false;
        for (CitRule rule : enchantments) {
            if (rule.matches(stack, hand)) return true;
        }
        return false;
    }

    public static void collectEnchantments(ItemStack stack, EnumHand hand, List<CitRule> destination) {
        destination.clear();
        if (stack.isEmpty()) return;
        boolean selected = false;
        int layer = 0;
        for (CitRule rule : enchantments) {
            if ((!selected || rule.layer != layer) && rule.matches(stack, hand)) {
                destination.add(rule);
                layer = rule.layer;
                selected = true;
            }
        }
    }

    public static boolean useGlint() {
        return useGlint;
    }

    public static EnumHand hand() {
        return hand;
    }

    public static EnumHand swapHand(EnumHand value) {
        EnumHand previous = hand;
        hand = value;
        return previous;
    }
}
