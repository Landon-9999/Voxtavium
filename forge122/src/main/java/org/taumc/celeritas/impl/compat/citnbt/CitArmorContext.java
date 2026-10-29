package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class CitArmorContext {
    private static final ThreadLocal<ItemStack> STACK = ThreadLocal.withInitial(() -> ItemStack.EMPTY);
    private static final Map<ResourceLocation, ResourceLocation> TEXTURES = new ConcurrentHashMap<>();

    private CitArmorContext() {
    }

    public static ItemStack stack() {
        return STACK.get();
    }

    public static ItemStack swap(ItemStack stack) {
        ItemStack previous = STACK.get();
        STACK.set(stack);
        return previous;
    }

    public static ResourceLocation texture(ResourceLocation sprite) {
        return TEXTURES.computeIfAbsent(sprite, CitArmorContext::directTexture);
    }

    private static ResourceLocation directTexture(ResourceLocation sprite) {
        String path = sprite.getPath();
        int separator = path.indexOf('/');
        String root = separator < 0 ? path : path.substring(0, separator);
        if (root.equals("blocks") || root.equals("items") || root.equals("entity")
                || root.equals("models") || root.equals("misc") || root.equals("gui")
                || root.equals("font") || root.equals("map") || root.equals("environment")
                || root.equals("painting") || root.equals("particle") || root.equals("effect")
                || root.equals("colormap")) {
            path = "textures/" + path;
        }
        if (!path.endsWith(".png")) {
            path += ".png";
        }
        return new ResourceLocation(sprite.getNamespace(), path);
    }
}
