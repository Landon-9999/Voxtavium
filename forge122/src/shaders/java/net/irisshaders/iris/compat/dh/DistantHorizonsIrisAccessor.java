package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import org.taumc.celeritas.interfaces.IRenderTargetExt;

public final class DistantHorizonsIrisAccessor {
	private static final String ACCESSOR_CLASS = "com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.IIrisAccessor";
	private static final String MOD_ACCESSOR_CLASS = "com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.IModAccessor";
	private static final String INJECTOR_CLASS = "com.seibel.distanthorizons.core.dependencyInjection.ModAccessorInjector";
	private static boolean registered;

	private DistantHorizonsIrisAccessor() {
	}

	public static void register() {
		if (registered) {
			return;
		}

		try {
			ClassLoader loader = DistantHorizonsIrisAccessor.class.getClassLoader();
			Class<?> accessorClass = Class.forName(ACCESSOR_CLASS, false, loader);
			Class<?> modAccessorClass = Class.forName(MOD_ACCESSOR_CLASS, false, loader);
			Class<?> injectorClass = Class.forName(INJECTOR_CLASS, true, loader);
			Object injector = injectorClass.getField("INSTANCE").get(null);
			Method get = injectorClass.getMethod("get", Class.class);

			if (get.invoke(injector, accessorClass) != null) {
				registered = true;
				return;
			}

			Object accessor = Proxy.newProxyInstance(loader, new Class<?>[] { accessorClass }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "getModName":
						return "Voxtavium";
					case "isShaderPackInUse":
						WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
						return pipeline != null && !(pipeline instanceof VanillaRenderingPipeline);
					case "isRenderingShadowPass":
						return ShadowRenderingState.areShadowsCurrentlyBeingRendered();
					case "isReverseZDuringShaders":
					case "supportsMultiBackend":
						return false;
					case "getFramebufferDepthTextureId":
						return ((IRenderTargetExt) args[0]).getIris$depthTextureId();
					case "finishDelayedSetup":
						return null;
					case "getDelayedSetupComplete":
						return true;
					case "toString":
						return "CeleritasDistantHorizonsAccessor";
					case "hashCode":
						return System.identityHashCode(proxy);
					case "equals":
						return proxy == args[0];
					default:
						throw new UnsupportedOperationException(method.toString());
				}
			});

			Method bind = injectorClass.getMethod("bind", Class.class, modAccessorClass);
			bind.invoke(injector, accessorClass, accessor);
			registered = true;
			IRIS_LOGGER.info("Registered Distant Horizons shader accessor.");
		} catch (ClassNotFoundException ignored) {
		} catch (ReflectiveOperationException | RuntimeException e) {
			IRIS_LOGGER.warn("Failed to register Distant Horizons shader accessor.", e);
		}
	}
}
