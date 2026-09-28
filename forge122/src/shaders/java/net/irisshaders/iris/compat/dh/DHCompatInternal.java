package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;
import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiFramebuffer;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiGenericObjectShaderProgram;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3f;
import com.seibel.distanthorizons.coreapi.DependencyInjection.OverrideInjector;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.gl.texture.DepthBufferFormat;
import net.irisshaders.iris.gl.texture.DepthCopyStrategy;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import org.taumc.celeritas.CeleritasShaderVersionService;
import org.taumc.celeritas.interfaces.IRenderTargetExt;
import org.taumc.celeritas.impl.render.sky.ShaderCloudRendering;
import net.irisshaders.iris.targets.DepthTexture;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20C;

public class DHCompatInternal {
	private static final DistantHorizonsClipPlanes CLIP_PLANES = new DistantHorizonsClipPlanes();
	public static final DHCompatInternal SHADERLESS = new DHCompatInternal(null, false);
	static boolean dhEnabled;
	private static int guiScale = -1;
	private final VintageIrisRenderingPipeline pipeline;
	public boolean shouldOverrideShadow;
	public boolean shouldOverride;
	private GlFramebuffer dhGenericFramebuffer;
	private IrisLodRenderProgram solidProgram;
	private IrisGenericRenderProgram genericShader;
	private IrisLodRenderProgram translucentProgram;
	private IrisLodRenderProgram shadowProgram;
	private GlFramebuffer dhTerrainFramebuffer;
	private DhFrameBufferWrapper dhTerrainFramebufferWrapper;
	private GlFramebuffer dhWaterFramebuffer;
	private GlFramebuffer dhShadowFramebuffer;
	private DhFrameBufferWrapper dhShadowFramebufferWrapper;
	private DepthTexture depthTexNoTranslucent;
	private boolean translucentDepthDirty;
	private int storedDepthTex = -1;
	private boolean incompatible = false;
	private int cachedVersion;
	private final DistantHorizonsShadowCullingFrustum shadowFrustum = new DistantHorizonsShadowCullingFrustum();

	public DHCompatInternal(VintageIrisRenderingPipeline pipeline, boolean dhShadowEnabled) {
		CLIP_PLANES.clear();
		this.pipeline = pipeline;

		if (pipeline == null || DhApi.Delayed.configs == null || !DhApi.Delayed.configs.graphics().renderingEnabled().getValue()) {
			return;
		}

		if (pipeline.getDHTerrainShader().isEmpty() && pipeline.getDHWaterShader().isEmpty()) {
			IRIS_LOGGER.warn("No DH shader found in this pack.");
			incompatible = true;
			return;
		}

		cachedVersion = ((IRenderTargetExt) Minecraft.getMinecraft().getFramebuffer()).iris$getDepthBufferVersion();

		createDepthTex(Minecraft.getMinecraft().getFramebuffer().framebufferWidth, Minecraft.getMinecraft().getFramebuffer().framebufferHeight);
		translucentDepthDirty = true;

		ProgramSource terrain = pipeline.getDHTerrainShader().orElse(pipeline.getDHWaterShader().orElseThrow());
		solidProgram = IrisLodRenderProgram.createProgram(terrain.getName(), false, false, terrain, pipeline.getCustomUniforms(), pipeline);

		ProgramSource generic = pipeline.getDHGenericShader().orElse(terrain);
		genericShader = IrisGenericRenderProgram.createProgram(generic.getName() + "_g", false, false, generic, pipeline.getCustomUniforms(), pipeline);
		dhGenericFramebuffer = pipeline.createDHFramebuffer(generic, false);

		if (pipeline.getDHWaterShader().isPresent()) {
			ProgramSource water = pipeline.getDHWaterShader().get();
			translucentProgram = IrisLodRenderProgram.createProgram(water.getName(), false, true, water, pipeline.getCustomUniforms(), pipeline);
			dhWaterFramebuffer = pipeline.createDHFramebuffer(water, true);
		}

		if (pipeline.getDHShadowShader().isPresent() && dhShadowEnabled) {
			ProgramSource shadow = pipeline.getDHShadowShader().get();
			shadowProgram = IrisLodRenderProgram.createProgram(shadow.getName(), true, false, shadow, pipeline.getCustomUniforms(), pipeline);
			if (pipeline.hasShadowRenderTargets()) {
				dhShadowFramebuffer = pipeline.createDHFramebufferShadow(shadow);
				dhShadowFramebufferWrapper = new DhFrameBufferWrapper(dhShadowFramebuffer);
			}
			shouldOverrideShadow = shadowProgram != null && dhShadowFramebufferWrapper != null;
		} else {
			shouldOverrideShadow = false;
		}

		dhTerrainFramebuffer = pipeline.createDHFramebuffer(terrain, false);
		dhTerrainFramebufferWrapper = new DhFrameBufferWrapper(dhTerrainFramebuffer);

		if (translucentProgram == null) {
			translucentProgram = solidProgram;
		}

		shouldOverride = true;
	}

