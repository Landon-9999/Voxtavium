package org.taumc.celeritas.impl.compat.inspirations;

import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;

public final class InspirationsCompat {
    private InspirationsCompat() {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void install() {
        if (!Loader.isModLoaded("inspirations")) {
            return;
        }

        try {
            Class<?> clientUtil = Class.forName("knightminer.inspirations.library.client.ClientUtil");
            Field colorCacheField = clientUtil.getDeclaredField("colorCache");
            colorCacheField.setAccessible(true);
            Map colorCache = (Map) colorCacheField.get(null);
            colorCacheField.set(null, Collections.synchronizedMap(colorCache));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            CeleritasVintage.logger().warn("Unable to synchronize Inspirations color cache", e);
        }
    }
}
