package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiFogColorMode;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiFogDrawMode;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiFramebuffer;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiGenericObjectShaderProgram;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiAfterDhInitEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeApplyShaderRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeBufferRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericObjectRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderCleanupEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderPassEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeTextureClearEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiColorDepthTextureCreatedEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3f;
import com.seibel.distanthorizons.coreapi.DependencyInjection.OverrideInjector;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import org.taumc.celeritas.CeleritasShaderVersionService;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL43C;

import java.lang.reflect.Method;

public class LodRendererEvents {
	private static boolean eventHandlersBound = false;

	private static boolean atTranslucent = false;
	private static volatile boolean reloadAfterDhInit = false;
	private static volatile boolean shaderOverrideActive;
	private static EDhApiFogDrawMode previousFogOverride;
	private static IDhApiConfigValue<EDhApiFogColorMode> fogColor;
	private static boolean overridingFogColor;
	private static int textureWidth;
	private static int textureHeight;
	private static float cameraOffsetX;
	private static float cameraOffsetY;
	private static float cameraOffsetZ;
	private static boolean alphaTestEnabledBeforeTranslucent;
	private static final DistantHorizonsWaterCulling waterCulling = new DistantHorizonsWaterCulling(LodRendererEvents::isCameraInWater);
	private static final DhApiVec3f correctedModelPos = new DhApiVec3f();

	// constructor //

	public static void setupEventHandlers() {
		if (!eventHandlersBound) {
			eventHandlersBound = true;
			IRIS_LOGGER.info("Queuing DH event binding...");

			DhApiAfterDhInitEvent beforeCleanupEvent = new DhApiAfterDhInitEvent() {
				@Override
				public void afterDistantHorizonsInit(DhApiEventParam<Void> event) {
					lockVanillaGraphicsSettings();
					DistantHorizonsCloudRendering.initialize();
					DistantHorizonsTextures.initialize();
					IRIS_LOGGER.info("DH Ready, binding Iris event handlers...");
					reloadAfterDhInit = isShaderPackActive();

					setupSetDeferredBeforeRenderingEvent();
					setupReconnectDepthTextureEvent();
					setupGenericEvent();
					setupCreateDepthTextureEvent();
					setupTransparentRendererEventCancling();
					setupBeforeBufferClearEvent();
					setupBeforeRenderCleanupEvent();
					beforeBufferRenderEvent();
					setupBeforeRenderFrameBufferBinding();
					setupBeforeRenderPassEvent();
					setupBeforeApplyShaderEvent();
					DHCompatInternal.dhEnabled = DhApi.Delayed.configs.graphics().renderingEnabled().getValue();
					DHCompatInternal.texturesEnabled = DHCompatInternal.dhEnabled && DistantHorizonsTextures.enabled();
					IRIS_LOGGER.info("DH Iris events bound.");
				}
			};
			DhApi.events.bind(DhApiAfterDhInitEvent.class, beforeCleanupEvent);
		}
	}

	private static void lockVanillaGraphicsSettings() {
		try {
			Class<?> graphics = Class.forName("com.seibel.distanthorizons.core.config.Config$Client$Advanced$Graphics");
			Object entry = graphics.getField("overrideVanillaGraphicsSettings").get(null);
			Method setter;
			try {
				setter = entry.getClass().getMethod("setApiValue", Object.class, String.class);
			} catch (NoSuchMethodException e) {
				setter = entry.getClass().getMethod("setApiValue", Object.class);
				setter.invoke(entry, Boolean.FALSE);
				return;
			}
			setter.invoke(entry, Boolean.FALSE, "Voxtavium");
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Unable to API-lock Distant Horizons vanilla graphics overrides.", e);
		}
	}


	// setup event handlers //


	private static void setupSetDeferredBeforeRenderingEvent() {
		DhApiBeforeRenderEvent beforeRenderEvent = new DhApiBeforeRenderEvent() {
			// this event is called before DH starts any rendering prep
			// canceling it will prevent DH from rendering for that frame
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
				configureForWorldRender(isShaderPackActive());
			}
		};

