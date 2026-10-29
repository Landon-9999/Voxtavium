package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.Arrays;

final class CitEnchantments {
    private CitEnchantments() {
    }

    static boolean matches(NBTTagList enchantments, int[] ids, CitRanges levels) {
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
            if (Arrays.binarySearch(ids, enchantment.getShort("id") & 65535) >= 0
                    && (levels == null || levels.contains(enchantment.getShort("lvl") & 65535))) return true;
        }
        return false;
    }

    static int level(NBTTagList enchantments, int[] ids, CitRanges levels) {
        int level = 0;
        for (int index = 0; index < enchantments.tagCount(); index++) {
            NBTTagCompound enchantment = enchantments.getCompoundTagAt(index);
            int value = enchantment.getShort("lvl") & 65535;
            if (ids == null) {
                level += value;
            } else if (Arrays.binarySearch(ids, enchantment.getShort("id") & 65535) >= 0 && (levels == null || levels.contains(value))) {
                level = Math.max(level, value);
            }
        }
        return level;
    }
}
