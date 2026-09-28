package net.irisshaders.iris.shadows;

import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;
import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService.MINECRAFT_SHIM;

import java.util.List;

import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DistantHorizonsShadowRenderer;
import net.irisshaders.iris.gui.option.IrisVideoSettings;
import net.irisshaders.iris.pipeline.CommonIrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shaderpack.properties.ShadowCullState;
import net.irisshaders.iris.shadows.frustum.BoxCuller;
import net.irisshaders.iris.shadows.frustum.CommonFrustum;
import net.irisshaders.iris.shadows.frustum.CommonFrustumHolder;
import net.irisshaders.iris.shadows.frustum.CullEverythingFrustum;
import net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum;
import net.irisshaders.iris.shadows.frustum.advanced.ReversedAdvancedShadowCullingFrustum;
import net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum;
import net.irisshaders.iris.shadows.frustum.fallback.NonCullingFrustum;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.BlockRenderLayer;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.compat.mc.MCCamera;
import org.embeddedt.embeddium.compat.mc.MCLevelRenderer;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

import java.nio.FloatBuffer;

public class VintageShadowRenderer extends CommonShadowRenderer {
    private static final float MODERN_DEFAULT_NEAR_PLANE = -100.05F;
    private static final float MODERN_DEFAULT_FAR_PLANE = 156.0F;
    private final CommonIrisRenderingPipeline pipeline;
    private final ShadowCompositeRenderer compositeRenderer;
    private final CelestialUniforms celestialUniforms;
    private final FloatBuffer entityModelViewBuffer = BufferUtils.createFloatBuffer(16);
    private final Vector3f shadowLightVector = new Vector3f();
    private final ShadowFrustumCache terrainFrustumCache = new ShadowFrustumCache();
    private final ShadowFrustumCache entityFrustumCache = new ShadowFrustumCache();
    private ShadowEntityCamera shadowEntityCamera;
    private int renderListFrames;
    private boolean renderListLogged;

    public VintageShadowRenderer(CommonIrisRenderingPipeline pipeline, ProgramSource shadow, PackDirectives directives,
            ShadowRenderTargets shadowRenderTargets, ShadowCompositeRenderer compositeRenderer,
            boolean separateHardwareSamplers) {
        super(shadow, directives, shadowRenderTargets, separateHardwareSamplers);
        this.pipeline = pipeline;
        this.compositeRenderer = compositeRenderer;
        this.celestialUniforms = new CelestialUniforms(this.sunPathRotation);
        configureSamplingSettings(directives.getShadowDirectives());
    }

    @Override
    protected void initFrustumHolders() {
        NonCullingFrustum frustum = new NonCullingFrustum();
        this.terrainFrustumHolder = new CommonFrustumHolder().setInfo(frustum, "normal render distance", "disabled");
        this.entityFrustumHolder = new CommonFrustumHolder().setInfo(frustum, "shadow render distance", "conservative bounds");
    }

    @Override
    public void renderShadows(MCLevelRenderer levelRenderer, MCCamera playerCamera) {
        if (IrisVideoSettings.getOverriddenShadowDistance(IrisVideoSettings.shadowDistance) == 0) {
            return;
        }

        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer == null) {
            return;
        }

        Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
        MODELVIEW = createModelView(getShadowAngle(), this.intervalSize, this.sunPathRotation, camera);
        PROJECTION = this.fov == null
                ? createOrtho(this.halfPlaneLength, this.nearPlane, this.farPlane)
                : createPerspective(this.fov);
        renderDistance = this.renderDistanceMultiplier < 0.0F
                ? IrisVideoSettings.shadowDistance
                : (int) ((this.halfPlaneLength * this.renderDistanceMultiplier) / 16.0F);

