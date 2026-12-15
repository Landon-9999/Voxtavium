package net.irisshaders.iris.compat.dh;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderProxy;
import com.seibel.distanthorizons.api.objects.DhApiResult;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class DistantHorizonsTextures {
    private static IDhApiConfigValue<?> texturesEnabled;
    private static MethodHandle atlasId;

    private DistantHorizonsTextures() {
    }

    static void initialize() {
        try {
            var lookup = MethodHandles.publicLookup();
            var texture = IDhApiGraphicsConfig.class.getMethod("texture");
            var config = texture.invoke(DhApi.Delayed.configs.graphics());
            atlasId = lookup.findVirtual(IDhApiRenderProxy.class, "getDhBlockRatioAtlasTextureGlId",
                    MethodType.methodType(DhApiResult.class));
            texturesEnabled = (IDhApiConfigValue<?>) texture.getReturnType().getMethod("texturesEnabled").invoke(config);
        } catch (NoSuchMethodException olderApi) {
            return;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to resolve Distant Horizons texture settings", e);
        }
    }

    public static boolean enabled() {
        return texturesEnabled != null && Boolean.TRUE.equals(texturesEnabled.getValue());
    }

    static int atlasId() {
        if (!enabled() || DhApi.Delayed.renderProxy == null) return 0;
        try {
            var result = (DhApiResult<?>) atlasId.invokeExact(DhApi.Delayed.renderProxy);
            return result.success && result.payload instanceof Integer id && id > 0 ? id : 0;
        } catch (Throwable e) {
            throw new IllegalStateException("Unable to query Distant Horizons block atlas", e);
        }
    }
}