	public static int getDhBlockRenderDistance() {
		if (DhApi.Delayed.configs == null) {
			// Called before DH has finished setup
			return 0;
		}

		return DhApi.Delayed.configs.graphics().chunkRenderDistance().getValue() * 16;
	}

	public static int getRenderDistance() {
		return getDhBlockRenderDistance();
	}

	public static float getFarPlane() {
		return useFrameClipPlanes() ? getFrameClipPlanes().far() : queryFarPlane();
	}

	public static boolean useFrameClipPlanes() {
		return DhApi.Delayed.configs != null && DhApi.Delayed.renderProxy != null;
	}

	private static DistantHorizonsClipPlanes.Planes getFrameClipPlanes() {
		return CLIP_PLANES.get(SystemTimeUniforms.COUNTER.getAsInt(),
			DHCompatInternal::queryNearPlane, DHCompatInternal::queryFarPlane);
	}

	private static float queryFarPlane() {
		if (DhApi.Delayed.configs == null) {
			// Called before DH has finished setup
			return 0;
		}

		int lodChunkDist = DhApi.Delayed.configs.graphics().chunkRenderDistance().getValue();
		int lodBlockDist = lodChunkDist * 16;
		// sqrt 2 to prevent the corners from being cut off
		return (float) ((lodBlockDist + 512) * Math.sqrt(2));
	}

	public static float getNearPlane() {
		return useFrameClipPlanes() ? getFrameClipPlanes().near() : queryNearPlane();
	}

	private static float queryNearPlane() {
		if (DhApi.Delayed.renderProxy == null) {
			// Called before DH has finished setup
			return 0;
		}

		return DhApi.Delayed.renderProxy.getNearClipPlaneDistanceInBlocks(CapturedRenderingState.INSTANCE.getRealTickDelta());
	}

	public static boolean checkFrame() {
		if (DhApi.Delayed.configs == null) return dhEnabled;

		boolean renderingEnabled = DhApi.Delayed.configs.graphics().renderingEnabled().getValue();
		int currentGuiScale = Minecraft.getMinecraft().gameSettings.guiScale;
		boolean changed = dhEnabled != renderingEnabled || (guiScale != -1 && guiScale != currentGuiScale);

		dhEnabled = renderingEnabled;
		guiScale = currentGuiScale;

		if (changed && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline) {
			CeleritasShaderVersionService.INSTANCE.reload();
		}

		return dhEnabled;
	}

	public boolean incompatiblePack() {
		return incompatible;
	}

	public void reconnectDHTextures(int depthTex) {
		if (((IRenderTargetExt) Minecraft.getMinecraft().getFramebuffer()).iris$getDepthBufferVersion() != cachedVersion) {
			cachedVersion = ((IRenderTargetExt) Minecraft.getMinecraft().getFramebuffer()).iris$getDepthBufferVersion();
			createDepthTex(Minecraft.getMinecraft().getFramebuffer().framebufferWidth, Minecraft.getMinecraft().getFramebuffer().framebufferHeight);
		}
		if (storedDepthTex != depthTex && dhTerrainFramebuffer != null) {
			storedDepthTex = depthTex;
			dhTerrainFramebuffer.addDepthAttachmentBypass(depthTex);
			if (dhWaterFramebuffer != null) {
				dhWaterFramebuffer.addDepthAttachmentBypass(depthTex);
			}
			if (dhGenericFramebuffer != null) {
				dhGenericFramebuffer.addDepthAttachmentBypass(depthTex);
			}
		}
	}

