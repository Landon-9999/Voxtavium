package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ResourceLocation;

import java.util.HashSet;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

final class CitEnchantments {
    private static final Pattern NUMERIC = Pattern.compile("\\d+(?:-\\d*)?|-\\d+");

    private final Set<ResourceLocation> names;
    private final CitRanges numbers;
    private final IntFunction<ResourceLocation> nameById;

    private CitEnchantments(Set<ResourceLocation> names, CitRanges numbers, IntFunction<ResourceLocation> nameById) {
        this.names = names;
        this.numbers = numbers;
        this.nameById = nameById;
    }

    static CitEnchantments parse(String value, IntFunction<ResourceLocation> nameById) {
        if (value == null) return null;
        if (value.trim().isEmpty()) throw new IllegalArgumentException("enchantments/enchantmentIDs must not be empty");
        Set<ResourceLocation> names = new HashSet<>();
        StringJoiner numbers = new StringJoiner(" ");
        for (String token : value.trim().split("\\s+")) {
            if (NUMERIC.matcher(token).matches()) numbers.add(token);
            else names.add(new ResourceLocation(token));
        }
        return new CitEnchantments(Set.copyOf(names),
                numbers.length() == 0 ? null : CitRanges.parse(numbers.toString(), "enchantmentIDs", 0, 65535), nameById);
    }

    private boolean contains(int id) {
        if (this.numbers != null && this.numbers.contains(id)) return true;
        if (this.names.isEmpty()) return false;
        ResourceLocation name = this.nameById.apply(id);
        return name != null && this.names.contains(name);
    }

    static boolean matches(NBTTagList enchantments, CitEnchantments ids, CitRanges levels) {
        if (ids == null) {
            if (levels == null) return true;
            long total = 0;
            for (int index = 0; index < enchantments.tagCount(); index++) {
                total += enchantments.getCompoundTagAt(index).getShort("lvl") & 65535;
            }
            return levels.contains(total);
        }
        for (int index = 0; index < enchantments.tagCount(); index++) {
            NBTTagCompound enchantment = enchantments.getCompoundTagAt(index);
            if (ids.contains(enchantment.getShort("id") & 65535)
                    && (levels == null || levels.contains(enchantment.getShort("lvl") & 65535))) return true;
        }
        return false;
    }

    static int level(NBTTagList enchantments, CitEnchantments ids, CitRanges levels) {
        int level = 0;
        for (int index = 0; index < enchantments.tagCount(); index++) {
            NBTTagCompound enchantment = enchantments.getCompoundTagAt(index);
            int value = enchantment.getShort("lvl") & 65535;
            if (ids == null) {
                level += value;
            } else if (ids.contains(enchantment.getShort("id") & 65535) && (levels == null || levels.contains(value))) {
                level = Math.max(level, value);
            }
        }
        return level;
    }
}