        Minecraft client = Minecraft.getMinecraft();
        renderer.getRenderSectionManager().finishAllGraphUpdates();
        this.terrainFrustumHolder = this.createShadowFrustum(
                this.renderDistanceMultiplier,
                this.terrainFrustumHolder,
                this.terrainFrustumCache);
        this.terrainFrustumHolder.getFrustum().prepare(camera.x, camera.y, camera.z);
        Viewport normalViewport = renderer.getLastViewport();
        boolean renderChunksMany = client.renderChunksMany;
        boolean separatePlayerCulling = CeleritasVintage.options().advanced.useSeparateShaderTerrainCulling;
        int normalVisibleSections = renderer.getVisibleChunkCount();
        int renderListFrame = ++this.renderListFrames;
        ACTIVE = true;
        try {
            RENDER_SYSTEM.glViewport(0, 0, this.resolution, this.resolution);
            IrisRenderSystem.setShadowProjection(PROJECTION);
            RENDER_SYSTEM.disableCullFace();

            RenderDevice.enterManagedCode();
            try {
                client.renderChunksMany = separatePlayerCulling && renderChunksMany;
                org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.prepareShadowTerrain(renderer);
                renderer.getRenderSectionManager().markShadowGraphDirty();
                renderer.setupShadowTerrain(
                        normalViewport,
                        this.terrainFrustumHolder.getFrustum().sodium$createViewport(),
                        CeleritasWorldRenderer.captureCameraState(CapturedRenderingState.INSTANCE.getTickDelta()),
                        SystemTimeUniforms.COUNTER.getAsInt(),
                        separatePlayerCulling && client.player != null && client.player.isSpectator());
                if (!this.renderListLogged && renderListFrame >= 60) {
                    this.renderListLogged = true;
                    IRIS_LOGGER.info("Shadow render list: normalVisible={}, shadowVisible={}, total={}, shadowRenderDistance={}, halfPlane={}",
                            normalVisibleSections,
                            renderer.getVisibleChunkCount(),
                            renderer.getRenderSectionManager().getTotalSections(),
                            renderDistance,
                            this.halfPlaneLength);
                }
                client.renderChunksMany = renderChunksMany;

                if (this.shouldRenderTerrain) {
                    renderer.drawChunkLayer(BlockRenderLayer.SOLID, camera.x, camera.y, camera.z);
                    renderer.drawChunkLayer(BlockRenderLayer.CUTOUT_MIPPED, camera.x, camera.y, camera.z);
                    renderer.drawChunkLayer(BlockRenderLayer.CUTOUT, camera.x, camera.y, camera.z);
                }
            } finally {
                RenderDevice.exitManagedCode();
            }

            this.renderEntityShadows(client, camera);
            if (this.shouldRenderTerrain && this.pipeline instanceof net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline vintagePipeline) {
                org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.render(vintagePipeline, false);
            }
            if (this.shouldRenderTerrain) {
                DistantHorizonsShadowRenderer.render(this.pipeline.getDHCompat(),
                        this.terrainFrustumHolder.getFrustum().sodium$createViewport(), false);
            }
            this.targets.copyPreTranslucentDepth();

            RenderDevice.enterManagedCode();
            try {
                if (this.shouldRenderTranslucent) {
                    renderer.drawChunkLayer(BlockRenderLayer.TRANSLUCENT, camera.x, camera.y, camera.z);
                }
            } finally {
                RenderDevice.exitManagedCode();
            }

            if (this.shouldRenderTranslucent && this.pipeline instanceof net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline vintagePipeline) {
                org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.render(vintagePipeline, true);
            }
            if (this.shouldRenderTerrain && this.shouldRenderTranslucent) {
                DistantHorizonsShadowRenderer.render(this.pipeline.getDHCompat(),
                        this.terrainFrustumHolder.getFrustum().sodium$createViewport(), true);
            }
            generateMipmaps();
            this.pipeline.removePhaseIfNeeded();
            this.compositeRenderer.renderAll();
            this.debugStringTerrain = "terrain and legacy entity compatibility path";
        } finally {
            client.renderChunksMany = renderChunksMany;
            renderer.restoreViewport(normalViewport);
            RENDER_SYSTEM.enableCullFace();
            IrisRenderSystem.restorePlayerProjection();
            MINECRAFT_SHIM.bindMainFramebuffer();
            RENDER_SYSTEM.glViewport(0, 0, MINECRAFT_SHIM.getMainFramebufferWidth(), MINECRAFT_SHIM.getMainFramebufferHeight());
            ACTIVE = false;
        }
    }

    private CommonFrustumHolder createShadowFrustum(float renderMultiplier, CommonFrustumHolder holder,
            ShadowFrustumCache cache) {
        int normalRenderDistance = Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16;
        boolean cacheEnabled = CeleritasVintage.options().advanced.useShadowFrustumCache;
        if (!cacheEnabled) {
            cache.invalidate();
        }
        String distanceInfo;
        String cullingInfo;
        if ((this.packCullingState == ShadowCullState.DEFAULT && this.packHasVoxelization)
                || this.packCullingState == ShadowCullState.DISTANCE) {
            double distance = this.halfPlaneLength * renderMultiplier;
            String reason = this.packCullingState == ShadowCullState.DISTANCE
                    ? "(set by shader pack)"
                    : "(voxelization detected)";

            if (distance <= 0.0 || distance > normalRenderDistance) {
                if (cacheEnabled && cache.matchesBasic(0, renderMultiplier, normalRenderDistance, distance, 0.0)) {
                    return holder;
                }
                if (cacheEnabled) {
                    cache.updateBasic(0, renderMultiplier, normalRenderDistance, distance, 0.0);
                }
                return holder.setInfo(new NonCullingFrustum(),
                        "render distance = " + normalRenderDistance + " blocks (capped by normal render distance)",
                        "disabled " + reason);
            }

            if (cacheEnabled && cache.matchesBasic(1, renderMultiplier, normalRenderDistance, distance, 0.0)) {
                return holder;
            }
            if (cacheEnabled) {
                cache.updateBasic(1, renderMultiplier, normalRenderDistance, distance, 0.0);
            }
            return holder.setInfo(new BoxCullingFrustum(new BoxCuller(distance)),
                    distance + " blocks (set by shader pack)",
                    "distance only " + reason);
        }

        boolean reversed = this.packCullingState == ShadowCullState.REVERSED;
        if (reversed && renderMultiplier < 0.0F) {
            renderMultiplier = 1.0F;
        }

        double distance = (reversed ? this.voxelDistance : this.halfPlaneLength) * renderMultiplier;
        String setter = "(set by shader pack)";
        if (renderMultiplier < 0.0F) {
            distance = IrisVideoSettings.shadowDistance * 16.0;
            setter = "(set by user)";
        }

        boolean useDistanceCuller;
        if (distance >= normalRenderDistance && !reversed) {
            distanceInfo = "render distance = " + normalRenderDistance + " blocks (capped by normal render distance)";
            useDistanceCuller = false;
        } else {
            distanceInfo = distance + " blocks " + setter;
            if (distance == 0.0 && !reversed) {
                if (cacheEnabled && cache.matchesBasic(2, renderMultiplier, normalRenderDistance, distance, 0.0)) {
                    return holder;
                }
                if (cacheEnabled) {
                    cache.updateBasic(2, renderMultiplier, normalRenderDistance, distance, 0.0);
                }
                return holder.setInfo(new CullEverythingFrustum(), distanceInfo, "no shadows rendered");
            }
            useDistanceCuller = true;
        }

        cullingInfo = (reversed ? "Reversed" : "Advanced") + " Frustum Culling enabled";
        Vector4f shadowLightPosition = this.celestialUniforms.getShadowLightPositionInWorldSpace();
        this.shadowLightVector.set(
                shadowLightPosition.x(),
                shadowLightPosition.y(),
                shadowLightPosition.z()).normalize();
        Matrix4f modelView = CapturedRenderingState.INSTANCE.getGbufferModelView();
        Matrix4f projection = DistantHorizonsShadowRenderer.isEnabled(this.pipeline.getDHCompat())
                ? DHCompat.getProjection() : CapturedRenderingState.INSTANCE.getGbufferProjection();
        double secondaryDistance = reversed ? this.halfPlaneLength * renderMultiplier : 0.0;
        int cacheType = reversed ? 4 : 3;

        if (cacheEnabled && cache.matchesAdvanced(
                cacheType,
                renderMultiplier,
                normalRenderDistance,
                distance,
                secondaryDistance,
                modelView,
                projection,
                this.shadowLightVector)) {
            return holder;
        }
        if (cacheEnabled) {
            cache.updateAdvanced(
                    cacheType,
                    renderMultiplier,
                    normalRenderDistance,
                    distance,
                    secondaryDistance,
                    modelView,
                    projection,
                    this.shadowLightVector);
        }
        BoxCuller distanceCuller = useDistanceCuller ? new BoxCuller(distance) : null;

        if (reversed) {
            return holder.setInfo(new ReversedAdvancedShadowCullingFrustum(
                            modelView,
                            projection,
                            this.shadowLightVector,
                            distanceCuller,
                            new BoxCuller(secondaryDistance)),
                    distanceInfo,
                    cullingInfo);
        }

        return holder.setInfo(new AdvancedShadowCullingFrustum(
                        modelView,
                        projection,
                        this.shadowLightVector,
                        distanceCuller),
                distanceInfo,
                cullingInfo);
    }

    private void renderEntityShadows(Minecraft client, Vector3d camera) {
        if ((!this.shouldRenderEntities && !this.shouldRenderPlayer)
                && (!this.shouldRenderBlockEntities && !this.shouldRenderLightBlockEntities)) {
            this.renderedShadowEntities = 0;
            this.renderedShadowBlockEntities = 0;
            return;
        }

        this.entityModelViewBuffer.clear();
        MODELVIEW.get(this.entityModelViewBuffer);
        boolean sharesTerrainFrustum = this.entityShadowDistanceMultiplier == 1.0F
                || this.entityShadowDistanceMultiplier < 0.0F;
        if (sharesTerrainFrustum) {
            this.entityFrustumCache.invalidate();
            this.entityFrustumHolder.setInfo(
                    this.terrainFrustumHolder.getFrustum(),
                    this.terrainFrustumHolder.getDistanceInfo(),
                    this.terrainFrustumHolder.getCullingInfo());
        } else {
            this.entityFrustumHolder = this.createShadowFrustum(
                    this.renderDistanceMultiplier * this.entityShadowDistanceMultiplier,
                    this.entityFrustumHolder,
                    this.entityFrustumCache);
        }
        ICamera shadowCamera;
        if (CeleritasVintage.options().advanced.useShadowFrustumCache) {
            if (this.shadowEntityCamera == null) {
                this.shadowEntityCamera = new ShadowEntityCamera(
                        this.entityFrustumHolder.getFrustum(), camera, !sharesTerrainFrustum);
            } else {
                this.shadowEntityCamera.set(this.entityFrustumHolder.getFrustum(), camera, !sharesTerrainFrustum);
            }
            shadowCamera = this.shadowEntityCamera;
        } else {
            shadowCamera = new ShadowEntityCamera(
                    this.entityFrustumHolder.getFrustum(), camera, !sharesTerrainFrustum);
        }
        int previousPass = MinecraftForgeClient.getRenderPass();
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer != null) {
            renderer.resetVisibleBlockEntityCount();
        }

        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadMatrixf(this.entityModelViewBuffer);
        RenderHelper.enableStandardItemLighting();

        try {
            if (this.shouldRenderEntities || this.shouldRenderPlayer || this.shouldRenderBlockEntities || this.shouldRenderLightBlockEntities) {
                ForgeHooksClient.setRenderPass(0);
                client.renderGlobal.renderEntities(client.getRenderViewEntity(), shadowCamera,
                        CapturedRenderingState.INSTANCE.getTickDelta());

                ForgeHooksClient.setRenderPass(1);
                client.renderGlobal.renderEntities(client.getRenderViewEntity(), shadowCamera,
                        CapturedRenderingState.INSTANCE.getTickDelta());
            }

            this.renderedShadowEntities = this.shouldRenderEntities && client.world != null
                    ? client.world.loadedEntityList.size()
                    : this.shouldRenderPlayer ? 1 : 0;
            this.renderedShadowBlockEntities = this.shouldRenderBlockEntities || this.shouldRenderLightBlockEntities
                    ? rendererBlockEntityCount()
                    : 0;
        } finally {
            ForgeHooksClient.setRenderPass(previousPass);
            RenderHelper.disableStandardItemLighting();
            client.entityRenderer.disableLightmap();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private int rendererBlockEntityCount() {
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        return renderer == null ? 0 : renderer.getVisibleBlockEntityCount();
    }

    public boolean shouldRenderEntityShadows() {
        return this.shouldRenderEntities;
    }

    public boolean shouldRenderPlayerShadow() {
        return this.shouldRenderPlayer;
    }

    public boolean shouldRenderBlockEntityShadows() {
        return this.shouldRenderBlockEntities || this.shouldRenderLightBlockEntities;
    }

    public boolean shouldRenderOnlyLightBlockEntityShadows() {
        return !this.shouldRenderBlockEntities && this.shouldRenderLightBlockEntities;
    }

    private static final class ShadowEntityCamera implements ICamera {
        private CommonFrustum frustum;
        private Viewport viewport;

        private ShadowEntityCamera(CommonFrustum frustum, Vector3d camera, boolean prepare) {
            this.set(frustum, camera, prepare);
        }

        private void set(CommonFrustum frustum, Vector3d camera, boolean prepare) {
            this.frustum = frustum;
            if (prepare) {
                this.setPosition(camera.x, camera.y, camera.z);
            } else {
                this.viewport = this.frustum.sodium$createViewport();
            }
        }

        @Override
        public void setPosition(double x, double y, double z) {
            this.frustum.prepare(x, y, z);
            this.viewport = this.frustum.sodium$createViewport();
        }

        @Override
        public boolean isBoundingBoxInFrustum(AxisAlignedBB box) {
            return this.viewport.isBoxVisible(
                    box.minX,
                    box.minY,
                    box.minZ,
                    box.maxX,
                    box.maxY,
                    box.maxZ);
        }
    }

    private static final class ShadowFrustumCache {
        private boolean valid;
        private boolean advanced;
        private int type;
        private int renderMultiplierBits;
        private int normalRenderDistance;
        private long distanceBits;
        private long secondaryDistanceBits;
        private final Matrix4f modelView = new Matrix4f();
        private final Matrix4f projection = new Matrix4f();
        private final Vector3f lightVector = new Vector3f();

        private boolean matchesBasic(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance) {
            return this.matchesBase(type, renderMultiplier, normalRenderDistance, distance, secondaryDistance)
                    && !this.advanced;
        }

        private boolean matchesAdvanced(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance, Matrix4f modelView, Matrix4f projection,
                Vector3f lightVector) {
            return this.matchesBase(type, renderMultiplier, normalRenderDistance, distance, secondaryDistance)
                    && this.advanced
                    && this.modelView.equals(modelView)
                    && this.projection.equals(projection)
                    && this.lightVector.equals(lightVector);
        }

        private boolean matchesBase(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance) {
            return this.valid
                    && this.type == type
                    && this.renderMultiplierBits == Float.floatToIntBits(renderMultiplier)
                    && this.normalRenderDistance == normalRenderDistance
                    && this.distanceBits == Double.doubleToLongBits(distance)
                    && this.secondaryDistanceBits == Double.doubleToLongBits(secondaryDistance);
        }

        private void updateBasic(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance) {
            this.updateBase(type, renderMultiplier, normalRenderDistance, distance, secondaryDistance);
            this.advanced = false;
        }

        private void updateAdvanced(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance, Matrix4f modelView, Matrix4f projection,
                Vector3f lightVector) {
            this.updateBase(type, renderMultiplier, normalRenderDistance, distance, secondaryDistance);
            this.advanced = true;
            this.modelView.set(modelView);
            this.projection.set(projection);
            this.lightVector.set(lightVector);
        }

        private void updateBase(int type, float renderMultiplier, int normalRenderDistance,
                double distance, double secondaryDistance) {
            this.valid = true;
            this.type = type;
            this.renderMultiplierBits = Float.floatToIntBits(renderMultiplier);
            this.normalRenderDistance = normalRenderDistance;
            this.distanceBits = Double.doubleToLongBits(distance);
            this.secondaryDistanceBits = Double.doubleToLongBits(secondaryDistance);
        }

        private void invalidate() {
            this.valid = false;
        }
    }

    public static Matrix4f createModelView(float shadowAngle, float intervalSize, float sunPathRotation, Vector3d camera) {
        float skyAngle = shadowAngle < 0.25F ? shadowAngle + 0.75F : shadowAngle - 0.25F;
        Matrix4f modelView = new Matrix4f();
        if (!CeleritasVintage.options().advanced.useModernShadowDepthRange) {
            modelView.translate(0.0F, 0.0F, -100.0F);
        }
        modelView.rotateX((float) Math.toRadians(90.0F))
                .rotateZ((float) Math.toRadians(skyAngle * -360.0F))
                .rotateX((float) Math.toRadians(sunPathRotation));

        if (CeleritasVintage.options().advanced.useShadowCameraSnapping && Math.abs(intervalSize) != 0.0F) {
            float halfInterval = intervalSize * 0.5F;
            modelView.translate(
                    (float) camera.x % intervalSize - halfInterval,
                    (float) camera.y % intervalSize - halfInterval,
                    (float) camera.z % intervalSize - halfInterval);
        }

        return modelView;
    }

    public static Matrix4f createOrtho(float halfPlaneLength, float nearPlane, float farPlane) {
        if (CeleritasVintage.options().advanced.useModernShadowDepthRange
                && nearPlane == 0.05F
                && farPlane == 256.0F) {
            nearPlane = MODERN_DEFAULT_NEAR_PLANE;
            farPlane = MODERN_DEFAULT_FAR_PLANE;
        }
        return new Matrix4f(
                1.0F / halfPlaneLength, 0.0F, 0.0F, 0.0F,
                0.0F, 1.0F / halfPlaneLength, 0.0F, 0.0F,
                0.0F, 0.0F, 2.0F / (nearPlane - farPlane), 0.0F,
                0.0F, 0.0F, -(farPlane + nearPlane) / (farPlane - nearPlane), 1.0F);
    }

    private static Matrix4f createPerspective(float fov) {
        float near = 0.05F;
        float far = 256.0F;
        float scale = (float) (1.0 / Math.tan(Math.toRadians(fov) * 0.5));
        return new Matrix4f(
                scale, 0.0F, 0.0F, 0.0F,
                0.0F, scale, 0.0F, 0.0F,
                0.0F, 0.0F, (far + near) / (near - far), -1.0F,
                0.0F, 0.0F, 2.0F * far * near / (near - far), 0.0F);
    }

    @Override
    protected String getEntitiesDebugString() {
        return shouldRenderEntities || shouldRenderPlayer ? Integer.toString(renderedShadowEntities) : "disabled by pack";
    }

    @Override
    protected String getBlockEntitiesDebugString() {
        return shouldRenderBlockEntities || shouldRenderLightBlockEntities
                ? Integer.toString(renderedShadowBlockEntities)
                : "disabled by pack";
    }

    @Override
    protected void addBuffersDebugText(List<String> messages) {
    }

    @Override
    public void destroy() {
        this.targets.destroy();
    }
}