	public void createDepthTex(int width, int height) {
		if (depthTexNoTranslucent != null) {
			depthTexNoTranslucent.destroy();
			depthTexNoTranslucent = null;
		}

		translucentDepthDirty = true;

		depthTexNoTranslucent = new DepthTexture("DH depth tex", width, height, DepthBufferFormat.DEPTH32F);
	}

	public void clear() {
		CLIP_PLANES.clear();
		OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, shadowFrustum);
		OverrideInjector.INSTANCE.unbind(IDhApiGenericObjectShaderProgram.class, genericShader);
		if (genericShader != null) {
			genericShader.free();
			genericShader = null;
		}
		if (depthTexNoTranslucent != null) {
			depthTexNoTranslucent.destroy();
			depthTexNoTranslucent = null;
		}
		if (translucentProgram == solidProgram) {
			translucentProgram = null;
		}
		if (solidProgram != null) {
			solidProgram.free();
			solidProgram = null;
		}
		if (translucentProgram != null) {
			translucentProgram.free();
			translucentProgram = null;
		}
		if (shadowProgram != null) {
			shadowProgram.free();
			shadowProgram = null;
		}
		shouldOverrideShadow = false;
		shouldOverride = false;
		dhTerrainFramebuffer = null;
		dhGenericFramebuffer = null;
		dhWaterFramebuffer = null;
		dhShadowFramebuffer = null;
		storedDepthTex = -1;
		translucentDepthDirty = true;

		OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, dhTerrainFramebufferWrapper);
		OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, dhShadowFramebufferWrapper);
		dhTerrainFramebufferWrapper = null;
		dhShadowFramebufferWrapper = null;
	}

	public void setModelPos(DhApiVec3f modelPos) {
		solidProgram.bind();
		solidProgram.setModelPos(modelPos);
		translucentProgram.bind();
		translucentProgram.setModelPos(modelPos);
		solidProgram.bind();
	}

	public IrisLodRenderProgram getSolidShader() {
		return solidProgram;
	}

	public GlFramebuffer getSolidFB() {
		return dhTerrainFramebuffer;
	}

	public DhFrameBufferWrapper getSolidFBWrapper() {
		return dhTerrainFramebufferWrapper;
	}

	public DistantHorizonsShadowCullingFrustum getShadowFrustum() {
		return shadowFrustum;
	}

	public void releaseShadowOverrides() {
		OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, shadowFrustum);
		OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, dhShadowFramebufferWrapper);
	}

	public IrisLodRenderProgram getShadowShader() {
		return shadowProgram;
	}

	public GlFramebuffer getShadowFB() {
		return dhShadowFramebuffer;
	}

	public DhFrameBufferWrapper getShadowFBWrapper() {
		return dhShadowFramebufferWrapper;
	}

	public IrisLodRenderProgram getTranslucentShader() {
		if (translucentProgram == null) {
			return solidProgram;
		}
		return translucentProgram;
	}

	public int getStoredDepthTex() {
		return storedDepthTex;
	}

	public void copyTranslucents(int width, int height) {
		if (translucentDepthDirty) {
			translucentDepthDirty = false;
            RENDER_SYSTEM.bindTexture(depthTexNoTranslucent.getTextureId());
			dhTerrainFramebuffer.bindAsReadBuffer();
			IrisRenderSystem.copyTexImage2D(GL20C.GL_TEXTURE_2D, 0, DepthBufferFormat.DEPTH32F.getGlInternalFormat(), 0, 0, width, height, 0);
		} else {
			DepthCopyStrategy.fastest(false).copy(dhTerrainFramebuffer, storedDepthTex, null, depthTexNoTranslucent.getTextureId(), width, height);
		}
	}

	public GlFramebuffer getTranslucentFB() {
		return dhWaterFramebuffer;
	}

	public GlFramebuffer getGenericFB() {
		return dhGenericFramebuffer;
	}

	public int getDepthTexNoTranslucent() {
		if (depthTexNoTranslucent == null) return 0;

		return depthTexNoTranslucent.getTextureId();
	}

	public IDhApiGenericObjectShaderProgram getGenericShader() {
		return genericShader;
	}

	public boolean avoidRenderingClouds() {
		return pipeline != null && ShaderCloudRendering.shouldSuppressDistantHorizons(pipeline);
	}
}
