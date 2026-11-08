package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagByte;
import net.minecraft.nbt.NBTTagByteArray;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagFloat;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagLong;
import net.minecraft.nbt.NBTTagShort;
import net.minecraft.nbt.NBTTagString;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class CitNbtMatcher {
    private final String[] path;
    private final String exact;
    private final Pattern pattern;
    private final CitRanges range;
    private final boolean negative;
    private final boolean raw;
    private final Boolean exists;
    private final Integer color;

    public CitNbtMatcher(String path, String value) {
        this.path = path.split("\\.", -1);
        for (String part : this.path) {
            if (part.isEmpty()) throw new IllegalArgumentException("Empty NBT path component in nbt." + path);
        }
        boolean negative = value.startsWith("!");
        if (negative) value = value.substring(1);
        this.raw = value.startsWith("raw:");
        if (this.raw) value = value.substring(4);
        if (!negative && value.startsWith("!")) {
            negative = true;
            value = value.substring(1);
        }
        this.negative = negative;
        Pattern pattern = null;
        CitRanges range = null;
        Boolean exists = null;
        Integer color = null;
        try {
            if (value.startsWith("exists:")) {
                String argument = value.substring(7);
                if (!argument.equals("true") && !argument.equals("false")) {
                    throw new IllegalArgumentException("nbt." + path + " exists: requires true or false, got '" + argument + "'");
                }
                exists = Boolean.valueOf(argument);
            } else if (value.startsWith("range:")) {
                range = CitRanges.parse(value.substring(6), "nbt." + path, Long.MIN_VALUE, Long.MAX_VALUE);
            } else if (value.startsWith("regex:") || value.startsWith("iregex:")) {
                boolean insensitive = value.startsWith("iregex:");
                pattern = Pattern.compile(value.substring(insensitive ? 7 : 6), insensitive ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
            } else if (value.startsWith("pattern:") || value.startsWith("ipattern:")) {
                boolean insensitive = value.startsWith("ipattern:");
                String wildcard = value.substring(insensitive ? 9 : 8);
                StringBuilder regex = new StringBuilder();
                int start = 0;
                for (int index = 0; index < wildcard.length(); index++) {
                    char character = wildcard.charAt(index);
                    if (character == '*' || character == '?') {
                        regex.append(Pattern.quote(wildcard.substring(start, index)));
                        regex.append(character == '*' ? ".*" : ".");
                        start = index + 1;
                    }
                }
                regex.append(Pattern.quote(wildcard.substring(start)));
                pattern = Pattern.compile(regex.toString(), Pattern.DOTALL | (insensitive ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0));
            } else if (!this.raw && value.matches("#[0-9a-fA-F]{1,8}")) {
                color = (int) Long.parseLong(value.substring(1), 16);
            }
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException("Invalid regex in nbt." + path + ": " + exception.getDescription(), exception);
        }
        this.exact = value;
        this.pattern = pattern;
        this.range = range;
        this.exists = exists;
        this.color = color;
    }

    public boolean matches(NBTTagCompound root) {
        boolean found = this.find(root, 0);
        boolean result = Boolean.FALSE.equals(this.exists) ? !found : found;
        return this.negative != result;
    }

    private boolean find(NBTBase tag, int depth) {
        if (tag == null) return false;
        if (depth == this.path.length) return this.matchesValue(tag);
        String key = this.path[depth];
        if (tag instanceof NBTTagCompound compound) {
            if (key.equals("*")) {
                for (String child : compound.getKeySet()) {
                    if (this.find(compound.getTag(child), depth + 1)) return true;
                }
                return false;
            }
            return this.find(compound.getTag(key), depth + 1);
        }
        if (tag instanceof NBTTagList list) {
            if (key.equals("count")) return depth + 1 == this.path.length && this.matchesCount(list.tagCount());
            if (key.equals("*")) {
                for (int index = 0; index < list.tagCount(); index++) {
                    if (this.find(list.get(index), depth + 1)) return true;
                }
                return false;
            }
            int index = index(key);
            return index >= 0 && index < list.tagCount() && this.find(list.get(index), depth + 1);
        }
        if (tag instanceof NBTTagByteArray array) {
            byte[] values = array.getByteArray();
            if (key.equals("count")) return depth + 1 == this.path.length && this.matchesCount(values.length);
            if (depth + 1 != this.path.length) return false;
            if (key.equals("*")) {
                for (byte value : values) if (this.matchesInteger(value, "b")) return true;
                return false;
            }
            int index = index(key);
            return index >= 0 && index < values.length && this.matchesInteger(values[index], "b");
        }
        if (tag instanceof NBTTagIntArray array) {
            int[] values = array.getIntArray();
            if (key.equals("count")) return depth + 1 == this.path.length && this.matchesCount(values.length);
            if (depth + 1 != this.path.length) return false;
            if (key.equals("*")) {
                for (int value : values) if (this.matchesInteger(value, "")) return true;
                return false;
            }
            int index = index(key);
            return index >= 0 && index < values.length && this.matchesInteger(values[index], "");
        }
        return false;
    }

    private boolean matchesCount(int count) {
        return this.matchesInteger(count, "");
    }

    private boolean matchesInteger(long value, String suffix) {
        if (this.exists != null) return true;
        if (this.range != null && !this.raw) return this.range.contains(value);
        if (this.color != null && suffix.isEmpty()) return value == this.color;
        String text = Long.toString(value);
        return this.matchesText(this.raw && !suffix.isEmpty() ? text + suffix : text);
    }

    private boolean matchesValue(NBTBase tag) {
        if (this.exists != null) return true;
        if (this.raw) return this.matchesText(tag.toString());
        if (tag instanceof NBTTagString string) return this.matchesText(string.getString());
        if (tag instanceof NBTTagByte number) return this.matchesInteger(number.getByte(), "b");
        if (tag instanceof NBTTagShort number) return this.matchesInteger(number.getShort(), "s");
        if (tag instanceof NBTTagInt number) return this.matchesInteger(number.getInt(), "");
        if (tag instanceof NBTTagLong number) return this.matchesInteger(number.getLong(), "L");
        if (tag instanceof NBTTagFloat number) return this.matchesText(Float.toString(number.getFloat()));
        if (tag instanceof NBTTagDouble number) return this.matchesText(Double.toString(number.getDouble()));
        return false;
    }

    private boolean matchesText(String value) {
        if (this.pattern != null) return this.pattern.matcher(value).matches();
        if (this.range != null) {
            try {
                return this.range.contains(Long.parseLong(value));
            } catch (NumberFormatException exception) {
                return false;
            }
        }
        return this.exact.equals(value);
    }

    private static int index(String key) {
        if (key.isEmpty()) return -1;
        long result = 0;
        for (int index = 0; index < key.length(); index++) {
            char character = key.charAt(index);
            if (character < '0' || character > '9') return -1;
            result = result * 10 + character - '0';
            if (result > Integer.MAX_VALUE) return -1;
        }
        return (int) result;
    }
}
