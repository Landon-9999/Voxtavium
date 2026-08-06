package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class DistantHorizonsDeferredRenderer {
	private static Object clientApi;
	private static Field renderProxy;
	private static Method getDeferTransparentRendering;
	private static Method renderDeferred;
	private static boolean unavailable;

	private DistantHorizonsDeferredRenderer() {
	}

	public static void render() {
		if (unavailable || !isDeferredTransparentRendering()) {
			return;
		}

		try {
			if (renderDeferred == null) {
				Class<?> clientApiClass = Class.forName("com.seibel.distanthorizons.core.api.internal.ClientApi", false,
					DistantHorizonsDeferredRenderer.class.getClassLoader());
				clientApi = clientApiClass.getField("INSTANCE").get(null);
				renderDeferred = clientApiClass.getMethod("renderDeferredLodsForShaders");
			}
			renderDeferred.invoke(clientApi);
		} catch (ClassNotFoundException | NoClassDefFoundError e) {
			unavailable = true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			unavailable = true;
			IRIS_LOGGER.warn("Unable to invoke Distant Horizons deferred translucent rendering.", e);
		}
	}

	private static boolean isDeferredTransparentRendering() {
		try {
			if (renderProxy == null) {
				Class<?> delayedApi = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed", false,
					DistantHorizonsDeferredRenderer.class.getClassLoader());
				renderProxy = delayedApi.getField("renderProxy");
			}

			Object proxy = renderProxy.get(null);
			if (proxy == null) {
				return false;
			}

			if (getDeferTransparentRendering == null) {
				getDeferTransparentRendering = proxy.getClass().getMethod("getDeferTransparentRendering");
			}
			return Boolean.TRUE.equals(getDeferTransparentRendering.invoke(proxy));
		} catch (ClassNotFoundException | NoClassDefFoundError e) {
			unavailable = true;
			return false;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			unavailable = true;
			IRIS_LOGGER.warn("Unable to inspect Distant Horizons deferred translucent rendering.", e);
			return false;
		}
	}
}
