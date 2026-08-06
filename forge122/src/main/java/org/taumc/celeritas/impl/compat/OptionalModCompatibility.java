package org.taumc.celeritas.impl.compat;

import net.minecraft.client.renderer.EntityRenderer;
import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.betterbiomeblend.BetterBiomeBlendCompat;
import org.taumc.celeritas.impl.compat.entityculling.EntityCullingTileEntityFilter;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public final class OptionalModCompatibility {
    private OptionalModCompatibility() {
    }

    public static void validate() {
        BetterBiomeBlendCompat.validateCompatibility();
        EntityCullingTileEntityFilter.validateRenderListCompatibility();
        validateDynamicSurroundingsWeather();
    }

    private static void validateDynamicSurroundingsWeather() {
        if (!Loader.isModLoaded("dsurround")) {
            return;
        }

        try {
            Class<?> weatherClass = Class.forName(
                    "org.orecruncher.dsurround.client.renderer.weather.RenderWeather", false,
                    OptionalModCompatibility.class.getClassLoader());
            Method method = weatherClass.getDeclaredMethod("addRainParticles", EntityRenderer.class);
            if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != boolean.class) {
                throw new NoSuchMethodException("Unexpected Dynamic Surroundings weather signature");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            CeleritasVintage.logger().warn(
                    "Disabling Dynamic Surroundings shader-weather compatibility: expected signature is unavailable ({})",
                    exception.toString());
        }
    }
}
