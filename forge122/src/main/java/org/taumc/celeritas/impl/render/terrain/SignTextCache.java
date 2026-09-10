// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;

public final class SignTextCache {
    private static final LinkedHashMap<Key, Entry> CACHE = new LinkedHashMap<>(64, 0.75F, true);
    private static FontRenderer cachedFont;

    private record Key(String text, String formatting, boolean unicode, boolean bidi) {}

    public record Entry(List<ITextComponent> lines, ITextComponent first, String formatted) {}

    public static Entry get(ITextComponent text, FontRenderer font, Supplier<List<ITextComponent>> render) {
        if (text.getClass() != TextComponentString.class || !text.getSiblings().isEmpty()
                || font.getClass() != FontRenderer.class) {
            return null;
        }
        String value = ((TextComponentString) text).getText();
        String formatting = text.getStyle().getFormattingCode();
        if (value.length() > 1024 || formatting.length() > 64) return null;
        if (cachedFont != font) {
            clear();
            cachedFont = font;
        }
        Key key = new Key(value, formatting, font.getUnicodeFlag(), font.getBidiFlag());
        Entry entry = CACHE.get(key);
        if (entry == null) {
            List<ITextComponent> lines = render.get();
            ITextComponent first = lines == null || lines.isEmpty() ? null : lines.get(0);
            entry = new Entry(lines, first, first == null ? "" : first.getFormattedText());
            CACHE.put(key, entry);
            if (CACHE.size() > 512) CACHE.remove(CACHE.keySet().iterator().next());
        }
        return entry;
    }

    public static void clear() {
        CACHE.clear();
        cachedFont = null;
    }
}