		DhApi.events.bind(DhApiBeforeRenderEvent.class, beforeRenderEvent);
	}

	private static void setupReconnectDepthTextureEvent() {
		DhApiBeforeTextureClearEvent beforeRenderEvent = new DhApiBeforeTextureClearEvent() {
			@Override
			public void beforeClear(DhApiCancelableEventParam<DhApiRenderParam> event) {
				DHCompatInternal instance = getInstance();
				if (!instance.shouldOverride) {
					return;
				}
				var getResult = DhApi.Delayed.renderProxy.getDhDepthTextureId();
				if (getResult.success) {
					instance.reconnectDHTextures(getResult.payload);
				}
			}
		};

		DhApi.events.bind(DhApiBeforeTextureClearEvent.class, beforeRenderEvent);
	}

	public static void configureForWorldRender(boolean shaderPackActive) {
		if (DhApi.Delayed.renderProxy == null || DhApi.Delayed.configs == null) {
			return;
		}

		boolean shouldOverride = shaderPackActive && getInstance().shouldOverride;
		var world = Minecraft.getMinecraft().world;
		configureFogColor(!shouldOverride && world != null && !world.provider.hasSkyLight());
		if (world == null) return;

		DhApi.Delayed.renderProxy.setDeferTransparentRendering(shouldOverride);
		if (shaderOverrideActive != shouldOverride) {
			shaderOverrideActive = shouldOverride;
			var fog = DhApi.Delayed.configs.graphics().fog().drawMode();
			if (shouldOverride) {
				previousFogOverride = fog.getApiValue();
				if (previousFogOverride != EDhApiFogDrawMode.FOG_DISABLED) {
					fog.setValue(EDhApiFogDrawMode.FOG_DISABLED);
				}
			} else if (previousFogOverride != EDhApiFogDrawMode.FOG_DISABLED
					&& fog.getApiValue() == EDhApiFogDrawMode.FOG_DISABLED) {
				if (previousFogOverride == null) fog.clearValue();
				else fog.setValue(previousFogOverride);
			}
			DhApi.Delayed.renderProxy.clearRenderDataCache();
		}
	}

	private static void configureFogColor(boolean useWorldColor) {
		if (useWorldColor == overridingFogColor) return;

		if (useWorldColor) {
			if (fogColor == null) fogColor = DhApi.Delayed.configs.graphics().fog().color();
			if (fogColor.getApiValue() == null && fogColor.getValue() == EDhApiFogColorMode.USE_SKY_COLOR) {
				overridingFogColor = fogColor.setValue(EDhApiFogColorMode.USE_WORLD_FOG_COLOR);
			}
		} else {
			if (fogColor.getApiValue() == EDhApiFogColorMode.USE_WORLD_FOG_COLOR) {
				fogColor.clearValue();
			}
			overridingFogColor = false;
		}
	}

	public static boolean useShaderWaterColor() {
		return shaderOverrideActive;
	}

	public static void reloadIfPending() {
		if (!reloadAfterDhInit) {
			return;
		}

		reloadAfterDhInit = false;
		if (isShaderPackActive()) {
			CeleritasShaderVersionService.INSTANCE.reload();
		}
	}

	public static void setCameraOffset(float x, float y, float z) {
		cameraOffsetX = x;
		cameraOffsetY = y;
		cameraOffsetZ = z;
	}

	private static void setupGenericEvent() {
		DhApiBeforeGenericRenderSetupEvent beforeRenderEvent = new DhApiBeforeGenericRenderSetupEvent() {
			@Override
			public void beforeSetup(DhApiEventParam<DhApiRenderParam> dhApiEventParam) {
				if (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() && getInstance().getGenericFB() != null) {
					getInstance().getGenericFB().bind();
				}
			}
		};

		DhApiBeforeGenericObjectRenderEvent beforeDrawEvent = new DhApiBeforeGenericObjectRenderEvent() {
			@Override
			public void beforeRender(DhApiCancelableEventParam<EventParam> dhApiCancelableEventParam) {
				if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
					dhApiCancelableEventParam.cancelEvent();
					return;
				}
				if (dhApiCancelableEventParam.value.resourceLocationPath.equalsIgnoreCase("Clouds")) {
					if (getInstance().avoidRenderingClouds()) {
						dhApiCancelableEventParam.cancelEvent();
					}
				}
			}
		};

		DhApi.events.bind(DhApiBeforeGenericRenderSetupEvent.class, beforeRenderEvent);
		DhApi.events.bind(DhApiBeforeGenericObjectRenderEvent.class, beforeDrawEvent);
	}

	private static boolean isShaderPackActive() {
		return IrisCommon.getIrisConfig() != null && IrisCommon.getIrisConfig().areShadersEnabled() && IrisCommon.getCurrentPack().isPresent();
	}

	private static DHCompatInternal getInstance() {
		return (DHCompatInternal) IrisCommon.getPipelineManager().getPipeline().map(WorldRenderingPipeline::getDHCompat).map(DHCompat::getInstance).orElse(DHCompatInternal.SHADERLESS);
	}

	private static void setupCreateDepthTextureEvent() {
		DhApiColorDepthTextureCreatedEvent beforeRenderEvent = new DhApiColorDepthTextureCreatedEvent() {
			@Override
			public void onResize(DhApiEventParam<EventParam> input) {
				textureWidth = input.value.newWidth;
				textureHeight = input.value.newHeight;
			}
		};

		DhApi.events.bind(DhApiColorDepthTextureCreatedEvent.class, beforeRenderEvent);
	}

	private static void setupTransparentRendererEventCancling() {
		DhApiBeforeRenderEvent beforeRenderEvent = new DhApiBeforeRenderEvent() {
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
				if (getInstance().shouldOverride && ShadowRenderingState.areShadowsCurrentlyBeingRendered() && !getInstance().shouldOverrideShadow) {
					event.cancelEvent();
				}
			}
		};
		DhApiBeforeDeferredRenderEvent beforeRenderEvent2 = new DhApiBeforeDeferredRenderEvent() {
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
				if (getInstance().shouldOverride && ShadowRenderingState.areShadowsCurrentlyBeingRendered() && !getInstance().shouldOverrideShadow) {
					event.cancelEvent();
				}
			}
		};

		DhApi.events.bind(DhApiBeforeRenderEvent.class, beforeRenderEvent);
		DhApi.events.bind(DhApiBeforeDeferredRenderEvent.class, beforeRenderEvent2);
	}

	private static void setupBeforeRenderCleanupEvent() {
		DhApiBeforeRenderCleanupEvent beforeCleanupEvent = new DhApiBeforeRenderCleanupEvent() {
			@Override
			public void beforeCleanup(DhApiEventParam<DhApiRenderParam> event) {
				waterCulling.restore();
					DHCompatInternal instance = getInstance();
					if (instance.shouldOverride && (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() || instance.shouldOverrideShadow)) {
						if (event.value.renderPass == EDhApiRenderPass.OPAQUE && !ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
							instance.copyOpaqueDepth(textureWidth, textureHeight);
						}
						if (event.value.renderPass == EDhApiRenderPass.TRANSPARENT && !ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
							if (alphaTestEnabledBeforeTranslucent) {
								GlStateManager.enableAlpha();
							} else {
								GlStateManager.disableAlpha();
							}
						}
						if (ShadowRenderingState.areShadowsCurrentlyBeingRendered() && instance.getShadowShader() != null) {
							instance.getShadowShader().unbind();
						} else if (instance.getSolidShader() != null) {
							instance.getSolidShader().unbind();
						}
					}
			}
		};

		DhApi.events.bind(DhApiBeforeRenderCleanupEvent.class, beforeCleanupEvent);
	}

	private static void setupBeforeBufferClearEvent() {
		DhApiBeforeTextureClearEvent beforeCleanupEvent = new DhApiBeforeTextureClearEvent() {
			@Override
			public void beforeClear(DhApiCancelableEventParam<DhApiRenderParam> event) {
				if (event.value.renderPass == EDhApiRenderPass.OPAQUE) {
						if (ShadowRenderingState.areShadowsCurrentlyBeingRendered() && getInstance().shouldOverrideShadow) {
							event.cancelEvent();
					} else if (getInstance().shouldOverride) {
						GL43C.glClear(GL43C.GL_DEPTH_BUFFER_BIT);
						event.cancelEvent();
					}
				}
			}
		};

		DhApi.events.bind(DhApiBeforeTextureClearEvent.class, beforeCleanupEvent);
	}

	private static void beforeBufferRenderEvent() {
		DhApiBeforeBufferRenderEvent beforeCleanupEvent = new DhApiBeforeBufferRenderEvent() {
			@Override
			public void beforeRender(DhApiEventParam<EventParam> input) {
				DHCompatInternal instance = getInstance();
				if (instance.shouldOverride && (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() || instance.shouldOverrideShadow)) {
					DhApiVec3f modelPos = input.value.modelPos;
					correctedModelPos.x = modelPos.x - cameraOffsetX;
					correctedModelPos.y = modelPos.y - cameraOffsetY;
					correctedModelPos.z = modelPos.z - cameraOffsetZ;
					if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
						if (instance.getShadowShader() != null) {
							instance.getShadowShader().bind();
							instance.getShadowShader().setModelPos(correctedModelPos);
						}
					} else {
						if (atTranslucent) {
							instance.getTranslucentShader().bind();
							instance.getTranslucentShader().setModelPos(correctedModelPos);
							waterCulling.beforeBuffer();
						} else {
							instance.getSolidShader().bind();
							instance.getSolidShader().setModelPos(correctedModelPos);
						}
					}
				}
			}
		};

		DhApi.events.bind(DhApiBeforeBufferRenderEvent.class, beforeCleanupEvent);
	}

	private static void setupBeforeRenderFrameBufferBinding() {
		DhApiBeforeRenderSetupEvent beforeRenderPassEvent = new DhApiBeforeRenderSetupEvent() {
			@Override
			public void beforeSetup(DhApiEventParam<DhApiRenderParam> event) {
				DHCompatInternal instance = getInstance();

				OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, instance.getShadowFrustum());
				OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, instance.getShadowFBWrapper());
				OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, instance.getSolidFBWrapper());
				OverrideInjector.INSTANCE.unbind(IDhApiGenericObjectShaderProgram.class, instance.getGenericShader());

				if (instance.shouldOverride) {
					if (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() && instance.getGenericShader() != null) {
						OverrideInjector.INSTANCE.bind(IDhApiGenericObjectShaderProgram.class, instance.getGenericShader());
					}

					if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
						if (instance.shouldOverrideShadow) {
						OverrideInjector.INSTANCE.bind(IDhApiFramebuffer.class, instance.getShadowFBWrapper());
						OverrideInjector.INSTANCE.bind(IDhApiShadowCullingFrustum.class, instance.getShadowFrustum());
						}
					} else {
						OverrideInjector.INSTANCE.bind(IDhApiFramebuffer.class, instance.getSolidFBWrapper());
					}
				}
			}
		};
		DhApi.events.bind(DhApiBeforeRenderSetupEvent.class, beforeRenderPassEvent);

	}

	private static boolean isCameraInWater(float partialTicks) {
		Minecraft client = Minecraft.getMinecraft();
		var camera = client.getRenderViewEntity();
		return client.world != null && camera != null
			&& ActiveRenderInfo.getBlockStateAtEntityViewpoint(client.world, camera, partialTicks).getMaterial() == Material.WATER;
	}

	private static void setupBeforeRenderPassEvent() {
		DhApiBeforeRenderPassEvent beforeCleanupEvent = new DhApiBeforeRenderPassEvent() {
			@Override
			public void beforeRender(DhApiEventParam<DhApiRenderParam> event) {
				DHCompatInternal instance = getInstance();

				waterCulling.restore();

				// config overrides
				if (instance.shouldOverride && (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() || instance.shouldOverrideShadow)) {
					DhApi.Delayed.configs.graphics().ambientOcclusion().enabled().setValue(false);

					if (event.value.renderPass == EDhApiRenderPass.OPAQUE_AND_TRANSPARENT) {
						IRIS_LOGGER.error("Unexpected; somehow the Opaque + Translucent pass ran with shaders on.");
					}
				} else {
					DhApi.Delayed.configs.graphics().ambientOcclusion().enabled().clearValue();
				}


				// cleanup
				if (event.value.renderPass == EDhApiRenderPass.OPAQUE) {
					if (instance.shouldOverride && (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() || instance.shouldOverrideShadow)) {
						if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
							instance.getShadowShader().bind();
						} else {
							instance.getSolidShader().bind();
						}
						atTranslucent = false;
					}
				}


				// opaque
				if (event.value.renderPass == EDhApiRenderPass.OPAQUE) {
					float partialTicks = event.value.partialTicks;

					if (instance.shouldOverride && (!ShadowRenderingState.areShadowsCurrentlyBeingRendered() || instance.shouldOverrideShadow)) {
						if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
							instance.getShadowShader().fillUniformData(
								CommonShadowRenderer.PROJECTION, CommonShadowRenderer.MODELVIEW,
								0, //MC.getWrappedClientLevel().getMinHeight(),
								partialTicks);
						} else {
							Matrix4fc projection = CapturedRenderingState.INSTANCE.getGbufferProjection();
							instance.getSolidShader().fillUniformData(
								getDhProjection(projection, event.value),
								getDhCameraModelView(),
								0, //MC.getWrappedClientLevel().getMinHeight(),
								partialTicks);
						}
					}
				}


				// transparent
				if (event.value.renderPass == EDhApiRenderPass.TRANSPARENT) {
					float partialTicks = event.value.partialTicks;
					boolean shadowPass = ShadowRenderingState.areShadowsCurrentlyBeingRendered();

					if (shadowPass && !instance.shouldOverrideShadow) {
						return;
					}

					if (instance.shouldOverrideShadow && shadowPass) {
						instance.getShadowShader().bind();
						instance.getShadowFB().bind();
						atTranslucent = true;

						return;
					}

					if (instance.shouldOverride && instance.getTranslucentFB() != null) {
						instance.getTranslucentShader().bind();
						waterCulling.begin(partialTicks);
						alphaTestEnabledBeforeTranslucent = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
						GlStateManager.disableAlpha();
						Matrix4fc projection = CapturedRenderingState.INSTANCE.getGbufferProjection();

						instance.getTranslucentShader().fillUniformData(
							getDhProjection(projection, event.value),
							getDhCameraModelView(),
							0, //MC.getWrappedClientLevel().getMinHeight(),
							partialTicks);

						instance.getTranslucentFB().bind();
					}

					atTranslucent = true;
				}

			}
		};

		DhApi.events.bind(DhApiBeforeRenderPassEvent.class, beforeCleanupEvent);
	}

	private static Matrix4fc getDhCameraModelView() {
		return CapturedRenderingState.INSTANCE.getGbufferModelView();
	}

	private static Matrix4fc getDhProjection(Matrix4fc projection, DhApiRenderParam renderParam) {
		if (DHCompatInternal.useFrameClipPlanes()) {
			return DHCompat.getProjection();
		}
		return new Matrix4f().setPerspective(projection.perspectiveFov(), projection.m11() / projection.m00(),
			renderParam.nearClipPlane, renderParam.farClipPlane);
	}

	private static void setupBeforeApplyShaderEvent() {
		DhApiBeforeApplyShaderRenderEvent beforeApplyShaderEvent = new DhApiBeforeApplyShaderRenderEvent() {
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
				waterCulling.restore();
				if (isShaderPackActive()) {
					DHCompatInternal instance = getInstance();
					if (!instance.shouldOverride && !instance.shouldOverrideShadow) {
						return;
					}

					OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, instance.getShadowFrustum());
					OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, instance.getShadowFBWrapper());
					OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, instance.getSolidFBWrapper());

					event.cancelEvent();
				}
			}
		};

		DhApi.events.bind(DhApiBeforeApplyShaderRenderEvent.class, beforeApplyShaderEvent);
	}


}
