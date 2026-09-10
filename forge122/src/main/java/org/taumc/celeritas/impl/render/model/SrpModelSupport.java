// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import org.taumc.celeritas.impl.render.model.SrpModelRegistry.Entry;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;

import static org.taumc.celeritas.impl.render.model.SrpModelRegistry.ENTRIES;

public final class SrpModelSupport {
    private static final ClassValue<Layout> LAYOUTS = new ClassValue<>() {
        @Override
        protected Layout computeValue(Class<?> type) {
            Entry entry = ENTRIES.get(type.getName());
            if (entry == null) return new Layout(null, new Field[0], new Field[0]);
            try {
                String[] names = entry.root().split("\\|");
                Field[] roots = new Field[names.length];
                for (int i = 0; i < names.length; i++) {
                    roots[i] = type.getField(names[i]);
                    if (roots[i].getType() != ModelRenderer.class || Modifier.isStatic(roots[i].getModifiers())) {
                        return new Layout(null, new Field[0], new Field[0]);
                    }
                }
                return new Layout(entry, roots, type.getFields());
            } catch (NoSuchFieldException exception) {
                return new Layout(null, new Field[0], new Field[0]);
            }
        }
    };

    private SrpModelSupport() {
    }

    private record Layout(Entry entry, Field[] roots, Field[] fields) {
    }

    public static boolean isRegistered(ModelBase model) {
        return LAYOUTS.get(model.getClass()).entry() != null;
    }

    public static boolean supports(ModelBase model) {
        Entry entry = LAYOUTS.get(model.getClass()).entry();
        return entry != null && entry.enabled();
    }

    public static boolean supportsEntity(Class<?> type) {
        for (Entry entry : ENTRIES.values()) {
            if (entry.entity().equals(type.getName())) return entry.enabled();
        }
        return false;
    }

    public static boolean isRoot(ModelBase model, ModelRenderer part) throws IllegalAccessException {
        Layout layout = LAYOUTS.get(model.getClass());
        if (layout.entry() == null || !layout.entry().enabled()) return false;
        for (Field root : layout.roots()) if (root.get(model) == part) return true;
        return false;
    }

    public static int rootCacheLimit(ModelBase model) {
        return 8 * LAYOUTS.get(model.getClass()).roots().length;
    }

    public static IdentityHashMap<ModelRenderer, Boolean> dynamicParts(ModelBase model) throws IllegalAccessException {
        Layout layout = LAYOUTS.get(model.getClass());
        IdentityHashMap<ModelRenderer, Boolean> dynamic = new IdentityHashMap<>();
        if (layout.entry() == null) return dynamic;
        for (Field field : layout.fields()) {
            if (field.getType() == ModelRenderer.class && !Modifier.isStatic(field.getModifiers())) {
                ModelRenderer part = (ModelRenderer) field.get(model);
                if (part != null) dynamic.merge(part, !layout.entry().fixed().contains(field.getName()), (a, b) -> a || b);
            }
        }
        return dynamic;
    }
}
