package net.irisshaders.iris.shadows;

import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;
import static org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService.MINECRAFT_SHIM;

import java.util.List;

import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gui.option.IrisVideoSettings;
import net.irisshaders.iris.pipeline.CommonIrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shadows.frustum.CommonFrustumHolder;
import net.irisshaders.iris.shadows.frustum.fallback.NonCullingFrustum;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.minecraft.util.BlockRenderLayer;
import org.embeddedt.embeddium.compat.mc.MCCamera;
import org.embeddedt.embeddium.compat.mc.MCLevelRenderer;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

public class VintageShadowRenderer extends CommonShadowRenderer {
    private final CommonIrisRenderingPipeline pipeline;
    private final ShadowCompositeRenderer compositeRenderer;

    public VintageShadowRenderer(CommonIrisRenderingPipeline pipeline, ProgramSource shadow, PackDirectives directives,
            ShadowRenderTargets shadowRenderTargets, ShadowCompositeRenderer compositeRenderer,
            boolean separateHardwareSamplers) {
        super(shadow, directives, shadowRenderTargets, separateHardwareSamplers);
        this.pipeline = pipeline;
        this.compositeRenderer = compositeRenderer;
        configureSamplingSettings(directives.getShadowDirectives());
    }

    @Override
    protected void initFrustumHolders() {
        NonCullingFrustum frustum = new NonCullingFrustum();
        this.terrainFrustumHolder = new CommonFrustumHolder().setInfo(frustum, "normal render distance", "disabled");
        this.entityFrustumHolder = new CommonFrustumHolder().setInfo(frustum, "not rendered", "disabled");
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

        ACTIVE = true;
        try {
            RENDER_SYSTEM.glViewport(0, 0, this.resolution, this.resolution);
            IrisRenderSystem.setShadowProjection(PROJECTION);
            RENDER_SYSTEM.disableCullFace();

            RenderDevice.enterManagedCode();
            try {
                if (this.shouldRenderTerrain) {
                    renderer.drawChunkLayer(BlockRenderLayer.SOLID, camera.x, camera.y, camera.z);
                    renderer.drawChunkLayer(BlockRenderLayer.CUTOUT_MIPPED, camera.x, camera.y, camera.z);
                    renderer.drawChunkLayer(BlockRenderLayer.CUTOUT, camera.x, camera.y, camera.z);
                }

                this.targets.copyPreTranslucentDepth();

                if (this.shouldRenderTranslucent) {
                    renderer.drawChunkLayer(BlockRenderLayer.TRANSLUCENT, camera.x, camera.y, camera.z);
                }
            } finally {
                RenderDevice.exitManagedCode();
            }

            generateMipmaps();
            this.pipeline.removePhaseIfNeeded();
            this.compositeRenderer.renderAll();
            this.debugStringTerrain = "terrain-only compatibility path";
        } finally {
            RENDER_SYSTEM.enableCullFace();
            IrisRenderSystem.restorePlayerProjection();
            MINECRAFT_SHIM.bindMainFramebuffer();
            RENDER_SYSTEM.glViewport(0, 0, MINECRAFT_SHIM.getMainFramebufferWidth(), MINECRAFT_SHIM.getMainFramebufferHeight());
            ACTIVE = false;
        }
    }

    public static Matrix4f createModelView(float shadowAngle, float intervalSize, float sunPathRotation, Vector3d camera) {
        float skyAngle = shadowAngle < 0.25F ? shadowAngle + 0.75F : shadowAngle - 0.25F;
        Matrix4f matrix = new Matrix4f()
                .translate(0.0F, 0.0F, -100.0F)
                .rotateX((float) Math.toRadians(90.0F))
                .rotateZ((float) Math.toRadians(skyAngle * -360.0F))
                .rotateX((float) Math.toRadians(sunPathRotation));

        if (Math.abs(intervalSize) != 0.0F) {
            float halfInterval = intervalSize / 2.0F;
            matrix.translate((float) camera.x % intervalSize - halfInterval,
                    (float) camera.y % intervalSize - halfInterval,
                    (float) camera.z % intervalSize - halfInterval);
        }

        return matrix;
    }

    public static Matrix4f createOrtho(float halfPlaneLength, float nearPlane, float farPlane) {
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
        return "not implemented on 1.12";
    }

    @Override
    protected String getBlockEntitiesDebugString() {
        return "not implemented on 1.12";
    }

    @Override
    protected void addBuffersDebugText(List<String> messages) {
    }

    @Override
    public void destroy() {
        this.targets.destroy();
    }
}
