package org.taumc.celeritas.impl.compat.betterbiomeblend;

import net.minecraft.client.Minecraft;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public final class BetterBiomeBlendCompat {
    private static final String MOD_ID = "betterbiomeblend";
    private static final Field BLEND_RADIUS;
    private static final Method GET_COLOR_CHUNK_CACHE;
    private static final Method INVALIDATE_ALL;
    private static final boolean BACKING_WORLD_HOOK_SUPPORTED;

    static {
        Field blendRadius = null;
        Method getColorChunkCache = null;
        Method invalidateAll = null;
        boolean backingWorldHookSupported = false;

        if (Loader.isModLoaded(MOD_ID)) {
            try {
                ClassLoader classLoader = BetterBiomeBlendCompat.class.getClassLoader();
                Class<?> configClass = Class.forName(
                        "fionathemortal.betterbiomeblend.config.BetterBiomeBlendConfig", false, classLoader);
                Class<?> biomeColorClass = Class.forName(
                        "fionathemortal.betterbiomeblend.client.BiomeColor", false, classLoader);
                Class<?> colorChunkCacheClass = Class.forName(
                        "fionathemortal.betterbiomeblend.client.ColorChunkCache", false, classLoader);

                blendRadius = configClass.getField("blendRadius");
                getColorChunkCache = biomeColorClass.getMethod("getColorChunkCacheForWorld", World.class);
                invalidateAll = colorChunkCacheClass.getMethod("invalidateAll");
                Method backingWorldHook = biomeColorClass.getDeclaredMethod(
                        "getWorldFromBlockAccess", IBlockAccess.class);
                if (!Modifier.isStatic(blendRadius.getModifiers()) || blendRadius.getType() != int.class
                        || !Modifier.isStatic(getColorChunkCache.getModifiers())
                        || getColorChunkCache.getReturnType() != colorChunkCacheClass
                        || Modifier.isStatic(invalidateAll.getModifiers())
                        || invalidateAll.getReturnType() != void.class
                        || !Modifier.isStatic(backingWorldHook.getModifiers())
                        || backingWorldHook.getReturnType() != World.class) {
                    throw new NoSuchMethodException("Unexpected Betterer Biome Blender member signature");
                }
                backingWorldHookSupported = true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
                CeleritasVintage.logger().warn(
                        "Disabling Betterer Biome Blender compatibility: expected signatures are unavailable ({})",
                        exception.toString());
                blendRadius = null;
                getColorChunkCache = null;
                invalidateAll = null;
            }
        }

        BLEND_RADIUS = blendRadius;
        GET_COLOR_CHUNK_CACHE = getColorChunkCache;
        INVALIDATE_ALL = invalidateAll;
        BACKING_WORLD_HOOK_SUPPORTED = backingWorldHookSupported;
    }

    private BetterBiomeBlendCompat() {
    }

    public static boolean isLoaded() {
        return BLEND_RADIUS != null && GET_COLOR_CHUNK_CACHE != null && INVALIDATE_ALL != null
                && BACKING_WORLD_HOOK_SUPPORTED;
    }

    public static void validateCompatibility() {
        isLoaded();
    }

    public static int getBlendRadius() {
        try {
            return BLEND_RADIUS.getInt(null);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unable to read Better Biome Blender's blend radius", e);
        }
    }

    public static void setBlendRadius(int blendRadius) {
        try {
            BLEND_RADIUS.setInt(null, blendRadius);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unable to update Better Biome Blender's blend radius", e);
        }
    }

    public static void save() {
        ConfigManager.sync(MOD_ID, Config.Type.INSTANCE);

        Minecraft client = Minecraft.getMinecraft();
        if (client.world == null) {
            return;
        }

        try {
            Object cache = GET_COLOR_CHUNK_CACHE.invoke(null, client.world);
            if (cache != null) {
                INVALIDATE_ALL.invoke(cache);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to invalidate Better Biome Blender's color cache", e);
        }
    }
}
