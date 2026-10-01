package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import org.taumc.celeritas.impl.render.sky.ShaderCloudRendering;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

public final class DistantHorizonsCloudRendering {
    private static IDhApiConfigValue<Boolean> renderingEnabled;
    private static IDhApiConfigValue<Boolean> genericRenderingEnabled;
    private static IDhApiConfigValue<Boolean> cloudRenderingEnabled;
    private static MethodHandle getWrapper;
    private static MethodHandle getDhLevel;
    private static MethodHandle isRendering;
    private static MethodHandle getCloudHandler;

    private DistantHorizonsCloudRendering() {
    }

    public static void initialize() {
        try {
            ClassLoader loader = DistantHorizonsCloudRendering.class.getClassLoader();
            Class<?> wrapper = Class.forName("com.seibel.distanthorizons.common.wrappers.world.ClientLevelWrapper", false, loader);
            Class<?> levelWrapper = Class.forName("com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper", false, loader);
            Class<?> clientLevel = Class.forName("com.seibel.distanthorizons.core.level.IDhClientLevel", false, loader);
            Class<?> level = Class.forName("com.seibel.distanthorizons.core.level.AbstractDhLevel", false, loader);
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            getWrapper = lookup.unreflect(wrapper.getMethod("getWrapper", WorldClient.class))
                    .asType(MethodType.methodType(Object.class, WorldClient.class));
            getDhLevel = lookup.unreflect(levelWrapper.getMethod("getDhLevel"))
                    .asType(MethodType.methodType(Object.class, Object.class));
            isRendering = lookup.unreflect(clientLevel.getMethod("isRendering"))
                    .asType(MethodType.methodType(boolean.class, Object.class));
            Field cloudHandler = level.getDeclaredField("cloudRenderHandler");
            cloudHandler.setAccessible(true);
            getCloudHandler = lookup.unreflectGetter(cloudHandler)
                    .asType(MethodType.methodType(Object.class, Object.class));
            var graphics = DhApi.Delayed.configs.graphics();
            renderingEnabled = graphics.renderingEnabled();
            genericRenderingEnabled = graphics.genericRendering().renderingEnabled();
            cloudRenderingEnabled = graphics.genericRendering().cloudRenderingEnabled();
            ShaderCloudRendering.setDistantHorizonsCloudPresence(DistantHorizonsCloudRendering::areCloudsPresent);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to query Distant Horizons cloud presence.", e);
        }
    }

    private static boolean areCloudsPresent() {
        WorldClient world = Minecraft.getMinecraft().world;
        if (world == null || !renderingEnabled.getValue() || !genericRenderingEnabled.getValue()
                || !cloudRenderingEnabled.getValue()) {
            return false;
        }

        try {
            Object wrapper = (Object) getWrapper.invokeExact(world);
            if (wrapper == null) {
                return false;
            }
            Object level = (Object) getDhLevel.invokeExact(wrapper);
            return level != null && (boolean) isRendering.invokeExact(level)
                    && (Object) getCloudHandler.invokeExact(level) != null;
        } catch (Throwable e) {
            throw new IllegalStateException("Unable to query Distant Horizons cloud presence.", e);
        }
    }
}
