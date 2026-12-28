package net.irisshaders.iris.pipeline;

import com.google.common.primitives.Ints;
import com.google.common.collect.ImmutableSet;
import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.gl.blending.BlendModeStorage;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.blending.BufferBlendOverride;
import net.irisshaders.iris.gl.blending.VintageAlphaTestStorage;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.gl.IrisRenderSystem;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.gl.program.ProgramBuilder;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.irisshaders.iris.pipeline.foss_transform.TransformPatcherBridge;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.samplers.IrisSamplers;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.CloudSetting;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.shadows.ShadowCompositeRenderer;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.VintageShadowRenderer;
import net.irisshaders.iris.targets.RenderTarget;
import net.irisshaders.iris.targets.RenderTargetStateListener;
import net.irisshaders.iris.texture.pbr.PBRTextureHolder;
import net.irisshaders.iris.texture.pbr.PBRTextureManager;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.block.state.IBlockState;
import org.taumc.celeritas.impl.shaders.FbpPlacementRenderer;
import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.client.shader.Framebuffer;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.compat.mc.MCShaderInstance;
import org.embeddedt.embeddium.compat.mc.MCVertexFormat;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.interfaces.IRenderTargetExt;
import org.taumc.celeritas.CeleritasVintage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.lwjgl.opengl.ARBDirectStateAccess;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.taumc.celeritas.impl.shaders.FastBlockEntityShaderPatcher;
import org.taumc.celeritas.impl.shaders.LegacyEntityIdShaderPatcher;
import org.taumc.celeritas.impl.shaders.LegacyParticleOrder;

import java.io.IOException;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;
import static com.mitchej123.glsm.RenderSystemService.RENDER_SYSTEM;
import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;
import static org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService.MINECRAFT_SHIM;

public class VintageIrisRenderingPipeline extends CommonIrisRenderingPipeline {
    private static final ShaderKey[] NO_SHADER_KEYS = new ShaderKey[0];

    private static final class VintageStageProgram {
        private final Program program;
        private final GlFramebuffer framebufferBeforeTranslucent;
        private final GlFramebuffer framebufferAfterTranslucent;
        @Nullable
        private final BlendModeOverride blendOverride;
        private final List<BufferBlendOverride> bufferBlendOverrides;
        private final boolean alphaTestOff;
        private final boolean tessellated;

        private VintageStageProgram(Program program, GlFramebuffer framebufferBeforeTranslucent,
                GlFramebuffer framebufferAfterTranslucent, @Nullable BlendModeOverride blendOverride,
                List<BufferBlendOverride> bufferBlendOverrides, boolean alphaTestOff, boolean tessellated) {
            this.program = program;
            this.framebufferBeforeTranslucent = framebufferBeforeTranslucent;
            this.framebufferAfterTranslucent = framebufferAfterTranslucent;
            this.blendOverride = blendOverride;
            this.bufferBlendOverrides = bufferBlendOverrides;
            this.alphaTestOff = alphaTestOff;
            this.tessellated = tessellated;
        }
    }

    private static final class EntityProgram {
        final VintageStageProgram stage;
        final int colorLocation;
        int customUniformFrame = -1;

        EntityProgram(VintageStageProgram stage) {
            this.stage = stage;
            this.colorLocation = GL20.glGetUniformLocation(stage.program.getProgramId(), "entityColor");
        }
    }

    private final boolean hasDedicatedSkyProgram;
    @Nullable
    private VintageStageProgram vintageSkyBasicProgram;
    @Nullable
    private VintageStageProgram vintageSkyTexturedProgram;
    @Nullable
    private VintageStageProgram vintageCloudProgram;
    @Nullable
    private VintageStageProgram vintageWeatherProgram;
    @Nullable
    private VintageStageProgram vintageActiveSkyProgram;
    private boolean vintageSkyRenderingActive;
    @Nullable
    private VintageStageProgram vintageAlphaTestOwner;
    private boolean vintageSkyCompatibilityRenderingActive;
    private boolean vintageCloudRenderingActive;
    private boolean vintageWeatherRenderingActive;
    @Nullable
    private final VintageStageProgram vintageDamagedBlockProgram;
    @Nullable
    private WorldRenderingPhase vintageDamagedBlockParentPhase;
    private boolean vintageDamagedBlockOwnsAlpha;

    @Nullable
    private EntityProgram vintageOpaqueEntity;
    @Nullable
    private EntityProgram vintageTranslucentEntity;
    @Nullable
    private Program vintageEntityOutlineProgram;
    @Nullable
    private WorldRenderingPhase vintageEntityOutlineParentPhase;
    private int vintageEntityOutlinePreviousEntity;
    @Nullable
    private EntityProgram vintageActiveEntity;
    private boolean vintageEntityOverlaySet;
    @Nullable
    private GlFramebuffer vintageEntityFallbackFramebuffer;
    @Nullable
    private VintageStageProgram vintageEntityEyesProgram;
    private boolean vintageEntityEyesRenderingActive;
    private boolean vintageEntityEyesAlphaLocked;
    private int vintageEntityLayerDepth;
    private int vintageEntityLayerEyesOwnerDepth;
    private boolean vintageEntityLayerFullbright;
    private boolean vintageEntityLayerBlendObserved;
    private boolean vintageEntityLayerStateChanging;

    @Nullable
    private Program vintageLightningProgram;
    @Nullable
    private GlFramebuffer vintageLightningFramebuffer;
    @Nullable
    private BlendModeOverride vintageLightningBlendOverride;
    private List<BufferBlendOverride> vintageLightningBufferBlendOverrides = Collections.emptyList();
    private boolean vintageLightningRenderingActive;
    private boolean vintageLightningHadEntityParent;

    @Nullable
    private Program vintageEntityCompatProgram;
    @Nullable
    private GlFramebuffer vintageEntityCompatFramebuffer;
    @Nullable
    private BlendModeOverride vintageEntityCompatBlendOverride;
    private List<BufferBlendOverride> vintageEntityCompatBufferBlendOverrides = Collections.emptyList();
    private boolean vintageEntityCompatRenderingActive;
    private boolean vintageEntityCompatBridgeLogged;
    private boolean vintageEntityShaderBridgeLogged;

    @Nullable
    private Program vintageShadowEntityProgram;
    @Nullable
    private GlFramebuffer vintageShadowEntityFramebuffer;
    @Nullable
    private BlendModeOverride vintageShadowEntityBlendOverride;
    private List<BufferBlendOverride> vintageShadowEntityBufferBlendOverrides = Collections.emptyList();
    private boolean vintageShadowEntityRenderingActive;
    private boolean vintageShadowEntityBridgeLogged;
    private int vintageShadowEntityCustomUniformFrame = -1;
    private int vintageShadowBlockEntityCustomUniformFrame = -1;

    @Nullable
    private Program vintageShadowLightningProgram;
    @Nullable
    private GlFramebuffer vintageShadowLightningFramebuffer;
    @Nullable
    private BlendModeOverride vintageShadowLightningBlendOverride;
    private List<BufferBlendOverride> vintageShadowLightningBufferBlendOverrides = Collections.emptyList();
    private boolean vintageShadowLightningRenderingActive;
    private boolean vintageShadowLightningHadEntityParent;

    @Nullable
    private Program vintageShadowBlockProgram;
    @Nullable
    private GlFramebuffer vintageShadowBlockFramebuffer;
    @Nullable
    private BlendModeOverride vintageShadowBlockBlendOverride;
    private List<BufferBlendOverride> vintageShadowBlockBufferBlendOverrides = Collections.emptyList();
    private boolean vintageShadowBlockRenderingActive;
    private boolean vintageShadowBlockBridgeLogged;

    @Nullable
    private Program vintageBlockEntityCompatProgram;
    @Nullable
    private GlFramebuffer vintageBlockEntityCompatFramebufferBeforeTranslucent;
    @Nullable
    private GlFramebuffer vintageBlockEntityCompatFramebufferAfterTranslucent;
    @Nullable
    private BlendModeOverride vintageBlockEntityCompatBlendOverride;
    private List<BufferBlendOverride> vintageBlockEntityCompatBufferBlendOverrides = Collections.emptyList();
    private boolean vintageBlockEntityCompatRenderingActive;

    @Nullable
    private VintageStageProgram vintageSourceBlockEntityProgram;
    @Nullable
    private VintageStageProgram vintageTranslucentBlockEntityProgram;
    private final Deque<VintageStageProgram> vintageSourceBlockEntityPrograms = new ArrayDeque<>();
    private boolean vintageSourceBlockEntityRestoreAlpha;
    @Nullable private VintageStageProgram vintageLateItemProgram;
    private boolean vintageWorldLastRendering;
    @Nullable private VintageStageProgram vintageActiveItemProgram;

    @Nullable private VintageStageProgram vintageFastBlockEntityProgram;
    @Nullable private VintageStageProgram vintageFastTranslucentBlockEntityProgram;
    @Nullable private VintageStageProgram vintageActiveFastBlockEntityProgram;
    @Nullable private Program vintageFastShadowBlockProgram;
    @Nullable private GlFramebuffer vintageFastShadowBlockFramebuffer;
    @Nullable private BlendModeOverride vintageFastShadowBlockBlendOverride;
    private List<BufferBlendOverride> vintageFastShadowBlockBufferBlendOverrides = Collections.emptyList();
    private int vintageFastBlockEntityIdBuffer;
    private boolean vintageFastBlockEntityRendering;
    private boolean vintageFastBlockEntityShadow;
    private boolean vintageFastBlockEntityAlphaLocked;

    @Nullable
    private VintageStageProgram vintageBeaconBeamProgram;

    @Nullable
    private VintageStageProgram vintageItemGlintProgram;

    @Nullable
    private VintageStageProgram vintageEndPortalProgram;
    private boolean vintageEndPortalRenderingActive;

    private final ParticleRenderingSettings vintageParticleOrder;
    @Nullable
    private Program vintageParticleCompatProgram;
    private VintageStageProgram vintageTranslucentParticleProgram;
    @Nullable
    private VintageStageProgram vintageOpaqueParticleProgram;
    private VintageStageProgram vintageActiveParticleProgram;
    private VintageStageProgram vintageFbpPlacementProgram;
    private int vintageFbpOpaqueFrame = -1;
    private VintageStageProgram vintageFbpTranslucentPlacementProgram;
    private VintageStageProgram vintageFbpShadowPlacementProgram;
    private boolean vintageParticleBatchBridgeLogged;
    @Nullable
    private GlFramebuffer vintageParticleCompatFramebufferBeforeTranslucent;
    @Nullable
    private GlFramebuffer vintageParticleCompatFramebufferAfterTranslucent;
    @Nullable
    private BlendModeOverride vintageParticleCompatBlendOverride;
    private List<BufferBlendOverride> vintageParticleCompatBufferBlendOverrides = Collections.emptyList();
    private boolean vintageParticleCompatRenderingActive;

    private boolean vintageCrystalBeamRenderingActive;
    private boolean vintageCrystalBeamHadEntityParent;
    private boolean vintageCrystalBeamShadowPass;

    @Nullable
    private VintageStageProgram vintageHandSolidProgram;
    @Nullable
    private VintageStageProgram vintageHandTranslucentProgram;
    @Nullable
    private VintageStageProgram vintageActiveHandProgram;

    @Nullable
    private Program vintageHandCompatProgram;
    @Nullable
    private GlFramebuffer vintageHandCompatFramebufferBeforeTranslucent;
    @Nullable
    private GlFramebuffer vintageHandCompatFramebufferAfterTranslucent;
    @Nullable
    private BlendModeOverride vintageHandCompatBlendOverride;
    private List<BufferBlendOverride> vintageHandCompatBufferBlendOverrides = Collections.emptyList();
    private boolean vintageHandCompatRenderingActive;
    private boolean vintageHandCompatBridgeLogged;

    @Nullable
    private Program vintageLineProgram;
    @Nullable
    private GlFramebuffer vintageLineFramebufferBeforeTranslucent;
    @Nullable
    private GlFramebuffer vintageLineFramebufferAfterTranslucent;
    @Nullable
    private BlendModeOverride vintageLineBlendOverride;
    private List<BufferBlendOverride> vintageLineBufferBlendOverrides = Collections.emptyList();
    private boolean vintageLineRenderingActive;
    private boolean vintageExpandedSelectionLines;

    public VintageIrisRenderingPipeline(ProgramSet programSet) {
        super(programSet);
        PBRTextureHolder defaultPbrTextures = PBRTextureManager.INSTANCE.getHolder(0);
        this.currentNormalTexture = defaultPbrTextures.normalTexture().getId();
        this.currentSpecularTexture = defaultPbrTextures.specularTexture().getId();
        this.vintageSkyBasicProgram = this.celeritas$createVintageStageProgram(ProgramId.SkyBasic, FogMode.PER_VERTEX, false, false);
        this.hasDedicatedSkyProgram = this.vintageSkyBasicProgram != null && programSet.getGbuffersSkyBasic().isPresent();
        this.vintageSkyTexturedProgram = this.celeritas$createVintageStageProgram(ProgramId.SkyTextured, FogMode.OFF, true, false);
        this.vintageCloudProgram = this.celeritas$createVintageStageProgram(ProgramId.Clouds, FogMode.PER_VERTEX, true, false);
        if (this.dhCloudSetting == CloudSetting.DEFAULT && this.vintageCloudProgram != null
                && this.resolver.has(ProgramId.Clouds) && !this.resolver.has(ProgramId.DhGeneric)) {
            this.dhCloudSetting = CloudSetting.OFF;
        }
        this.vintageWeatherProgram = this.celeritas$createVintageStageProgram(ProgramId.Weather, FogMode.PER_VERTEX, true, true);
        this.vintageDamagedBlockProgram = programSet.getGbuffersDamagedBlock().isPresent()
                ? this.celeritas$createVintageStageProgram(ProgramId.DamagedBlock, FogMode.OFF, true, false,
                        AlphaTests.ONE_TENTH_ALPHA) : null;
        this.vintageOpaqueEntity = this.createVintageEntityProgram(ProgramId.Entities);
        if (programSet.getGbuffersEntitiesTrans().isPresent()) {
            this.vintageTranslucentEntity = this.createVintageEntityProgram(ProgramId.EntitiesTrans);
        }
        programSet.getGbuffersEntitiesGlowing().ifPresent(this::createVintageEntityOutlineProgram);
        this.vintageEntityEyesProgram = this.celeritas$createVintageStageProgram(
                ProgramId.SpiderEyes, FogMode.PER_VERTEX, true, false, AlphaTests.NON_ZERO_ALPHA);
        this.createVintageLightningProgram(ProgramId.Lightning);
        this.createVintageEntityCompatibilityProgram();
        this.createVintageBlockEntityCompatibilityProgram();
        this.vintageSourceBlockEntityProgram = this.celeritas$createVintageStageProgram(
                ProgramId.Block, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        this.vintageTranslucentBlockEntityProgram = this.celeritas$createVintageStageProgram(
                ProgramId.BlockTrans, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        this.vintageFastBlockEntityProgram = this.celeritas$createVintageStageProgram(
                ProgramId.Block, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA, true);
        this.vintageFastTranslucentBlockEntityProgram = this.celeritas$createVintageStageProgram(
                ProgramId.BlockTrans, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA, true);
        this.vintageBeaconBeamProgram = this.celeritas$createVintageStageProgram(
                ProgramId.BeaconBeam, FogMode.PER_FRAGMENT, true, false, AlphaTests.OFF);
        this.vintageItemGlintProgram = this.celeritas$createVintageStageProgram(
                ProgramId.ArmorGlint, FogMode.PER_VERTEX, true, true, AlphaTests.NON_ZERO_ALPHA);
        this.vintageLateItemProgram = this.celeritas$createVintageStageProgram(
                ProgramId.Entities, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        this.vintageEndPortalProgram = this.celeritas$createVintageStageProgram(
                ProgramId.Block, FogMode.PER_VERTEX, true, true);
        this.createVintageShadowProgram(ProgramId.ShadowEntities);
        this.createVintageLightningProgram(ProgramId.ShadowLightning);
        this.createVintageShadowProgram(ProgramId.ShadowBlock);
        this.createVintageShadowProgram(ProgramId.ShadowBlock, true);
        this.createVintageParticleCompatibilityProgram();
        this.vintageFbpPlacementProgram = this.celeritas$createVintageStageProgram(
                ProgramId.Block, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA, false, true);
        this.vintageFbpTranslucentPlacementProgram = this.celeritas$createVintageStageProgram(
                ProgramId.BlockTrans, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA, false, true);
        if (this.shadowRenderTargets != null) {
            this.vintageFbpShadowPlacementProgram = this.celeritas$createVintageStageProgram(
                    ProgramId.ShadowBlock, FogMode.OFF, true, true, AlphaTests.ONE_TENTH_ALPHA, false, true);
        }
        this.vintageTranslucentParticleProgram = this.celeritas$createVintageStageProgram(
                ProgramId.ParticlesTrans, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        ProgramSource particleSource = this.resolver.resolve(ProgramId.Particles).orElse(null);
        ProgramSource terrainSource = this.resolver.resolve(ProgramId.Terrain).orElse(null);
        boolean hasDeferred = java.util.Arrays.stream(programSet.getDeferred())
                .anyMatch(source -> source != null && source.isValid());
        this.vintageParticleOrder = LegacyParticleOrder.resolve(
                this.packDirectives.getParticleRenderingSettings().orElse(null), hasDeferred,
                this.resolver.has(ProgramId.ParticlesTrans),
                particleSource == null ? null : particleSource.getDirectives().getDrawBuffers(),
                terrainSource == null ? null : terrainSource.getDirectives().getDrawBuffers());
        if (this.vintageParticleOrder != ParticleRenderingSettings.AFTER) {
            this.vintageOpaqueParticleProgram = this.celeritas$createVintageStageProgram(
                    ProgramId.Particles, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        }
        if (CeleritasVintage.options().advanced.useShaderHandDepth) {
            this.vintageHandSolidProgram = this.celeritas$createVintageStageProgram(
                    ProgramId.Hand, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
            this.vintageHandTranslucentProgram = this.celeritas$createVintageStageProgram(
                    ProgramId.HandWater, FogMode.PER_VERTEX, true, true, AlphaTests.ONE_TENTH_ALPHA);
        }
        if (!this.usesSplitHandRendering()) {
            this.celeritas$deleteVintageStage(this.vintageHandSolidProgram);
            this.celeritas$deleteVintageStage(this.vintageHandTranslucentProgram);
            this.vintageHandSolidProgram = null;
            this.vintageHandTranslucentProgram = null;
            this.createVintageHandCompatibilityProgram();
        }
        this.createVintageLineProgram();
        this.vintageEntityFallbackFramebuffer = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, new int[] {0});
    }

    @Override
    public void onSetShaderTexture(int id) {
        if (CeleritasVintage.options().advanced.enablePbrTerrainTextures) {
            super.onSetShaderTexture(id);
            return;
        }

        PBRTextureHolder defaultPbrTextures = PBRTextureManager.INSTANCE.getHolder(0);
        if (this.currentPbrTextureHolder == defaultPbrTextures) {
            return;
        }

        this.currentPbrTextureHolder = defaultPbrTextures;
        this.currentNormalTexture = defaultPbrTextures.normalTexture().getId();
        this.currentSpecularTexture = defaultPbrTextures.specularTexture().getId();
        PBRTextureManager.notifyPBRTexturesChanged();
    }

    @Nullable
    private static String celeritas$normalizeVintageShaderSource(@Nullable String source, ShaderType shaderType) {
        return TransformPatcherBridge.normalizeLegacyShaderSource(source, shaderType,
                CeleritasVintage.options().advanced.useShaderTextureSamplerRename);
    }

    @Nullable
    private VintageStageProgram celeritas$createVintageStageProgram(ProgramId programId, FogMode fogMode,
            boolean hasTexture, boolean hasLightmap) {
        return this.celeritas$createVintageStageProgram(programId, fogMode, hasTexture, hasLightmap, AlphaTest.ALWAYS);
    }

    @Nullable
    private VintageStageProgram celeritas$createVintageStageProgram(ProgramId programId, FogMode fogMode,
            boolean hasTexture, boolean hasLightmap, @Nullable AlphaTest fallbackAlpha) {
        return this.celeritas$createVintageStageProgram(programId, fogMode, hasTexture, hasLightmap, fallbackAlpha, false);
    }

    @Nullable
    private VintageStageProgram celeritas$createVintageStageProgram(ProgramId programId, FogMode fogMode,
            boolean hasTexture, boolean hasLightmap, @Nullable AlphaTest fallbackAlpha, boolean fastBlockEntities) {
        return this.celeritas$createVintageStageProgram(programId, fogMode, hasTexture, hasLightmap, fallbackAlpha, fastBlockEntities, false);
    }

    @Nullable
    private VintageStageProgram celeritas$createVintageStageProgram(ProgramId programId, FogMode fogMode,
            boolean hasTexture, boolean hasLightmap, @Nullable AlphaTest fallbackAlpha, boolean fastBlockEntities, boolean placement) {
        ProgramSource source = this.resolver.resolve(programId).orElse(null);
        if (source == null || !source.isValid()) {
            return null;
        }

        Program program = null;
        try {
            AlphaTest alphaTest = source.getDirectives().getAlphaTestOverride().orElse(fallbackAlpha);
            String fragmentSource = this.celeritas$stageSource(programId, source, ShaderType.FRAGMENT);
            if (fallbackAlpha != null) {
                fragmentSource = TransformPatcherBridge.patchAlphaTest(fragmentSource, alphaTest);
            }
            String vertexSource = this.celeritas$stageSource(programId, source, ShaderType.VERTEX);
            String geometrySource = this.celeritas$stageSource(programId, source, ShaderType.GEOMETRY);
            if (CeleritasVintage.options().advanced.useShaderEntityIdCompatibility
                    && (programId == ProgramId.Block || programId == ProgramId.BlockTrans || programId == ProgramId.ShadowBlock)) {
                vertexSource = LegacyEntityIdShaderPatcher.patch(vertexSource);
                fragmentSource = LegacyEntityIdShaderPatcher.patch(fragmentSource);
                geometrySource = LegacyEntityIdShaderPatcher.patch(geometrySource);
            }
            if (fastBlockEntities) {
                vertexSource = FastBlockEntityShaderPatcher.patch(vertexSource,
                        FastBlockEntityShaderPatcher.Stage.VERTEX, geometrySource != null);
                fragmentSource = FastBlockEntityShaderPatcher.patch(fragmentSource,
                        FastBlockEntityShaderPatcher.Stage.FRAGMENT, geometrySource != null);
                geometrySource = FastBlockEntityShaderPatcher.patch(geometrySource,
                        FastBlockEntityShaderPatcher.Stage.GEOMETRY, true);
            }
            if (programId == ProgramId.ShadowBlock) {
                var stages = TransformPatcherBridge.patchLegacyShadowProgram(vertexSource, geometrySource, fragmentSource);
                vertexSource = stages.get(ShaderType.VERTEX);
                geometrySource = stages.get(ShaderType.GEOMETRY);
                fragmentSource = stages.get(ShaderType.FRAGMENT);
            }
            boolean hand = (programId == ProgramId.Hand || programId == ProgramId.HandWater)
                    && IrisRenderSystem.supportsTesselation();
            String controlSource = hand ? this.celeritas$fixedFunctionSource(source, ShaderType.TESS_CTRL) : null;
            String evaluationSource = hand ? this.celeritas$fixedFunctionSource(source, ShaderType.TESS_EVALUATE) : null;
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + (placement ? "_celeritas_fbp_placement" : fastBlockEntities ? "_celeritas_fast_block" : ""),
                    vertexSource,
                    controlSource,
                    evaluationSource,
                    geometrySource,
                    fragmentSource,
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            CommonUniforms.addCommonUniforms(builder, this.pack.getIdMap(), this.packDirectives, this.updateNotifier, fogMode, alphaTest);
            this.customUniforms.assignTo(builder);
            this.addGbufferOrShadowSamplers(builder, builder,
                    () -> programId == ProgramId.ShadowBlock ? ImmutableSet.of()
                            : this.isBeforeTranslucent ? this.flippedAfterPrepare : this.flippedAfterTranslucent,
                    programId == ProgramId.ShadowBlock, hasTexture, hasLightmap, false);

            program = builder.build();
            this.customUniforms.mapholderToPass(builder, program);
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            return new VintageStageProgram(
                    program,
                    programId == ProgramId.ShadowBlock ? this.shadowRenderTargets.createShadowFramebuffer(ImmutableSet.of(), drawBuffers)
                            : this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers),
                    programId == ProgramId.ShadowBlock ? this.shadowRenderTargets.createShadowFramebuffer(ImmutableSet.of(), drawBuffers)
                            : this.renderTargets.createGbufferFramebuffer(this.flippedAfterTranslucent, drawBuffers),
                    source.getDirectives().getBlendModeOverride().orElse(programId.getBlendModeOverride()),
                    this.celeritas$createBufferBlendOverrides(source),
                    AlphaTest.ALWAYS.equals(alphaTest),
                    evaluationSource != null);
        } catch (RuntimeException e) {
            if (program != null) {
                program.delete();
            }
            IRIS_LOGGER.warn("Failed to create the 1.12 " + source.getName() + " shader bridge.", e);
            return null;
        }
    }

    @Override
    protected void updateMCFBInfo() {
        Framebuffer main = Minecraft.getMinecraft().getFramebuffer();
        IRenderTargetExt ext = (IRenderTargetExt) main;

        this.mainFBWidth = main.framebufferWidth;
        this.mainFBHeight = main.framebufferHeight;
        this.mainFBDepthTextureId = ext.getIris$depthTextureId();
        this.mainFBDepthBufferVersion = ext.iris$getDepthBufferVersion();
    }

    @Override
    protected void renderHorizon() {
    }

    @Override
    protected boolean checkShadowUsesImages() {
        return false;
    }

    @Override
    public void addDebugText(List<String> messages) {
        messages.add("[Iris] 1.12 shader pipeline: composite/final MVP");
        messages.add("[Iris] Terrain shader overrides: Voxtavium chunk renderer bridge enabled");
        if (this.shadowRenderer == null) {
            messages.add("[Iris] Shadow Maps: not used by shader pack or not implemented on 1.12 yet");
        }
    }

    @Override
    protected void destroyHorizonRenderer() {
        // No horizon renderer is allocated in the MVP pipeline.
    }

    @Override
    protected @Nullable CommonShadowRenderer createShadowRenderer(CommonIrisRenderingPipeline pipeline, ProgramSource programSource,
            PackDirectives packDirectives, ShadowRenderTargets shadowRenderTargets, ShadowCompositeRenderer shadowCompositeRenderer,
            CustomUniforms customUniforms, boolean separateHardwareSamplers) {
        return new VintageShadowRenderer(pipeline, programSource, packDirectives, shadowRenderTargets,
                shadowCompositeRenderer, separateHardwareSamplers);
    }

    @Nullable
    private EntityProgram createVintageEntityProgram(ProgramId id) {
        VintageStageProgram stage = this.celeritas$createVintageStageProgram(id, FogMode.PER_VERTEX, true, true,
                CeleritasVintage.options().advanced.useSourceShaderAlphaTest ? AlphaTests.ONE_TENTH_ALPHA : null);
        return stage == null ? null : new EntityProgram(stage);
    }

    private void createVintageLightningProgram(ProgramId programId) {
        boolean shadow = programId == ProgramId.ShadowLightning;
        if (shadow && this.shadowRenderTargets == null) {
            return;
        }

        ProgramSource source = this.resolver.resolve(programId).orElse(null);
        if (source == null || !source.isValid()) {
            return;
        }

        Program program = null;
        try {
            String vertexSource = this.celeritas$stageSource(programId, source, ShaderType.VERTEX);
            String geometrySource = this.celeritas$stageSource(programId, source, ShaderType.GEOMETRY);
            String fragmentSource = this.celeritas$stageSource(programId, source, ShaderType.FRAGMENT);
            if (shadow) {
                var stages = TransformPatcherBridge.patchLegacyShadowProgram(vertexSource, geometrySource, fragmentSource);
                vertexSource = stages.get(ShaderType.VERTEX);
                geometrySource = stages.get(ShaderType.GEOMETRY);
                fragmentSource = stages.get(ShaderType.FRAGMENT);
            }
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_" + programId.getSourceName(),
                    vertexSource,
                    geometrySource,
                    fragmentSource,
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            CommonUniforms.addCommonUniforms(builder, this.pack.getIdMap(), this.packDirectives, this.updateNotifier,
                    shadow ? FogMode.OFF : FogMode.PER_VERTEX);
            this.customUniforms.assignTo(builder);
            if (shadow) {
                this.addGbufferOrShadowSamplers(builder, builder, ImmutableSet::of, true, false, false, false);
            } else {
                this.addGbufferOrShadowSamplers(builder, builder, () -> this.flippedAfterPrepare,
                        false, false, false, false);
            }

            program = builder.build();
            this.customUniforms.mapholderToPass(builder, program);
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            BlendModeOverride blendOverride = source.getDirectives().getBlendModeOverride()
                    .orElse(programId.getBlendModeOverride());
            List<BufferBlendOverride> bufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);

            if (shadow) {
                GlFramebuffer framebuffer = this.shadowRenderTargets.createShadowFramebuffer(
                        ImmutableSet.of(), drawBuffers);
                this.vintageShadowLightningProgram = program;
                this.vintageShadowLightningFramebuffer = framebuffer;
                this.vintageShadowLightningBlendOverride = blendOverride;
                this.vintageShadowLightningBufferBlendOverrides = bufferBlendOverrides;
            } else {
                GlFramebuffer framebuffer = this.renderTargets.createGbufferFramebuffer(
                        this.flippedAfterPrepare, drawBuffers);
                this.vintageLightningProgram = program;
                this.vintageLightningFramebuffer = framebuffer;
                this.vintageLightningBlendOverride = blendOverride;
                this.vintageLightningBufferBlendOverrides = bufferBlendOverrides;
            }
        } catch (RuntimeException e) {
            if (program != null) {
                program.delete();
            }
            IRIS_LOGGER.warn("Failed to create the 1.12 " + programId.getSourceName() + " shader bridge.", e);
        }
    }

    private void createVintageEntityCompatibilityProgram() {
        ProgramSource source = this.resolver.resolve(ProgramId.Entities).orElse(null);
        if (source == null || !source.isValid()) {
            return;
        }

        try {
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            boolean solasStyleEntityLayout = this.celeritas$isColorAndAuxBufferLayout(drawBuffers);
            // If the pack entity program cannot be used, keep the fallback restrained for
            // Solas-style color+aux layouts so the generic bridge does not over-brighten mobs.
            boolean useDirectEntityLightmapColor = solasStyleEntityLayout;
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_legacy_compat",
                    this.celeritas$getLegacyCompatibilityVertexSource(),
                    null,
                    this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, true, true, useDirectEntityLightmapColor, true, true, false, solasStyleEntityLayout),
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            builder.addExternalSampler(IrisSamplers.ALBEDO_TEXTURE_UNIT, "tex", "texture", "gtexture");
            builder.addExternalSampler(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, "lightmap");
            this.celeritas$addLegacyCompatibilityUniforms(builder);

            this.vintageEntityCompatProgram = builder.build();
            this.vintageEntityCompatFramebuffer = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers);
            this.vintageEntityCompatBlendOverride = source.getDirectives().getBlendModeOverride().orElse(ProgramId.Entities.getBlendModeOverride());
            this.vintageEntityCompatBufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);
        } catch (RuntimeException e) {
            if (this.vintageEntityCompatProgram != null) {
                this.vintageEntityCompatProgram.delete();
            }

            this.vintageEntityCompatProgram = null;
            this.vintageEntityCompatFramebuffer = null;
            this.vintageEntityCompatBlendOverride = null;
            this.vintageEntityCompatBufferBlendOverrides = Collections.emptyList();
            IRIS_LOGGER.warn("Failed to create the 1.12 legacy entity compatibility shader. Trying the shader pack entity program instead.", e);
        }
    }

    private void createVintageBlockEntityCompatibilityProgram() {
        ProgramSource source = this.resolver.resolve(ProgramId.Block).orElse(null);
        if (source == null || !source.isValid()) {
            return;
        }

        try {
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            boolean solasStyleBlockLayout = this.celeritas$isColorAndAuxBufferLayout(drawBuffers);
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_block_entity_compat",
                    this.celeritas$getLegacyCompatibilityVertexSource(),
                    null,
                    this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, false, false, !solasStyleBlockLayout, false, false, false, solasStyleBlockLayout),
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            builder.addExternalSampler(IrisSamplers.ALBEDO_TEXTURE_UNIT, "tex", "texture", "gtexture");
            builder.addExternalSampler(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, "lightmap");
            this.celeritas$addLegacyCompatibilityUniforms(builder);

            this.vintageBlockEntityCompatProgram = builder.build();
            this.vintageBlockEntityCompatFramebufferBeforeTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers);
            this.vintageBlockEntityCompatFramebufferAfterTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterTranslucent, drawBuffers);
            this.vintageBlockEntityCompatBlendOverride = source.getDirectives().getBlendModeOverride().orElse(ProgramId.Block.getBlendModeOverride());
            this.vintageBlockEntityCompatBufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);
        } catch (RuntimeException e) {
            if (this.vintageBlockEntityCompatProgram != null) {
                this.vintageBlockEntityCompatProgram.delete();
            }

            this.vintageBlockEntityCompatProgram = null;
            this.vintageBlockEntityCompatFramebufferBeforeTranslucent = null;
            this.vintageBlockEntityCompatFramebufferAfterTranslucent = null;
            this.vintageBlockEntityCompatBlendOverride = null;
            this.vintageBlockEntityCompatBufferBlendOverrides = Collections.emptyList();
            IRIS_LOGGER.warn("Failed to create the 1.12 legacy block entity compatibility shader. Block entities will use vanilla rendering for this shader pack.", e);
        }
    }

    private void createVintageShadowProgram(ProgramId programId) {
        this.createVintageShadowProgram(programId, false);
    }

    private void createVintageShadowProgram(ProgramId programId, boolean fastBlockEntities) {
        if (this.shadowRenderTargets == null) {
            return;
        }

        ProgramSource source = this.resolver.resolve(programId).orElse(null);
        if (source == null || !source.isValid()) {
            return;
        }

        Program program = null;
        try {
            String vertexSource = this.celeritas$stageSource(programId, source, ShaderType.VERTEX);
            String geometrySource = this.celeritas$stageSource(programId, source, ShaderType.GEOMETRY);
            String fragmentSource = this.celeritas$stageSource(programId, source, ShaderType.FRAGMENT);
            if (fastBlockEntities) {
                vertexSource = FastBlockEntityShaderPatcher.patch(vertexSource,
                        FastBlockEntityShaderPatcher.Stage.VERTEX, geometrySource != null);
                fragmentSource = FastBlockEntityShaderPatcher.patch(fragmentSource,
                        FastBlockEntityShaderPatcher.Stage.FRAGMENT, geometrySource != null);
                geometrySource = FastBlockEntityShaderPatcher.patch(geometrySource,
                        FastBlockEntityShaderPatcher.Stage.GEOMETRY, true);
            }
            var stages = TransformPatcherBridge.patchLegacyShadowProgram(vertexSource, geometrySource, fragmentSource);
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_" + programId.getSourceName() + (fastBlockEntities ? "_fast" : ""),
                    stages.get(ShaderType.VERTEX), stages.get(ShaderType.GEOMETRY), stages.get(ShaderType.FRAGMENT),
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            CommonUniforms.addCommonUniforms(builder, this.pack.getIdMap(), this.packDirectives, this.updateNotifier, FogMode.OFF);
            this.customUniforms.assignTo(builder);
            this.addGbufferOrShadowSamplers(builder, builder, ImmutableSet::of, true, true, true, false);

            program = builder.build();
            this.customUniforms.mapholderToPass(builder, program);
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            GlFramebuffer framebuffer = this.shadowRenderTargets.createShadowFramebuffer(ImmutableSet.of(), drawBuffers);
            BlendModeOverride blendOverride = source.getDirectives().getBlendModeOverride().orElse(programId.getBlendModeOverride());
            List<BufferBlendOverride> bufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);

            if (fastBlockEntities) {
                this.vintageFastShadowBlockProgram = program;
                this.vintageFastShadowBlockFramebuffer = framebuffer;
                this.vintageFastShadowBlockBlendOverride = blendOverride;
                this.vintageFastShadowBlockBufferBlendOverrides = bufferBlendOverrides;
            } else if (programId == ProgramId.ShadowEntities) {
                this.vintageShadowEntityProgram = program;
                this.vintageShadowEntityFramebuffer = framebuffer;
                this.vintageShadowEntityBlendOverride = blendOverride;
                this.vintageShadowEntityBufferBlendOverrides = bufferBlendOverrides;
            } else {
                this.vintageShadowBlockProgram = program;
                this.vintageShadowBlockFramebuffer = framebuffer;
                this.vintageShadowBlockBlendOverride = blendOverride;
                this.vintageShadowBlockBufferBlendOverrides = bufferBlendOverrides;
            }
        } catch (RuntimeException e) {
            if (program != null) {
                program.delete();
            }
            IRIS_LOGGER.warn("Failed to create the 1.12 " + programId.getSourceName() + " shadow bridge.", e);
        }
    }

    private void createVintageParticleCompatibilityProgram() {
        ProgramSource source = this.resolver.resolve(ProgramId.Particles).orElse(null);
        if (source == null || !source.isValid()) {
            return;
        }

        try {
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_particle_compat",
                    this.celeritas$getLegacyCompatibilityVertexSource(),
                    null,
                    this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, false, false, false, false, false),
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            builder.addExternalSampler(IrisSamplers.ALBEDO_TEXTURE_UNIT, "tex", "texture", "gtexture");
            builder.addExternalSampler(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, "lightmap");
            this.celeritas$addLegacyCompatibilityUniforms(builder);

            this.vintageParticleCompatProgram = builder.build();
            this.vintageParticleCompatFramebufferBeforeTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers);
            this.vintageParticleCompatFramebufferAfterTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterTranslucent, drawBuffers);
            this.vintageParticleCompatBlendOverride = source.getDirectives().getBlendModeOverride().orElse(ProgramId.Particles.getBlendModeOverride());
            this.vintageParticleCompatBufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);
        } catch (RuntimeException e) {
            if (this.vintageParticleCompatProgram != null) {
                this.vintageParticleCompatProgram.delete();
            }

            this.vintageParticleCompatProgram = null;
            this.vintageParticleCompatFramebufferBeforeTranslucent = null;
            this.vintageParticleCompatFramebufferAfterTranslucent = null;
            this.vintageParticleCompatBlendOverride = null;
            this.vintageParticleCompatBufferBlendOverrides = Collections.emptyList();
            IRIS_LOGGER.warn("Failed to create the 1.12 legacy particle compatibility shader. Particles will use vanilla rendering for this shader pack.", e);
        }
    }

    private void createVintageHandCompatibilityProgram() {
        ProgramSource source = this.resolver.resolve(ProgramId.HandWater).orElse(null);
        boolean usingHandWaterSource = this.resolver.has(ProgramId.HandWater);

        if (source == null || !source.isValid()) {
            return;
        }

        try {
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            if (usingHandWaterSource) {
                ProgramSource waterSource = this.resolver.resolve(ProgramId.Water).orElse(null);
                drawBuffers = this.celeritas$mergeDrawBuffers(drawBuffers, waterSource);
            }
            ProgramBuilder builder = ProgramBuilder.begin(
                    source.getName() + "_celeritas_hand_compat",
                    this.celeritas$getLegacyCompatibilityVertexSource(),
                    null,
                    this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, true, false, false, false, false),
                    IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);

            builder.addExternalSampler(IrisSamplers.ALBEDO_TEXTURE_UNIT, "tex", "texture", "gtexture");
            builder.addExternalSampler(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, "lightmap");
            this.celeritas$addLegacyCompatibilityUniforms(builder);

            this.vintageHandCompatProgram = builder.build();
            this.vintageHandCompatFramebufferBeforeTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers);
            this.vintageHandCompatFramebufferAfterTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterTranslucent, drawBuffers);
            this.vintageHandCompatBlendOverride = source.getDirectives().getBlendModeOverride().orElse(ProgramId.HandWater.getBlendModeOverride());
            this.vintageHandCompatBufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);
        } catch (RuntimeException e) {
            if (this.vintageHandCompatProgram != null) {
                this.vintageHandCompatProgram.delete();
            }

            this.vintageHandCompatProgram = null;
            this.vintageHandCompatFramebufferBeforeTranslucent = null;
            this.vintageHandCompatFramebufferAfterTranslucent = null;
            this.vintageHandCompatBlendOverride = null;
            this.vintageHandCompatBufferBlendOverrides = Collections.emptyList();
            IRIS_LOGGER.warn("Failed to create the 1.12 legacy hand compatibility shader. First-person held items will use vanilla rendering for this shader pack.", e);
        }
    }

    private void createVintageLineProgram() {
        if (this.resolver.has(ProgramId.Line) && this.createVintageLineProgram(ProgramId.Line)) return;
        this.createVintageLineProgram(ProgramId.Basic);
    }

    private boolean createVintageLineProgram(ProgramId id) {
        ProgramSource source = this.resolver.resolveNullable(id);
        if (source == null || !source.isValid()) {
            return false;
        }

        try {
            int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
            String vertex = this.celeritas$fixedFunctionSource(source, ShaderType.VERTEX);
            this.vintageLineProgram = this.celeritas$buildFixedFunctionProgram(source,
                    source.getName() + "_celeritas_line", vertex, this.celeritas$fixedFunctionSource(source, ShaderType.FRAGMENT));
            this.vintageLineFramebufferBeforeTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterPrepare, drawBuffers);
            this.vintageLineFramebufferAfterTranslucent = this.renderTargets.createGbufferFramebuffer(this.flippedAfterTranslucent, drawBuffers);
            this.vintageLineBlendOverride = source.getDirectives().getBlendModeOverride().orElse(id.getBlendModeOverride());
            this.vintageLineBufferBlendOverrides = this.celeritas$createBufferBlendOverrides(source);
            this.vintageExpandedSelectionLines = id == ProgramId.Line && vertex.contains("gl_VertexID");
            IRIS_LOGGER.info("Using {} for the 1.12 selection outline.", source.getName());
            return true;
        } catch (RuntimeException e) {
            if (this.vintageLineProgram != null) {
                this.vintageLineProgram.delete();
            }

            this.vintageLineProgram = null;
            this.vintageLineFramebufferBeforeTranslucent = null;
            this.vintageLineFramebufferAfterTranslucent = null;
            this.vintageLineBlendOverride = null;
            this.vintageLineBufferBlendOverrides = Collections.emptyList();
            IRIS_LOGGER.warn("Failed to create the 1.12 selection outline program {}", source.getName(), e);
            return false;
        }
    }

    private void createVintageEntityOutlineProgram(ProgramSource source) {
        try {
            String fragment = TransformPatcherBridge.patchLegacyEntityOutlineFragment(
                    this.celeritas$fixedFunctionSource(source, ShaderType.FRAGMENT));
            this.vintageEntityOutlineProgram = this.celeritas$buildFixedFunctionProgram(source,
                    source.getName() + "_celeritas_outline_mask", this.celeritas$fixedFunctionSource(source, ShaderType.VERTEX), fragment);
        } catch (RuntimeException e) {
            IRIS_LOGGER.warn("Cannot use {} on the entity outline mask; keeping the vanilla outline.", source.getName(), e);
        }
    }

    private Program celeritas$buildFixedFunctionProgram(ProgramSource source, String name, String vertex, String fragment) {
        ProgramBuilder builder = ProgramBuilder.begin(name, vertex, this.celeritas$fixedFunctionSource(source, ShaderType.GEOMETRY),
                fragment, IrisSamplers.WORLD_RESERVED_TEXTURE_UNITS);
        CommonUniforms.addCommonUniforms(builder, this.pack.getIdMap(), this.packDirectives, this.updateNotifier, FogMode.PER_VERTEX);
        this.customUniforms.assignTo(builder);
        this.addGbufferOrShadowSamplers(builder, builder, () -> this.isBeforeTranslucent ? this.flippedAfterPrepare : this.flippedAfterTranslucent,
                false, true, true, false);
        Program program = builder.build();
        try {
            this.customUniforms.mapholderToPass(builder, program);
            return program;
        } catch (RuntimeException | Error failure) {
            program.delete();
            throw failure;
        }
    }

    private String celeritas$stageSource(ProgramId id, ProgramSource source, ShaderType stage) {
        boolean entityShadow = id == ProgramId.ShadowEntities || id == ProgramId.ShadowBlock || id == ProgramId.ShadowLightning;
        return TransformPatcherBridge.patchLegacyFixedFunctionInputs(
                celeritas$normalizeVintageShaderSource(source.getSourceNullable(stage), stage), stage, entityShadow, this.customTextureMap);
    }

    private String celeritas$fixedFunctionSource(ProgramSource source, ShaderType stage) {
        return TransformPatcherBridge.patchLegacyFixedFunctionInputs(
                celeritas$normalizeVintageShaderSource(source.getSourceNullable(stage), stage), stage, false, this.customTextureMap);
    }

    public boolean usesExpandedSelectionLines() {
        return this.vintageExpandedSelectionLines;
    }

    private void celeritas$addLegacyCompatibilityUniforms(ProgramBuilder builder) {
        builder.uniform1f(UniformUpdateFrequency.PER_FRAME, "celeritasDaylight", this::celeritas$getDaylightFactor);
        builder.uniform1b(UniformUpdateFrequency.PER_FRAME, "celeritasNoSkylightDimension", this::celeritas$isNoSkylightDimension);
    }

    private float celeritas$getDaylightFactor() {
        float skyAngle = MINECRAFT_SHIM.getSkyAngle();
        float daylight = 1.0F - ((float) Math.cos(skyAngle * Math.PI * 2.0D) * 2.0F + 0.2F);
        daylight = 1.0F - this.celeritas$clamp01(daylight);
        return this.celeritas$clamp01(daylight);
    }

    private float celeritas$clamp01(float value) {
        if (value < 0.0F) {
            return 0.0F;
        }
        if (value > 1.0F) {
            return 1.0F;
        }

        return value;
    }

    private boolean celeritas$isNoSkylightDimension() {
        Minecraft client = Minecraft.getMinecraft();
        return client.world != null && client.world.provider != null && !client.world.provider.hasSkyLight();
    }

    private int[] celeritas$drawBuffersOrDefault(ProgramSource source) {
        int[] drawBuffers = source.getDirectives().getDrawBuffers();
        return drawBuffers.length == 0 ? new int[] {0} : drawBuffers;
    }

    private int[] celeritas$mergeDrawBuffers(int[] primary, @Nullable ProgramSource secondarySource) {
        List<Integer> merged = new ArrayList<>();
        for (int drawBuffer : primary) {
            if (!merged.contains(drawBuffer)) {
                merged.add(drawBuffer);
            }
        }

        if (secondarySource != null && secondarySource.isValid()) {
            for (int drawBuffer : this.celeritas$drawBuffersOrDefault(secondarySource)) {
                if (!merged.contains(drawBuffer)) {
                    merged.add(drawBuffer);
                }
            }
        }

        int[] drawBuffers = new int[merged.size()];
        for (int i = 0; i < merged.size(); i++) {
            drawBuffers[i] = merged.get(i);
        }

        return drawBuffers;
    }

    private boolean celeritas$isColorAndAuxBufferLayout(int[] drawBuffers) {
        return drawBuffers.length == 2 && drawBuffers[0] == 0 && drawBuffers[1] == 3;
    }

    private List<BufferBlendOverride> celeritas$createBufferBlendOverrides(ProgramSource source) {
        int[] drawBuffers = this.celeritas$drawBuffersOrDefault(source);
        List<BufferBlendOverride> bufferOverrides = new ArrayList<>();
        source.getDirectives().getBufferBlendOverrides().forEach(information -> {
            int index = Ints.indexOf(drawBuffers, information.index());
            if (index > -1) {
                bufferOverrides.add(new BufferBlendOverride(index, information.blendMode()));
            }
        });

        return bufferOverrides;
    }

    private void celeritas$applyBlendOverrides(@Nullable BlendModeOverride blendOverride, List<BufferBlendOverride> bufferBlendOverrides) {
        if (blendOverride != null) {
            blendOverride.apply();
        }

        if (!bufferBlendOverrides.isEmpty()) {
            bufferBlendOverrides.forEach(BufferBlendOverride::apply);
        }
    }

    private void celeritas$restoreBlendOverrides(@Nullable BlendModeOverride blendOverride, List<BufferBlendOverride> bufferBlendOverrides) {
        if (blendOverride != null || !bufferBlendOverrides.isEmpty()) {
            BlendModeOverride.restore();
        }
    }

    private void celeritas$applySourceAlphaTestOverride() {
        if (CeleritasVintage.options().advanced.useSourceShaderAlphaTest) {
            VintageAlphaTestStorage.overrideOff(CeleritasVintage.options().advanced.useEntityStateOptimizations);
        }
    }

    private void celeritas$restoreSourceAlphaTest() {
        if (CeleritasVintage.options().advanced.useSourceShaderAlphaTest) {
            VintageAlphaTestStorage.restore();
        }
    }

    private String celeritas$getLegacyCompatibilityVertexSource() {
        return "#version 130\n"
                + "out vec2 vTexCoord;\n"
                + "out vec2 vLightCoord;\n"
                + "out vec4 vColor;\n"
                + "out vec3 vNormal;\n"
                + "void main() {\n"
                + "    gl_Position = ftransform();\n"
                + "    vTexCoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;\n"
                + "    vec2 matrixLightCoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;\n"
                + "    vec2 rawLightCoord = gl_MultiTexCoord1.xy * 0.00390625 + vec2(0.03125);\n"
                + "    vLightCoord = all(lessThanEqual(abs(matrixLightCoord), vec2(1.5))) ? matrixLightCoord : rawLightCoord;\n"
                + "    vColor = gl_Color;\n"
                + "    vNormal = normalize(gl_NormalMatrix * gl_Normal);\n"
                + "}\n";
    }

    private String celeritas$getLegacyCompatibilityFragmentSource(int[] drawBuffers, boolean entityPass, boolean clampEntityLight, boolean directLightmapColor, boolean attenuateSkyLight, boolean floorNoSkylightEntityLight) {
        return this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, entityPass, clampEntityLight, directLightmapColor, attenuateSkyLight, floorNoSkylightEntityLight, false);
    }

    private String celeritas$getLegacyCompatibilityFragmentSource(int[] drawBuffers, boolean entityPass, boolean clampEntityLight, boolean directLightmapColor, boolean attenuateSkyLight, boolean floorNoSkylightEntityLight, boolean clearTranslucentAux) {
        return this.celeritas$getLegacyCompatibilityFragmentSource(drawBuffers, entityPass, clampEntityLight, directLightmapColor, attenuateSkyLight, floorNoSkylightEntityLight, clearTranslucentAux, false);
    }

    private String celeritas$getLegacyCompatibilityFragmentSource(int[] drawBuffers, boolean entityPass, boolean clampEntityLight, boolean directLightmapColor, boolean attenuateSkyLight, boolean floorNoSkylightEntityLight, boolean clearTranslucentAux, boolean capBlockLight) {
        StringBuilder source = new StringBuilder();
        source.append("#version 130\n")
                .append("uniform sampler2D tex;\n")
                .append("uniform sampler2D lightmap;\n")
                .append("uniform float celeritasDaylight;\n")
                .append("uniform bool celeritasNoSkylightDimension;\n")
                .append("const bool celeritasClampEntityLight = ").append(clampEntityLight ? "true" : "false").append(";\n")
                .append("const bool celeritasDirectLightmapColor = ").append(directLightmapColor ? "true" : "false").append(";\n")
                .append("const bool celeritasAttenuateSkyLight = ").append(attenuateSkyLight ? "true" : "false").append(";\n")
                .append("const bool celeritasFloorNoSkylightEntityLight = ").append(floorNoSkylightEntityLight ? "true" : "false").append(";\n")
                .append("const bool celeritasCapBlockLight = ").append(capBlockLight ? "true" : "false").append(";\n")
                .append("in vec2 vTexCoord;\n")
                .append("in vec2 vLightCoord;\n")
                .append("in vec4 vColor;\n")
                .append("in vec3 vNormal;\n")
                .append("void main() {\n")
                .append("    vec4 rawColor = texture2D(tex, vTexCoord) * vColor;\n")
                .append("    vec4 color = rawColor;\n")
                .append("    if (color.a <= 0.001) discard;\n")
                .append("    vec2 lmFactor = clamp((vLightCoord - vec2(0.03125)) * 1.06667, vec2(0.0), vec2(1.0));\n")
                .append("    float compatBlockLight = celeritasClampEntityLight ? min(lmFactor.x, 0.9) : lmFactor.x;\n")
                .append("    if (celeritasCapBlockLight) compatBlockLight = min(compatBlockLight, 0.9333);\n")
                .append("    float compatSkyLight = lmFactor.y * (celeritasAttenuateSkyLight ? celeritasDaylight : 1.0);\n")
                .append("    if (celeritasFloorNoSkylightEntityLight && celeritasNoSkylightDimension) compatSkyLight = max(compatSkyLight, 0.66667);\n")
                .append("    float compatLight = max(compatBlockLight, compatSkyLight);\n")
                .append("    vec2 compatLightCoord = vec2(0.03125 + compatBlockLight * 0.9375, 0.03125 + compatSkyLight * 0.9375);\n")
                .append("    vec3 lightColor = texture2D(lightmap, clamp(compatLightCoord, vec2(0.0), vec2(1.0))).rgb;\n")
                .append("    vec3 compatLighting = celeritasDirectLightmapColor ? lightColor : lightColor * (0.18 + 0.82 * compatLight);\n")
                .append("    color.rgb *= max(compatLighting, vec3(0.015));\n")
                .append("    vec3 translucentMult = mix(vec3(0.666), color.rgb * (1.0 - pow(color.a, 4.0)), color.a);\n");

        for (int i = 0; i < drawBuffers.length; i++) {
            source.append("    gl_FragData[").append(i).append("] = ")
                    .append(this.celeritas$getLegacyCompatibilityOutput(drawBuffers[i], drawBuffers, entityPass, clearTranslucentAux))
                    .append(";\n");
        }

        source.append("}\n");
        return source.toString();
    }

    private String celeritas$getLegacyCompatibilityOutput(int drawBuffer, int[] drawBuffers, boolean entityPass, boolean clearTranslucentAux) {
        boolean hasRawAlbedoBuffer = Ints.contains(drawBuffers, 1);
        boolean hasWorldNormalBuffer = Ints.contains(drawBuffers, 4);
        boolean hasMaterialBuffer = Ints.contains(drawBuffers, 6);
        boolean hasEntityMaskBuffer = Ints.contains(drawBuffers, 7);
        boolean hasTranslucentColorBuffer = Ints.contains(drawBuffers, 13);

        boolean oldComplementaryLayout = hasRawAlbedoBuffer || hasEntityMaskBuffer;
        boolean complementaryUnboundLayout = hasWorldNormalBuffer && hasMaterialBuffer && !oldComplementaryLayout;
        boolean materialOnlyTranslucencyLayout = hasMaterialBuffer && Ints.contains(drawBuffers, 3)
                && !hasRawAlbedoBuffer && !hasWorldNormalBuffer && !hasEntityMaskBuffer;
        boolean colorAndAuxBufferLayout = this.celeritas$isColorAndAuxBufferLayout(drawBuffers);

        switch (drawBuffer) {
            case 0:
                return "color";
            case 1:
                return "vec4(rawColor.rgb, color.a)";
            case 3:
                if (clearTranslucentAux || hasTranslucentColorBuffer) {
                    return "vec4(0.0)";
                }
                if (complementaryUnboundLayout || materialOnlyTranslucencyLayout) {
                    return "vec4(1.0 - translucentMult, 1.0)";
                }
                if (oldComplementaryLayout) {
                    return "vec4(0.0, 0.0, compatSkyLight, 1.0)";
                }
                if (colorAndAuxBufferLayout) {
                    return entityPass ? "vec4(0.0, 0.0, 0.0, 1.0)" : "vec4(normalize(vNormal).xy * 0.5 + 0.5, 0.0, 1.0)";
                }
                return "vec4(normalize(vNormal).xy * 0.5 + 0.5, compatSkyLight * 0.5, 0.0)";
            case 4:
                return "vec4(normalize(vNormal), 1.0)";
            case 6:
                if (oldComplementaryLayout) {
                    return "vec4(normalize(vNormal).xy * 0.5 + 0.5, 0.0, 1.0)";
                }
                return "vec4(0.0, 0.0, compatSkyLight, 1.0)";
            case 7:
                return "vec4(1.0)";
            case 13:
                return "vec4(color.rgb * color.a, color.a)";
            default:
                return "vec4(0.0, 0.0, 0.0, 1.0)";
        }
    }

    private boolean celeritas$bindVintageStage(@Nullable VintageStageProgram stage, WorldRenderingPhase phase) {
        if (stage == null) {
            return false;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? stage.framebufferBeforeTranslucent
                : stage.framebufferAfterTranslucent;
        framebuffer.bind();
        this.setPhase(phase);
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        stage.program.use();
        this.bindVintageEntityLightmap();
        this.customUniforms.push(stage.program);
        boolean sky = stage == this.vintageSkyBasicProgram || stage == this.vintageSkyTexturedProgram;
        if (stage.alphaTestOff && !VintageAlphaTestStorage.isLocked()
                && ((sky && CeleritasVintage.options().advanced.useShaderSkyAlphaTest)
                || (stage == this.vintageWeatherProgram && CeleritasVintage.options().advanced.useSourceShaderAlphaTest))) {
            VintageAlphaTestStorage.overrideOff();
            this.vintageAlphaTestOwner = stage;
        }
        return true;
    }

    private void celeritas$unbindVintageStage(@Nullable VintageStageProgram stage) {
        if (stage == null) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        if (stage == this.vintageAlphaTestOwner) {
            VintageAlphaTestStorage.restore();
            this.vintageAlphaTestOwner = null;
        }
    }

    public boolean shouldRenderSky() {
        return this.packDirectives.shouldRenderSky();
    }

    public boolean hasDedicatedSkyProgram() {
        return this.hasDedicatedSkyProgram;
    }

    public boolean shouldRenderStars() {
        return this.packDirectives.shouldRenderStars();
    }

    public boolean beginVintageSkyRendering() {
        this.removePhaseIfNeeded();
        if (!this.celeritas$bindVintageStage(this.vintageSkyBasicProgram, WorldRenderingPhase.CUSTOM_SKY)) {
            return false;
        }

        this.vintageActiveSkyProgram = this.vintageSkyBasicProgram;
        this.vintageSkyRenderingActive = true;
        return true;
    }

    public void beginVintageSunsetRendering() {
        if (this.vintageSkyRenderingActive) {
            this.setPhase(WorldRenderingPhase.SUNSET);
            GbufferPrograms.runPhaseChangeNotifier();
        }
    }

    public void beginVintageSkyTexturedRendering(WorldRenderingPhase phase) {
        if (!this.vintageSkyRenderingActive || this.vintageSkyTexturedProgram == null) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageActiveSkyProgram);
        if (this.celeritas$bindVintageStage(this.vintageSkyTexturedProgram, phase)) {
            this.vintageActiveSkyProgram = this.vintageSkyTexturedProgram;
        }
    }

    public void beginVintageSkyBasicRendering(WorldRenderingPhase phase) {
        if (!this.vintageSkyRenderingActive || this.vintageSkyBasicProgram == null) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageActiveSkyProgram);
        if (this.celeritas$bindVintageStage(this.vintageSkyBasicProgram, phase)) {
            this.vintageActiveSkyProgram = this.vintageSkyBasicProgram;
        }
    }

    public void setVintageSkyPhase(WorldRenderingPhase phase) {
        if (this.vintageSkyRenderingActive) {
            this.setPhase(phase);
            GbufferPrograms.runPhaseChangeNotifier();
        }
    }

    public void beginVintageSkyCompatibilityRendering() {
        if (!this.vintageSkyRenderingActive || this.vintageSkyCompatibilityRenderingActive) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageActiveSkyProgram);
        this.bindDefault();
        this.vintageSkyCompatibilityRenderingActive = true;
    }

    public void endVintageSkyCompatibilityRendering() {
        if (!this.vintageSkyCompatibilityRenderingActive) {
            return;
        }

        this.vintageSkyCompatibilityRenderingActive = false;
        this.celeritas$bindVintageStage(this.vintageActiveSkyProgram, this.getPhase());
    }

    public void endVintageSkyRendering() {
        if (!this.vintageSkyRenderingActive) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageActiveSkyProgram);
        RENDER_SYSTEM.depthMask(true);
        RENDER_SYSTEM.enableDepthTest();
        this.setPhase(WorldRenderingPhase.NONE);
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageActiveSkyProgram = null;
        this.vintageSkyRenderingActive = false;
        this.vintageSkyCompatibilityRenderingActive = false;
        this.bindDefault();
    }

    public boolean beginVintageCloudRendering() {
        this.removePhaseIfNeeded();
        this.vintageCloudRenderingActive = this.celeritas$bindVintageStage(this.vintageCloudProgram, WorldRenderingPhase.CLOUDS);
        return this.vintageCloudRenderingActive;
    }

    public void endVintageCloudRendering() {
        if (!this.vintageCloudRenderingActive) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageCloudProgram);
        this.setPhase(WorldRenderingPhase.NONE);
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageCloudRenderingActive = false;
        this.bindDefault();
    }

    public boolean beginVintageWeatherRendering() {
        this.removePhaseIfNeeded();
        RENDER_SYSTEM.enableDepthTest();
        this.vintageWeatherRenderingActive = this.celeritas$bindVintageStage(this.vintageWeatherProgram, WorldRenderingPhase.RAIN_SNOW);
        return this.vintageWeatherRenderingActive;
    }

    public void endVintageWeatherRendering() {
        if (!this.vintageWeatherRenderingActive) {
            return;
        }

        this.celeritas$unbindVintageStage(this.vintageWeatherProgram);
        this.setPhase(WorldRenderingPhase.NONE);
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageWeatherRenderingActive = false;
        this.bindDefault();
    }

    public boolean beginVintageDamagedBlockRendering() {
        if (CommonShadowRenderer.ACTIVE || this.vintageDamagedBlockProgram == null
                || this.vintageDamagedBlockParentPhase != null || this.vintageEntityOutlineParentPhase != null) return false;

        this.vintageDamagedBlockParentPhase = this.getPhase();
        this.vintageDamagedBlockOwnsAlpha = !VintageAlphaTestStorage.isLocked();
        try {
            if (this.vintageDamagedBlockOwnsAlpha) VintageAlphaTestStorage.overrideOff();
            return this.celeritas$bindVintageStage(this.vintageDamagedBlockProgram, WorldRenderingPhase.DESTROY);
        } catch (RuntimeException | Error failure) {
            this.endVintageDamagedBlockRendering();
            throw failure;
        }
    }

    public void endVintageDamagedBlockRendering() {
        if (this.vintageDamagedBlockParentPhase == null) return;
        this.celeritas$unbindVintageStage(this.vintageDamagedBlockProgram);
        if (this.vintageDamagedBlockOwnsAlpha) VintageAlphaTestStorage.restore();
        this.setPhase(this.vintageDamagedBlockParentPhase);
        this.vintageDamagedBlockParentPhase = null;
        GbufferPrograms.runPhaseChangeNotifier();
        this.bindDefault();
    }

    public int beginVintageEntityLayerRendering() {
        if (CommonShadowRenderer.ACTIVE || this.vintageEntityEyesProgram == null
                || !(this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive
                        || this.vintageBlockEntityCompatRenderingActive)) {
            return -1;
        }
        int previousState = (this.vintageEntityLayerFullbright ? 1 : 0)
                | (this.vintageEntityLayerBlendObserved ? 2 : 0);
        this.vintageEntityLayerDepth++;
        this.vintageEntityLayerFullbright = false;
        this.vintageEntityLayerBlendObserved = false;
        return previousState;
    }

    public void endVintageEntityLayerRendering(int previousState) {
        try {
            if (this.vintageEntityLayerEyesOwnerDepth == this.vintageEntityLayerDepth) {
                this.setVintageEntityEyesRendering(false);
            }
        } finally {
            this.vintageEntityLayerDepth--;
            this.vintageEntityLayerFullbright = (previousState & 1) != 0;
            this.vintageEntityLayerBlendObserved = (previousState & 2) != 0;
        }
    }

    public void updateVintageEntityLayerLightmap(float x, float y) {
        if (this.vintageEntityLayerDepth == 0 || this.vintageEntityLayerStateChanging) {
            return;
        }
        this.vintageEntityLayerFullbright = (x == 0xF0F0 && y == 0.0f)
                || (x == 240.0f && y == 240.0f);
        this.celeritas$updateVintageEntityLayerEyes();
    }

    public void updateVintageEntityLayerBlend() {
        if (this.vintageEntityLayerDepth == 0 || this.vintageEntityLayerStateChanging) {
            return;
        }
        this.vintageEntityLayerBlendObserved = true;
        this.celeritas$updateVintageEntityLayerEyes();
    }

    private void celeritas$updateVintageEntityLayerEyes() {
        boolean additive = this.vintageEntityLayerFullbright && this.vintageEntityLayerBlendObserved
                && (BlendModeStorage.isBlendLocked()
                        ? BlendModeStorage.isDeferredAdditiveBlend()
                        : GlStateManager.blendState.blend.currentState
                                && GlStateManager.blendState.srcFactor == GL11.GL_ONE
                                && GlStateManager.blendState.dstFactor == GL11.GL_ONE);
        if (additive) {
            if (!this.vintageEntityEyesRenderingActive && this.setVintageEntityEyesRendering(true)) {
                this.vintageEntityLayerEyesOwnerDepth = this.vintageEntityLayerDepth;
            }
        } else if (this.vintageEntityLayerEyesOwnerDepth != 0
                && this.vintageEntityLayerEyesOwnerDepth == this.vintageEntityLayerDepth) {
            this.setVintageEntityEyesRendering(false);
        }
    }

    public boolean setVintageEntityEyesRendering(boolean enabled) {
        boolean previousChanging = this.vintageEntityLayerStateChanging;
        this.vintageEntityLayerStateChanging = true;
        try {
            return this.celeritas$setVintageEntityEyesRendering(enabled);
        } finally {
            this.vintageEntityLayerStateChanging = previousChanging;
        }
    }

    private boolean celeritas$setVintageEntityEyesRendering(boolean enabled) {
        if (!enabled) {
            if (!this.vintageEntityEyesRenderingActive) {
                return false;
            }

            this.celeritas$unbindVintageStage(this.vintageEntityEyesProgram);
            if (!this.vintageEntityEyesAlphaLocked) {
                this.celeritas$restoreSourceAlphaTest();
            }
            this.vintageEntityEyesRenderingActive = false;
            this.vintageEntityEyesAlphaLocked = false;
            this.vintageEntityLayerEyesOwnerDepth = 0;
            if (this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive) {
                this.celeritas$resumeVintageEntityRendering();
            } else {
                this.updateVintageBlockEntityUniforms();
            }
            return false;
        }

        if (this.vintageEntityEyesRenderingActive || CommonShadowRenderer.ACTIVE
                || this.vintageEntityEyesProgram == null
                || !(this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive
                        || this.vintageBlockEntityCompatRenderingActive)) {
            return false;
        }

        if (this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive) {
            this.celeritas$suspendVintageEntityRendering();
        } else {
            Program.unbind();
            this.celeritas$restoreBlockEntityParentBlend();
        }
        this.vintageEntityEyesAlphaLocked = VintageAlphaTestStorage.isLocked();
        this.vintageEntityEyesRenderingActive = true;
        try {
            this.celeritas$bindVintageEntityEyesProgram();
        } catch (RuntimeException | Error failure) {
            this.setVintageEntityEyesRendering(false);
            throw failure;
        }
        return true;
    }

    private void celeritas$bindVintageEntityEyesProgram() {
        VintageStageProgram stage = this.vintageEntityEyesProgram;
        (this.isBeforeTranslucent ? stage.framebufferBeforeTranslucent
                : stage.framebufferAfterTranslucent).bind();
        this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        this.celeritas$applySourceAlphaTestOverride();
        stage.program.use();
        GbufferPrograms.runFallbackEntityListener();
        this.customUniforms.push(stage.program);
    }

    public boolean beginVintageEntityOutlineRendering(int entityId) {
        if (this.vintageEntityOutlineProgram == null || CommonShadowRenderer.ACTIVE || this.vintageEntityOutlineParentPhase != null
                || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return false;
        this.vintageEntityOutlineParentPhase = this.getPhase();
        this.vintageEntityOutlinePreviousEntity = CapturedRenderingState.INSTANCE.getCurrentRenderedEntity();
        try {
            CapturedRenderingState.INSTANCE.setCurrentEntity(entityId);
            this.setPhase(WorldRenderingPhase.ENTITIES);
            this.vintageEntityOutlineProgram.use();
            GbufferPrograms.runPhaseChangeNotifier();
            GbufferPrograms.runFallbackEntityListener();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(this.vintageEntityOutlineProgram);
            return true;
        } catch (RuntimeException | Error failure) {
            this.endVintageEntityOutlineRendering();
            throw failure;
        }
    }

    public void endVintageEntityOutlineRendering() {
        if (this.vintageEntityOutlineParentPhase == null) return;
        Program.unbind();
        CapturedRenderingState.INSTANCE.setCurrentEntity(this.vintageEntityOutlinePreviousEntity);
        this.setPhase(this.vintageEntityOutlineParentPhase);
        this.vintageEntityOutlineParentPhase = null;
        GbufferPrograms.runPhaseChangeNotifier();
        GbufferPrograms.runFallbackEntityListener();
    }

    public boolean beginVintageEntityRendering() {
        if (CommonShadowRenderer.ACTIVE) {
            return this.celeritas$beginVintageShadowEntityRendering();
        }

        EntityProgram selected = this.celeritas$selectEntityProgram(MinecraftForgeClient.getRenderPass());
        if (selected != null) {
            this.celeritas$beginVintageShaderPackEntityRendering(selected);
            return true;
        }

        if (this.vintageEntityCompatProgram != null && this.vintageEntityCompatFramebuffer != null) {
            if (!this.vintageEntityCompatBridgeLogged) {
                IRIS_LOGGER.info("Using the 1.12 legacy entity compatibility shader bridge.");
                this.vintageEntityCompatBridgeLogged = true;
            }

            this.removePhaseIfNeeded();
            this.vintageEntityCompatFramebuffer.bind();
            GbufferPrograms.beginEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            this.celeritas$applyBlendOverrides(this.vintageEntityCompatBlendOverride, this.vintageEntityCompatBufferBlendOverrides);
            this.vintageEntityCompatProgram.use();
            this.bindVintageEntityLightmap();
            this.vintageEntityCompatRenderingActive = true;
            return true;
        }

        return false;
    }

    @Nullable
    private EntityProgram celeritas$selectEntityProgram(int pass) {
        return pass == 1 && this.vintageTranslucentEntity != null ? this.vintageTranslucentEntity : this.vintageOpaqueEntity;
    }

    public int getActiveSrpShaderProgram() {
        Program program = this.vintageShadowEntityRenderingActive ? this.vintageShadowEntityProgram
                : this.vintageActiveEntity != null ? this.vintageActiveEntity.stage.program : null;
        if (program == null) return 0;
        int id = program.getProgramId();
        return GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == id ? id : 0;
    }

    public boolean shouldRenderVintageShadowEntities() {
        return this.shadowRenderer instanceof VintageShadowRenderer vintageShadowRenderer
                && vintageShadowRenderer.shouldRenderEntityShadows();
    }

    public boolean shouldRenderVintageShadowPlayer() {
        return this.shadowRenderer instanceof VintageShadowRenderer vintageShadowRenderer
                && vintageShadowRenderer.shouldRenderPlayerShadow();
    }

    public boolean shouldRenderVintageShadowBlockEntities() {
        return this.shadowRenderer instanceof VintageShadowRenderer vintageShadowRenderer
                && vintageShadowRenderer.shouldRenderBlockEntityShadows();
    }

    public boolean shouldRenderOnlyLightVintageShadowBlockEntities() {
        return this.shadowRenderer instanceof VintageShadowRenderer vintageShadowRenderer
                && vintageShadowRenderer.shouldRenderOnlyLightBlockEntityShadows();
    }

    private boolean celeritas$beginVintageShadowEntityRendering() {
        if (this.vintageShadowEntityProgram == null || this.vintageShadowEntityFramebuffer == null) {
            return false;
        }

        if (!this.vintageShadowEntityBridgeLogged) {
            IRIS_LOGGER.info("Using the shader pack shadow_entities program for the 1.12 entity shadow bridge.");
            this.vintageShadowEntityBridgeLogged = true;
        }

        this.removePhaseIfNeeded();
        this.vintageShadowEntityFramebuffer.bind();
        GbufferPrograms.beginEntities();
        this.celeritas$applyBlendOverrides(this.vintageShadowEntityBlendOverride, this.vintageShadowEntityBufferBlendOverrides);
        this.vintageShadowEntityProgram.use();
        GbufferPrograms.runPhaseChangeNotifier();
        this.bindVintageEntityLightmap();
        this.celeritas$pushVintageEntityCustomUniforms(this.vintageShadowEntityProgram, true);
        this.vintageShadowEntityRenderingActive = true;
        return true;
    }

    private void celeritas$beginVintageShaderPackEntityRendering(EntityProgram selected) {
        if (!this.vintageEntityShaderBridgeLogged) {
            IRIS_LOGGER.info("Using the shader pack entity program for the 1.12 entity bridge.");
            this.vintageEntityShaderBridgeLogged = true;
        }

        this.removePhaseIfNeeded();
        VintageStageProgram stage = selected.stage;
        (this.isBeforeTranslucent ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent).bind();
        GbufferPrograms.beginEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        this.celeritas$applySourceAlphaTestOverride();

        stage.program.use();
        this.bindVintageEntityLightmap();
        this.vintageActiveEntity = selected;
        this.celeritas$pushVintageEntityCustomUniforms(stage.program, false);
    }

    public void setVintageEntityOverlay(FloatBuffer color) {
        if (this.vintageActiveEntity == null || this.vintageActiveEntity.colorLocation < 0) return;
        int i = color.position();
        this.celeritas$uploadVintageEntityColor(color.get(i), color.get(i + 1), color.get(i + 2), color.get(i + 3));
        this.vintageEntityOverlaySet = true;
    }

    public void clearVintageEntityOverlay() {
        if (!this.vintageEntityOverlaySet) return;
        this.celeritas$uploadVintageEntityColor(0, 0, 0, 0);
        this.vintageEntityOverlaySet = false;
    }

    private void celeritas$uploadVintageEntityColor(float r, float g, float b, float a) {
        int program = this.vintageActiveEntity.stage.program.getProgramId();
        int location = this.vintageActiveEntity.colorLocation;
        if (GL.getCapabilities().OpenGL41 || GL.getCapabilities().GL_ARB_separate_shader_objects) {
            org.lwjgl.opengl.GL41.glProgramUniform4f(program, location, r, g, b, a);
            return;
        }
        int bound = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (bound == program) {
            GL20.glUniform4f(location, r, g, b, a);
        } else {
            GL_STATE_MANAGER.glUseProgram(program);
            try {
                GL20.glUniform4f(location, r, g, b, a);
            } finally {
                GL_STATE_MANAGER.glUseProgram(bound);
            }
        }
    }

    public void updateVintageEntityUniforms() {
        if (this.vintageEntityEyesRenderingActive) {
            this.vintageEntityEyesProgram.program.use();
            GbufferPrograms.runFallbackEntityListener();
            this.customUniforms.push(this.vintageEntityEyesProgram.program);
            return;
        }

        if (this.vintageShadowEntityRenderingActive) {
            this.vintageShadowEntityProgram.use();
            this.bindVintageEntityLightmap();
            this.celeritas$pushVintageEntityCustomUniforms(this.vintageShadowEntityProgram, true);
            GbufferPrograms.runFallbackEntityListener();
            return;
        }

        if (this.vintageEntityCompatRenderingActive) {
            this.vintageEntityCompatProgram.use();
            this.bindVintageEntityLightmap();
            return;
        }

        if (this.vintageActiveEntity != null) {
            this.vintageActiveEntity.stage.program.use();
            this.bindVintageEntityLightmap();
            GbufferPrograms.runFallbackEntityListener();
        }
    }

    public void updateVintageEntityUniformsAfterBind() {
        if (!CeleritasVintage.options().advanced.useEntityStateOptimizations) {
            this.updateVintageEntityUniforms();
            return;
        }

        if (this.vintageShadowEntityRenderingActive || this.vintageActiveEntity != null) {
            GbufferPrograms.runFallbackEntityListener();
        }
    }

    public void resetVintageEntityUniformsBeforeEnd() {
        if (!CeleritasVintage.options().advanced.useEntityStateOptimizations) {
            this.updateVintageEntityUniforms();
        }
    }

    private void celeritas$pushVintageEntityCustomUniforms(Program program, boolean shadow) {
        if (!CeleritasVintage.options().advanced.useEntityStateOptimizations) {
            this.customUniforms.push(program);
            return;
        }

        int frame = SystemTimeUniforms.COUNTER.getAsInt();
        if (shadow) {
            if (this.vintageShadowEntityCustomUniformFrame == frame) {
                return;
            }
            this.vintageShadowEntityCustomUniformFrame = frame;
        } else {
            if (this.vintageActiveEntity.customUniformFrame == frame) {
                return;
            }
            this.vintageActiveEntity.customUniformFrame = frame;
        }

        this.customUniforms.push(program);
    }

    public boolean beginVintageLightningRendering() {
        if (CommonShadowRenderer.ACTIVE) {
            if (this.vintageShadowLightningProgram == null
                    || this.vintageShadowLightningFramebuffer == null) {
                return false;
            }

            this.vintageShadowLightningHadEntityParent = this.vintageShadowEntityRenderingActive;
            if (this.vintageShadowLightningHadEntityParent) {
                this.celeritas$suspendVintageEntityRendering();
            } else {
                this.removePhaseIfNeeded();
                GbufferPrograms.beginEntities();
                GbufferPrograms.runPhaseChangeNotifier();
            }
            this.vintageShadowLightningFramebuffer.bind();
            this.celeritas$applyBlendOverrides(this.vintageShadowLightningBlendOverride,
                    this.vintageShadowLightningBufferBlendOverrides);
            this.vintageShadowLightningProgram.use();
            this.customUniforms.push(this.vintageShadowLightningProgram);
            GbufferPrograms.runFallbackEntityListener();
            this.vintageShadowLightningRenderingActive = true;
            return true;
        }

        if (this.vintageLightningProgram == null
                || this.vintageLightningFramebuffer == null) {
            return false;
        }

        this.vintageLightningHadEntityParent = this.vintageActiveEntity != null
                || this.vintageEntityCompatRenderingActive;
        if (this.vintageLightningHadEntityParent) {
            this.celeritas$suspendVintageEntityRendering();
        } else {
            this.removePhaseIfNeeded();
            GbufferPrograms.beginEntities();
            GbufferPrograms.runPhaseChangeNotifier();
        }
        this.vintageLightningFramebuffer.bind();
        this.celeritas$applyBlendOverrides(this.vintageLightningBlendOverride,
                this.vintageLightningBufferBlendOverrides);
        this.vintageLightningProgram.use();
        this.customUniforms.push(this.vintageLightningProgram);
        GbufferPrograms.runFallbackEntityListener();
        this.vintageLightningRenderingActive = true;
        return true;
    }

    public void endVintageLightningRendering() {
        if (this.vintageShadowLightningRenderingActive) {
            Program.unbind();
            this.celeritas$restoreBlendOverrides(this.vintageShadowLightningBlendOverride,
                    this.vintageShadowLightningBufferBlendOverrides);
            this.vintageShadowLightningRenderingActive = false;
            if (this.vintageShadowLightningHadEntityParent) {
                this.celeritas$resumeVintageEntityRendering();
            } else {
                GbufferPrograms.endEntities();
                GbufferPrograms.runPhaseChangeNotifier();
                this.bindDefaultShadow();
            }
            this.vintageShadowLightningHadEntityParent = false;
            return;
        }

        if (!this.vintageLightningRenderingActive) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(this.vintageLightningBlendOverride,
                this.vintageLightningBufferBlendOverrides);
        this.vintageLightningRenderingActive = false;
        if (this.vintageLightningHadEntityParent) {
            this.celeritas$resumeVintageEntityRendering();
        } else {
            GbufferPrograms.endEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            this.bindDefault();
        }
        this.vintageLightningHadEntityParent = false;
    }

    private void celeritas$suspendVintageEntityRendering() {
        Program.unbind();
        if (this.vintageEntityEyesRenderingActive) {
            this.celeritas$restoreBlendOverrides(this.vintageEntityEyesProgram.blendOverride,
                    this.vintageEntityEyesProgram.bufferBlendOverrides);
            this.celeritas$restoreSourceAlphaTest();
            return;
        }

        if (this.vintageShadowEntityRenderingActive) {
            this.celeritas$restoreBlendOverrides(this.vintageShadowEntityBlendOverride,
                    this.vintageShadowEntityBufferBlendOverrides);
        } else if (this.vintageEntityCompatRenderingActive) {
            this.celeritas$restoreBlendOverrides(this.vintageEntityCompatBlendOverride,
                    this.vintageEntityCompatBufferBlendOverrides);
        } else if (this.vintageActiveEntity != null) {
            VintageStageProgram stage = this.vintageActiveEntity.stage;
            this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
            this.celeritas$restoreSourceAlphaTest();
        }
    }

    private void celeritas$resumeVintageEntityRendering() {
        if (this.vintageEntityEyesRenderingActive) {
            this.celeritas$bindVintageEntityEyesProgram();
            return;
        }

        if (this.vintageShadowEntityRenderingActive) {
            this.vintageShadowEntityFramebuffer.bind();
            this.celeritas$applyBlendOverrides(this.vintageShadowEntityBlendOverride,
                    this.vintageShadowEntityBufferBlendOverrides);
            this.vintageShadowEntityProgram.use();
            this.bindVintageEntityLightmap();
            this.celeritas$pushVintageEntityCustomUniforms(this.vintageShadowEntityProgram, true);
            GbufferPrograms.runFallbackEntityListener();
            return;
        }

        if (this.vintageEntityCompatRenderingActive) {
            this.vintageEntityCompatFramebuffer.bind();
            this.celeritas$applyBlendOverrides(this.vintageEntityCompatBlendOverride,
                    this.vintageEntityCompatBufferBlendOverrides);
            this.vintageEntityCompatProgram.use();
            this.bindVintageEntityLightmap();
            return;
        }

        if (this.vintageActiveEntity != null) {
            VintageStageProgram stage = this.vintageActiveEntity.stage;
            (this.isBeforeTranslucent ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent).bind();
            this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
            this.celeritas$applySourceAlphaTestOverride();
            stage.program.use();
            this.bindVintageEntityLightmap();
            this.celeritas$pushVintageEntityCustomUniforms(stage.program, false);
            GbufferPrograms.runFallbackEntityListener();
        }
    }

    public boolean isVintageEntityCompatibilityRenderingActive() {
        return this.vintageEntityCompatRenderingActive;
    }

    public boolean beginVintageEntityFallbackRendering() {
        if (CommonShadowRenderer.ACTIVE) {
            return false;
        }

        if (this.vintageEntityFallbackFramebuffer == null) {
            return false;
        }

        this.removePhaseIfNeeded();
        this.vintageEntityFallbackFramebuffer.bind();
        GbufferPrograms.beginEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        Program.unbind();
        return true;
    }

    public void endVintageEntityFallbackRendering() {
        GbufferPrograms.endEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.bindDefault();
    }

    private void bindVintageEntityLightmap() {
        int texture = MINECRAFT_SHIM.getLightTextureId();
        if (CeleritasVintage.options().advanced.useDirectShaderLightmapBinding
                && (GL.getCapabilities().OpenGL45 || GL.getCapabilities().GL_ARB_direct_state_access)) {
            boolean cacheBinding = CeleritasVintage.options().advanced.useEntityStateOptimizations
                    && CeleritasVintage.options().advanced.useFastShaderSamplerBinding;
            if (cacheBinding && GL_STATE_MANAGER.getBoundTexture(IrisSamplers.LIGHTMAP_TEXTURE_UNIT) == texture) {
                return;
            }
            ARBDirectStateAccess.glBindTextureUnit(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, texture);
            if (CeleritasVintage.options().advanced.useFastShaderSamplerBinding) {
                GL_STATE_MANAGER.setBoundTexture(IrisSamplers.LIGHTMAP_TEXTURE_UNIT, texture);
            }
            return;
        }

        int activeTexture = GL13.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + IrisSamplers.LIGHTMAP_TEXTURE_UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL13.glActiveTexture(activeTexture);
    }

    public boolean isVintageBlockEntityRendering() {
        return this.vintageBlockEntityCompatRenderingActive || this.vintageShadowBlockRenderingActive;
    }

    @Nullable
    private VintageStageProgram celeritas$selectBlockEntityProgram(boolean fast) {
        VintageStageProgram translucent = fast
                ? this.vintageFastTranslucentBlockEntityProgram : this.vintageTranslucentBlockEntityProgram;
        if (!CommonShadowRenderer.ACTIVE && MinecraftForgeClient.getRenderPass() == 1
                && CeleritasVintage.options().advanced.useShaderTranslucentBlockEntities && translucent != null) {
            return translucent;
        }
        return fast ? this.vintageFastBlockEntityProgram : this.vintageSourceBlockEntityProgram;
    }

    private void celeritas$restoreBlockEntityParentBlend() {
        VintageStageProgram parent = this.vintageSourceBlockEntityPrograms.peek();
        if (parent != null) {
            this.celeritas$restoreBlendOverrides(parent.blendOverride, parent.bufferBlendOverrides);
        } else {
            this.celeritas$restoreBlendOverrides(this.vintageBlockEntityCompatBlendOverride,
                    this.vintageBlockEntityCompatBufferBlendOverrides);
        }
    }

    public boolean canRenderVintageFastBlockEntities() {
        if (!CeleritasVintage.options().advanced.useShaderFastBlockEntities || !this.isVintageBlockEntityRendering()) {
            return false;
        }
        return CommonShadowRenderer.ACTIVE ? this.vintageFastShadowBlockProgram != null
                : CeleritasVintage.options().advanced.useShaderBlockEntityPrograms && this.celeritas$selectBlockEntityProgram(true) != null;
    }

    public boolean beginVintageFastBlockEntityRendering(IntBuffer ids) {
        if (!this.canRenderVintageFastBlockEntities() || this.vintageFastBlockEntityRendering
                || GL20.glGetVertexAttribi(10, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0) {
            return false;
        }
        this.vintageFastBlockEntityRendering = true;
        this.vintageFastBlockEntityShadow = CommonShadowRenderer.ACTIVE;
        this.vintageFastBlockEntityAlphaLocked = VintageAlphaTestStorage.isLocked();
        this.vintageActiveFastBlockEntityProgram = this.vintageFastBlockEntityShadow
                ? null : this.celeritas$selectBlockEntityProgram(true);
        try {
            Program program;
            if (this.vintageFastBlockEntityShadow) {
                this.celeritas$restoreBlendOverrides(this.vintageShadowBlockBlendOverride, this.vintageShadowBlockBufferBlendOverrides);
                this.vintageFastShadowBlockFramebuffer.bind();
                this.celeritas$applyBlendOverrides(this.vintageFastShadowBlockBlendOverride, this.vintageFastShadowBlockBufferBlendOverrides);
                program = this.vintageFastShadowBlockProgram;
            } else {
                this.celeritas$restoreBlockEntityParentBlend();
                VintageStageProgram stage = this.vintageActiveFastBlockEntityProgram;
                (this.isBeforeTranslucent ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent).bind();
                this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
                this.celeritas$applySourceAlphaTestOverride();
                program = stage.program;
            }
            program.use();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(program);
            int previousBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
            try {
                if (this.vintageFastBlockEntityIdBuffer == 0) {
                    this.vintageFastBlockEntityIdBuffer = GL15.glGenBuffers();
                }
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vintageFastBlockEntityIdBuffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, ids, GL15.GL_STREAM_DRAW);
                GL30.glVertexAttribIPointer(10, 1, GL11.GL_INT, Integer.BYTES, 0L);
                GL20.glEnableVertexAttribArray(10);
            } finally {
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousBuffer);
            }
            return true;
        } catch (RuntimeException | Error failure) {
            this.endVintageFastBlockEntityRendering();
            throw failure;
        }
    }

    public void endVintageFastBlockEntityRendering() {
        if (!this.vintageFastBlockEntityRendering) {
            return;
        }
        this.vintageFastBlockEntityRendering = false;
        GL20.glDisableVertexAttribArray(10);
        if (this.vintageFastBlockEntityShadow) {
            this.celeritas$restoreBlendOverrides(this.vintageFastShadowBlockBlendOverride, this.vintageFastShadowBlockBufferBlendOverrides);
        } else {
            this.celeritas$restoreBlendOverrides(this.vintageActiveFastBlockEntityProgram.blendOverride,
                    this.vintageActiveFastBlockEntityProgram.bufferBlendOverrides);
            if (this.vintageFastBlockEntityAlphaLocked) {
                VintageAlphaTestStorage.overrideOff(CeleritasVintage.options().advanced.useEntityStateOptimizations);
            } else {
                VintageAlphaTestStorage.restore();
            }
        }
        this.vintageActiveFastBlockEntityProgram = null;
        this.updateVintageBlockEntityUniforms();
    }

    public boolean beginVintageSourceBlockEntityRendering() {
        if (CommonShadowRenderer.ACTIVE || !this.vintageBlockEntityCompatRenderingActive
                || !CeleritasVintage.options().advanced.useShaderBlockEntityPrograms) {
            return false;
        }

        VintageStageProgram stage = this.celeritas$selectBlockEntityProgram(false);
        if (stage == null) {
            return false;
        }
        boolean outermost = this.vintageSourceBlockEntityPrograms.isEmpty();
        this.celeritas$restoreBlockEntityParentBlend();
        this.vintageSourceBlockEntityPrograms.push(stage);
        try {
            if (outermost) {
                this.vintageSourceBlockEntityRestoreAlpha = !VintageAlphaTestStorage.isLocked()
                        && CeleritasVintage.options().advanced.useSourceShaderAlphaTest;
                this.celeritas$applySourceAlphaTestOverride();
            }
            this.celeritas$bindVintageSourceBlockEntityProgram();
            return true;
        } catch (RuntimeException | Error failure) {
            this.endVintageSourceBlockEntityRendering();
            throw failure;
        }
    }

    public void endVintageSourceBlockEntityRendering() {
        if (this.vintageSourceBlockEntityPrograms.isEmpty()) {
            return;
        }

        VintageStageProgram stage = this.vintageSourceBlockEntityPrograms.pop();
        this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        if (!this.vintageSourceBlockEntityPrograms.isEmpty()) {
            this.celeritas$bindVintageSourceBlockEntityProgram();
            return;
        }

        if (this.vintageSourceBlockEntityRestoreAlpha) {
            this.vintageSourceBlockEntityRestoreAlpha = false;
            VintageAlphaTestStorage.restore();
        }
        this.updateVintageBlockEntityUniforms();
    }

    private void celeritas$bindVintageSourceBlockEntityProgram() {
        VintageStageProgram stage = this.vintageSourceBlockEntityPrograms.element();
        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent;
        framebuffer.bind();
        this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        stage.program.use();
        this.bindVintageEntityLightmap();
        GbufferPrograms.runFallbackBlockEntityListener();
        this.customUniforms.push(stage.program);
    }

    public boolean shouldWriteBeaconBeamDepth(boolean vanilla) {
        return this.packDirectives.beaconBeamDepth(vanilla);
    }

    public int beginVintageBeaconBeamRendering() {
        if (CommonShadowRenderer.ACTIVE || !this.vintageBlockEntityCompatRenderingActive
                || !CeleritasVintage.options().advanced.useShaderBlockEntityPrograms) {
            return -1;
        }

        int previousAlphaState = VintageAlphaTestStorage.isLocked() ? 1 : 0;
        try {
            this.celeritas$restoreBlockEntityParentBlend();

            VintageStageProgram stage = this.vintageBeaconBeamProgram;
            if (stage != null) {
                GlFramebuffer framebuffer = this.isBeforeTranslucent
                        ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent;
                framebuffer.bind();
                this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
                this.celeritas$applySourceAlphaTestOverride();
                stage.program.use();
                this.customUniforms.push(stage.program);
            } else {
                VintageAlphaTestStorage.restore();
                GlFramebuffer framebuffer = this.isBeforeTranslucent
                        ? this.vintageBlockEntityCompatFramebufferBeforeTranslucent
                        : this.vintageBlockEntityCompatFramebufferAfterTranslucent;
                framebuffer.bind();
                this.celeritas$applyBlendOverrides(this.vintageBlockEntityCompatBlendOverride,
                        this.vintageBlockEntityCompatBufferBlendOverrides);
                this.vintageBlockEntityCompatProgram.use();
                this.bindVintageEntityLightmap();
            }
            return previousAlphaState;
        } catch (RuntimeException | Error failure) {
            this.endVintageBeaconBeamRendering(previousAlphaState);
            throw failure;
        }
    }

    public void endVintageBeaconBeamRendering(int previousAlphaState) {
        if (previousAlphaState < 0) {
            return;
        }

        VintageStageProgram stage = this.vintageBeaconBeamProgram;
        if (stage != null) {
            this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        } else {
            this.celeritas$restoreBlendOverrides(this.vintageBlockEntityCompatBlendOverride,
                    this.vintageBlockEntityCompatBufferBlendOverrides);
        }
        if (previousAlphaState == 0) {
            VintageAlphaTestStorage.restore();
        } else {
            VintageAlphaTestStorage.overrideOff(CeleritasVintage.options().advanced.useEntityStateOptimizations);
        }
        this.updateVintageBlockEntityUniforms();
    }

    public void renderVintageWorldLast(Runnable draw) {
        boolean previous = this.vintageWorldLastRendering;
        this.vintageWorldLastRendering = true;
        try {
            draw.run();
        } finally {
            this.vintageWorldLastRendering = previous;
        }
    }

    public void renderVintageLateItem(Runnable draw) {
        if (!this.vintageWorldLastRendering || !this.isRenderingWorld || CommonShadowRenderer.ACTIVE
                || !CeleritasVintage.options().advanced.useShaderLateItems || this.vintageActiveItemProgram != null
                || this.vintageLateItemProgram == null || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) {
            draw.run();
            return;
        }
        this.celeritas$renderVintageItem(draw, this.vintageLateItemProgram, WorldRenderingPhase.ENTITIES, false);
    }

    public void renderVintageItemPickup(Runnable draw) {
        VintageStageProgram stage = this.isBeforeTranslucent
                ? this.vintageOpaqueParticleProgram != null ? this.vintageOpaqueParticleProgram : this.vintageLateItemProgram
                : this.vintageTranslucentParticleProgram;
        if (!this.isRenderingWorld || CommonShadowRenderer.ACTIVE || this.vintageActiveItemProgram != null
                || stage == null
                || !(this.vintageParticleCompatRenderingActive || this.vintageActiveParticleProgram != null)) {
            draw.run();
            return;
        }
        this.celeritas$renderVintageItem(draw, stage, WorldRenderingPhase.PARTICLES, true);
    }

    private void celeritas$renderVintageItem(Runnable draw, VintageStageProgram stage,
            WorldRenderingPhase phase, boolean particleParent) {
        int previousDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        WorldRenderingPhase previousPhase = this.getPhase();
        int previousEntity = CapturedRenderingState.INSTANCE.getCurrentRenderedEntity();
        int previousBlockEntity = CapturedRenderingState.INSTANCE.getCurrentRenderedBlockEntity();
        boolean alphaLocked = VintageAlphaTestStorage.isLocked();
        this.vintageActiveItemProgram = stage;
        try {
            if (particleParent) {
                if (this.vintageActiveParticleProgram != null) {
                    this.celeritas$restoreBlendOverrides(this.vintageActiveParticleProgram.blendOverride,
                            this.vintageActiveParticleProgram.bufferBlendOverrides);
                } else {
                    this.celeritas$restoreBlendOverrides(this.vintageParticleCompatBlendOverride,
                            this.vintageParticleCompatBufferBlendOverrides);
                }
            }
            CapturedRenderingState.INSTANCE.setCurrentEntity(0);
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(0);
            GbufferPrograms.runFallbackEntityListener();
            GbufferPrograms.runFallbackBlockEntityListener();
            this.celeritas$applySourceAlphaTestOverride();
            this.celeritas$bindVintageStage(stage, phase);
            draw.run();
        } finally {
            this.vintageActiveItemProgram = null;
            this.celeritas$unbindVintageStage(stage);
            if (!alphaLocked) VintageAlphaTestStorage.restore();
            CapturedRenderingState.INSTANCE.setCurrentEntity(previousEntity);
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousBlockEntity);
            this.setPhase(previousPhase);
            GbufferPrograms.runFallbackEntityListener();
            GbufferPrograms.runFallbackBlockEntityListener();
            GbufferPrograms.runPhaseChangeNotifier();
            if (particleParent) {
                if (this.vintageActiveParticleProgram != null) {
                    this.celeritas$applyBlendOverrides(this.vintageActiveParticleProgram.blendOverride,
                            this.vintageActiveParticleProgram.bufferBlendOverrides);
                } else {
                    this.celeritas$applyBlendOverrides(this.vintageParticleCompatBlendOverride,
                            this.vintageParticleCompatBufferBlendOverrides);
                }
                this.celeritas$restoreActiveVintageRenderProgram();
            }
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
        }
    }

    public int beginVintageItemGlintRendering() {
        if (CommonShadowRenderer.ACTIVE || !this.isRenderingWorld || this.vintageItemGlintProgram == null) {
            return -1;
        }

        if (!this.vintageSourceBlockEntityPrograms.isEmpty()) {
            if (!CeleritasVintage.options().advanced.useShaderBlockEntityPrograms) {
                return -1;
            }
        } else if (!CeleritasVintage.options().advanced.useShaderItemGlint
                || !(this.vintageActiveHandProgram != null || this.vintageHandCompatRenderingActive
                        || this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive
                        || this.vintageActiveItemProgram != null)) {
            return -1;
        }

        int previousAlphaState = VintageAlphaTestStorage.isLocked() ? 1 : 0;
        try {
            this.celeritas$restoreItemGlintParentBlend();
            VintageStageProgram stage = this.vintageItemGlintProgram;
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent;
            framebuffer.bind();
            this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
            this.celeritas$applySourceAlphaTestOverride();
            stage.program.use();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(stage.program);
            return previousAlphaState;
        } catch (RuntimeException | Error failure) {
            this.endVintageItemGlintRendering(previousAlphaState);
            throw failure;
        }
    }

    public void endVintageItemGlintRendering(int previousAlphaState) {
        if (previousAlphaState < 0) {
            return;
        }

        VintageStageProgram stage = this.vintageItemGlintProgram;
        this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        if (previousAlphaState == 0) {
            VintageAlphaTestStorage.restore();
        } else {
            VintageAlphaTestStorage.overrideOff(CeleritasVintage.options().advanced.useEntityStateOptimizations);
        }
        if (!this.vintageSourceBlockEntityPrograms.isEmpty()) {
            this.updateVintageBlockEntityUniforms();
        } else if (this.vintageActiveItemProgram != null) {
            this.celeritas$bindVintageStage(this.vintageActiveItemProgram, this.getPhase());
        } else if (this.vintageActiveHandProgram != null) {
            VintageStageProgram hand = this.vintageActiveHandProgram;
            (this.isBeforeTranslucent ? hand.framebufferBeforeTranslucent : hand.framebufferAfterTranslucent).bind();
            this.celeritas$applyBlendOverrides(hand.blendOverride, hand.bufferBlendOverrides);
            hand.program.use();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(hand.program);
        } else if (this.vintageHandCompatRenderingActive) {
            (this.isBeforeTranslucent ? this.vintageHandCompatFramebufferBeforeTranslucent
                    : this.vintageHandCompatFramebufferAfterTranslucent).bind();
            this.celeritas$applyBlendOverrides(this.vintageHandCompatBlendOverride,
                    this.vintageHandCompatBufferBlendOverrides);
            this.vintageHandCompatProgram.use();
            this.bindVintageEntityLightmap();
        } else {
            this.celeritas$resumeVintageEntityRendering();
        }
    }

    private void celeritas$restoreItemGlintParentBlend() {
        if (!this.vintageSourceBlockEntityPrograms.isEmpty()) {
            this.celeritas$restoreBlockEntityParentBlend();
        } else if (this.vintageActiveItemProgram != null) {
            this.celeritas$restoreBlendOverrides(this.vintageActiveItemProgram.blendOverride,
                    this.vintageActiveItemProgram.bufferBlendOverrides);
        } else if (this.vintageActiveHandProgram != null) {
            this.celeritas$restoreBlendOverrides(this.vintageActiveHandProgram.blendOverride,
                    this.vintageActiveHandProgram.bufferBlendOverrides);
        } else if (this.vintageHandCompatRenderingActive) {
            this.celeritas$restoreBlendOverrides(this.vintageHandCompatBlendOverride,
                    this.vintageHandCompatBufferBlendOverrides);
        } else if (this.vintageEntityCompatRenderingActive) {
            this.celeritas$restoreBlendOverrides(this.vintageEntityCompatBlendOverride,
                    this.vintageEntityCompatBufferBlendOverrides);
        } else if (this.vintageActiveEntity != null) {
            VintageStageProgram stage = this.vintageActiveEntity.stage;
            this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        }
    }

    public boolean beginVintageBlockEntityRendering() {
        if (CommonShadowRenderer.ACTIVE) {
            return this.celeritas$beginVintageShadowBlockRendering();
        }

        if (this.vintageBlockEntityCompatProgram == null) {
            return false;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageBlockEntityCompatFramebufferBeforeTranslucent
                : this.vintageBlockEntityCompatFramebufferAfterTranslucent;

        if (framebuffer == null) {
            return false;
        }

        this.removePhaseIfNeeded();
        framebuffer.bind();
        GbufferPrograms.beginBlockEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(this.vintageBlockEntityCompatBlendOverride, this.vintageBlockEntityCompatBufferBlendOverrides);
        this.vintageBlockEntityCompatProgram.use();
        this.bindVintageEntityLightmap();
        this.vintageBlockEntityCompatRenderingActive = true;
        return true;
    }

    private boolean celeritas$beginVintageShadowBlockRendering() {
        if (this.vintageShadowBlockProgram == null || this.vintageShadowBlockFramebuffer == null) {
            return false;
        }

        if (!this.vintageShadowBlockBridgeLogged) {
            IRIS_LOGGER.info("Using the shader pack shadow_block program for the 1.12 block-entity shadow bridge.");
            this.vintageShadowBlockBridgeLogged = true;
        }

        this.removePhaseIfNeeded();
        this.vintageShadowBlockFramebuffer.bind();
        GbufferPrograms.beginBlockEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(this.vintageShadowBlockBlendOverride, this.vintageShadowBlockBufferBlendOverrides);
        this.vintageShadowBlockProgram.use();
        this.bindVintageEntityLightmap();
        this.celeritas$pushVintageShadowBlockEntityCustomUniforms();
        this.vintageShadowBlockRenderingActive = true;
        return true;
    }

    public void endVintageBlockEntityRendering() {
        if (this.vintageShadowBlockRenderingActive) {
            Program.unbind();
            this.celeritas$restoreBlendOverrides(this.vintageShadowBlockBlendOverride, this.vintageShadowBlockBufferBlendOverrides);
            GbufferPrograms.endBlockEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            this.vintageShadowBlockRenderingActive = false;
            this.bindDefaultShadow();
            return;
        }

        if (!this.vintageBlockEntityCompatRenderingActive) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(this.vintageBlockEntityCompatBlendOverride, this.vintageBlockEntityCompatBufferBlendOverrides);
        GbufferPrograms.endBlockEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageBlockEntityCompatRenderingActive = false;
        this.bindDefault();
    }

    public void updateVintageBlockEntityUniforms() {
        if (this.vintageEntityEyesRenderingActive) {
            this.celeritas$bindVintageEntityEyesProgram();
            return;
        }

        if (this.vintageShadowBlockRenderingActive) {
            this.vintageShadowBlockFramebuffer.bind();
            this.celeritas$applyBlendOverrides(this.vintageShadowBlockBlendOverride, this.vintageShadowBlockBufferBlendOverrides);
            this.vintageShadowBlockProgram.use();
            this.bindVintageEntityLightmap();
            this.celeritas$pushVintageShadowBlockEntityCustomUniforms();
            return;
        }

        if (!this.vintageSourceBlockEntityPrograms.isEmpty()) {
            this.celeritas$bindVintageSourceBlockEntityProgram();
            return;
        }

        if (!this.vintageBlockEntityCompatRenderingActive || this.vintageBlockEntityCompatProgram == null) {
            return;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageBlockEntityCompatFramebufferBeforeTranslucent
                : this.vintageBlockEntityCompatFramebufferAfterTranslucent;

        if (framebuffer != null) {
            framebuffer.bind();
        }

        this.celeritas$applyBlendOverrides(this.vintageBlockEntityCompatBlendOverride, this.vintageBlockEntityCompatBufferBlendOverrides);
        this.vintageBlockEntityCompatProgram.use();
        this.bindVintageEntityLightmap();
    }

    public boolean beginVintageEndPortalRendering(TileEntityEndPortal portal) {
        int previousBlockEntityId = CapturedRenderingState.INSTANCE.getCurrentRenderedBlockEntity();
        int blockEntityId = 0;
        if (portal.getWorld() != null && portal.getPos() != null) {
            IBlockState state = portal.getWorld().getBlockState(portal.getPos());
            blockEntityId = Math.max(0, VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getInt(state));
        }
        CapturedRenderingState.INSTANCE.setCurrentBlockEntity(blockEntityId);

        if (CommonShadowRenderer.ACTIVE) {
            if (!this.vintageShadowBlockRenderingActive) {
                CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousBlockEntityId);
                return false;
            }
            GbufferPrograms.runFallbackBlockEntityListener();
            this.vintageEndPortalRenderingActive = true;
            return true;
        }

        if (!this.vintageBlockEntityCompatRenderingActive || this.vintageEndPortalProgram == null) {
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousBlockEntityId);
            return false;
        }

        this.celeritas$restoreBlendOverrides(
                this.vintageBlockEntityCompatBlendOverride,
                this.vintageBlockEntityCompatBufferBlendOverrides);
        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageEndPortalProgram.framebufferBeforeTranslucent
                : this.vintageEndPortalProgram.framebufferAfterTranslucent;
        framebuffer.bind();
        this.celeritas$applyBlendOverrides(
                this.vintageEndPortalProgram.blendOverride,
                this.vintageEndPortalProgram.bufferBlendOverrides);
        this.vintageEndPortalProgram.program.use();
        this.bindVintageEntityLightmap();
        this.customUniforms.push(this.vintageEndPortalProgram.program);
        this.vintageEndPortalRenderingActive = true;
        return true;
    }

    public void endVintageEndPortalRendering(int previousBlockEntityId) {
        if (!this.vintageEndPortalRenderingActive) {
            return;
        }

        CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousBlockEntityId);
        GbufferPrograms.runFallbackBlockEntityListener();
        this.vintageEndPortalRenderingActive = false;

        if (CommonShadowRenderer.ACTIVE) {
            return;
        }

        this.celeritas$restoreBlendOverrides(
                this.vintageEndPortalProgram.blendOverride,
                this.vintageEndPortalProgram.bufferBlendOverrides);
        this.updateVintageBlockEntityUniforms();
    }

    private void celeritas$pushVintageShadowBlockEntityCustomUniforms() {
        if (!CeleritasVintage.options().advanced.useEntityStateOptimizations) {
            this.customUniforms.push(this.vintageShadowBlockProgram);
            return;
        }

        int frame = SystemTimeUniforms.COUNTER.getAsInt();
        if (this.vintageShadowBlockEntityCustomUniformFrame == frame) {
            return;
        }

        this.vintageShadowBlockEntityCustomUniformFrame = frame;
        this.customUniforms.push(this.vintageShadowBlockProgram);
    }

    public boolean beginVintageParticleRendering() {
        return this.beginVintageParticleRendering(false);
    }

    public boolean supportsFbpPlacement() {
        return CeleritasVintage.options().advanced.useShaderFbpPlacement
                && this.vintageFbpPlacementProgram != null
                && this.vintageFbpTranslucentPlacementProgram != null
                && (this.shadowRenderTargets == null || this.vintageFbpShadowPlacementProgram != null);
    }

    public void renderFbpPlacement(IBlockState state, boolean translucent, Runnable draw) {
        boolean shadow = CommonShadowRenderer.ACTIVE;
        VintageStageProgram stage = shadow ? this.vintageFbpShadowPlacementProgram
                : translucent ? this.vintageFbpTranslucentPlacementProgram : this.vintageFbpPlacementProgram;
        WorldRenderingPhase previousPhase = this.getPhase();
        int previousId = CapturedRenderingState.INSTANCE.getCurrentRenderedBlockEntity();
        boolean alphaLocked = VintageAlphaTestStorage.isLocked();
        Program program = stage.program;
        int entityAttribute = GL20.glGetAttribLocation(program.getProgramId(), "mc_Entity");
        FloatBuffer previousEntityAttribute = null;
        boolean entityArrayEnabled = entityAttribute >= 0 && GL20.glGetVertexAttribi(entityAttribute, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0;
        if (entityAttribute >= 0) {
            GL20.glDisableVertexAttribArray(entityAttribute);
            previousEntityAttribute = BufferUtils.createFloatBuffer(4);
            GL20.glGetVertexAttribfv(entityAttribute, GL20.GL_CURRENT_VERTEX_ATTRIB, previousEntityAttribute);
            GL20.glVertexAttrib4f(entityAttribute, VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getInt(state), 0, 0, 0);
        }
        CapturedRenderingState.INSTANCE.setCurrentBlockEntity(Math.max(0,
                VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getInt(state)));
        try {
            this.removePhaseIfNeeded();
            this.setPhase(WorldRenderingPhase.BLOCK_ENTITIES);
            GbufferPrograms.runPhaseChangeNotifier();
            GbufferPrograms.runFallbackBlockEntityListener();
            this.celeritas$applySourceAlphaTestOverride();
            if (shadow) {
                stage.framebufferBeforeTranslucent.bind();
                this.celeritas$applyBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
                stage.program.use();
                this.customUniforms.push(stage.program);
            } else {
                this.celeritas$bindVintageStage(stage, WorldRenderingPhase.BLOCK_ENTITIES);
            }
            this.bindVintageEntityLightmap();
            draw.run();
        } finally {
            if (previousEntityAttribute != null) {
                GL20.glVertexAttrib4f(entityAttribute, previousEntityAttribute.get(0), previousEntityAttribute.get(1),
                        previousEntityAttribute.get(2), previousEntityAttribute.get(3));
                if (entityArrayEnabled) GL20.glEnableVertexAttribArray(entityAttribute);
            }
            Program.unbind();
            if (shadow) {
                this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
                this.bindDefaultShadow();
            } else {
                this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
                this.bindDefault();
            }
            if (alphaLocked) {
                VintageAlphaTestStorage.overrideOff(CeleritasVintage.options().advanced.useEntityStateOptimizations);
            } else {
                VintageAlphaTestStorage.restore();
            }
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousId);
            this.setPhase(previousPhase);
            GbufferPrograms.runFallbackBlockEntityListener();
            GbufferPrograms.runPhaseChangeNotifier();
        }
    }

    public void renderOpaqueFbpPlacements() {
        int frame = net.irisshaders.iris.uniforms.SystemTimeUniforms.COUNTER.getAsInt();
        if (this.isBeforeTranslucent && this.vintageFbpOpaqueFrame != frame) {
            this.vintageFbpOpaqueFrame = frame;
            FbpPlacementRenderer.render(this, false);
        }
    }

    @Override
    public void beginHand() {
        this.renderOpaqueFbpPlacements();
        super.beginHand();
    }

    @Override
    public void beginTranslucents() {
        if (this.isBeforeTranslucent) {
            this.renderOpaqueFbpPlacements();
            super.beginTranslucents();
            FbpPlacementRenderer.render(this, true);
        }
    }

    public boolean beginVintageParticleBatchRendering() {
        if (!this.isRenderingWorld || CommonShadowRenderer.ACTIVE
                || !CeleritasVintage.options().advanced.useShaderParticlePrograms
                || this.vintageActiveParticleProgram != null || this.vintageParticleCompatRenderingActive) {
            return false;
        }

        boolean active = this.beginVintageParticleRendering(true);
        if (active && !this.vintageParticleBatchBridgeLogged) {
            IRIS_LOGGER.info("Using the {} shader for deferred particle batch draws.",
                    this.vintageActiveParticleProgram != null ? "shader pack particle" : "legacy compatibility particle");
            this.vintageParticleBatchBridgeLogged = true;
        }
        return active;
    }

    public boolean beginVintageParticleRendering(boolean ordinaryParticles) {
        VintageStageProgram particleProgram = this.isBeforeTranslucent
                ? this.vintageOpaqueParticleProgram
                : this.vintageTranslucentParticleProgram;
        if (ordinaryParticles
                && CeleritasVintage.options().advanced.useShaderParticlePrograms
                && particleProgram != null
                && (!this.isBeforeTranslucent || CeleritasVintage.options().advanced.useShaderLegacyParticleOrder)) {
            this.removePhaseIfNeeded();
            if (this.celeritas$bindVintageStage(particleProgram, WorldRenderingPhase.PARTICLES)) {
                this.vintageActiveParticleProgram = particleProgram;
                return true;
            }
        }

        if (this.vintageParticleCompatProgram == null) {
            return false;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageParticleCompatFramebufferBeforeTranslucent
                : this.vintageParticleCompatFramebufferAfterTranslucent;

        if (framebuffer == null) {
            return false;
        }

        this.removePhaseIfNeeded();
        framebuffer.bind();
        this.setPhase(WorldRenderingPhase.PARTICLES);
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(this.vintageParticleCompatBlendOverride, this.vintageParticleCompatBufferBlendOverrides);
        this.vintageParticleCompatProgram.use();
        this.bindVintageEntityLightmap();
        this.vintageParticleCompatRenderingActive = true;
        return true;
    }

    public void endVintageParticleRendering() {
        if (this.vintageActiveParticleProgram != null) {
            this.celeritas$unbindVintageStage(this.vintageActiveParticleProgram);
            this.vintageActiveParticleProgram = null;
            this.setPhase(WorldRenderingPhase.NONE);
            GbufferPrograms.runPhaseChangeNotifier();
            this.bindDefault();
            return;
        }

        if (!this.vintageParticleCompatRenderingActive) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(this.vintageParticleCompatBlendOverride, this.vintageParticleCompatBufferBlendOverrides);
        this.setPhase(WorldRenderingPhase.NONE);
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageParticleCompatRenderingActive = false;
        this.bindDefault();
    }

    public ParticleRenderingSettings getPendingParticleOrder() {
        if (!this.isBeforeTranslucent || !CeleritasVintage.options().advanced.useShaderParticlePrograms
                || !CeleritasVintage.options().advanced.useShaderLegacyParticleOrder
                || (this.vintageParticleOrder == ParticleRenderingSettings.BEFORE && this.vintageOpaqueParticleProgram == null)) {
            return ParticleRenderingSettings.AFTER;
        }
        return this.vintageParticleOrder;
    }

    public boolean usesSplitHandRendering() {
        return this.vintageHandSolidProgram != null && this.vintageHandTranslucentProgram != null;
    }

    public boolean beginVintageHandRendering(VintageHandRenderer.Phase phase) {
        if (!this.vintageHandCompatBridgeLogged) {
            IRIS_LOGGER.info(this.usesSplitHandRendering()
                    ? "Using split solid and translucent first-person hand programs on 1.12."
                    : "Using the 1.12 legacy first-person hand compatibility shader bridge.");
            this.vintageHandCompatBridgeLogged = true;
        }

        if (this.usesSplitHandRendering()) {
            VintageStageProgram program = phase == VintageHandRenderer.Phase.SOLID
                    ? this.vintageHandSolidProgram
                    : phase == VintageHandRenderer.Phase.TRANSLUCENT
                            ? this.vintageHandTranslucentProgram
                            : null;
            if (program == null) {
                return false;
            }
            this.removePhaseIfNeeded();
            WorldRenderingPhase worldPhase = phase == VintageHandRenderer.Phase.SOLID
                    ? WorldRenderingPhase.HAND_SOLID
                    : WorldRenderingPhase.HAND_TRANSLUCENT;
            if (!this.celeritas$bindVintageStage(program, worldPhase)) {
                return false;
            }
            this.celeritas$applySourceAlphaTestOverride();
            this.vintageActiveHandProgram = program;
            if (program.tessellated) {
                VintageHandRenderer.setTessellationProgram(program.program.getProgramId());
            }
            this.celeritas$prepareVintageHandDepthState();
            return true;
        }

        if (this.vintageHandCompatProgram == null) {
            return false;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageHandCompatFramebufferBeforeTranslucent
                : this.vintageHandCompatFramebufferAfterTranslucent;
        if (framebuffer == null) {
            return false;
        }

        this.beginHand();
        this.removePhaseIfNeeded();
        framebuffer.bind();
        this.setPhase(this.isBeforeTranslucent ? WorldRenderingPhase.HAND_SOLID : WorldRenderingPhase.HAND_TRANSLUCENT);
        GbufferPrograms.runPhaseChangeNotifier();
        this.celeritas$applyBlendOverrides(this.vintageHandCompatBlendOverride, this.vintageHandCompatBufferBlendOverrides);
        this.vintageHandCompatProgram.use();
        this.bindVintageEntityLightmap();
        this.vintageHandCompatRenderingActive = true;
        this.celeritas$prepareVintageHandDepthState();
        return true;
    }

    private void celeritas$prepareVintageHandDepthState() {
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
    }

    public void endVintageHandRendering() {
        if (this.vintageActiveHandProgram != null) {
            VintageHandRenderer.setTessellationProgram(0);
            this.celeritas$unbindVintageStage(this.vintageActiveHandProgram);
            this.celeritas$restoreSourceAlphaTest();
            this.vintageActiveHandProgram = null;
            this.setPhase(WorldRenderingPhase.NONE);
            GbufferPrograms.runPhaseChangeNotifier();
            this.bindDefault();
            return;
        }

        if (!this.vintageHandCompatRenderingActive) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(this.vintageHandCompatBlendOverride, this.vintageHandCompatBufferBlendOverrides);
        this.setPhase(WorldRenderingPhase.NONE);
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageHandCompatRenderingActive = false;
        this.bindDefault();
    }

    public boolean beginVintageLineRendering() {
        if (this.vintageLineProgram == null) {
            return false;
        }

        GlFramebuffer framebuffer = this.isBeforeTranslucent
                ? this.vintageLineFramebufferBeforeTranslucent
                : this.vintageLineFramebufferAfterTranslucent;

        if (framebuffer == null) {
            return false;
        }

        this.removePhaseIfNeeded();
        framebuffer.bind();
        GbufferPrograms.beginOutline();
        GbufferPrograms.runPhaseChangeNotifier();
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        this.celeritas$applyBlendOverrides(this.vintageLineBlendOverride, this.vintageLineBufferBlendOverrides);
        this.vintageLineProgram.use();
        this.bindVintageEntityLightmap();
        this.customUniforms.push(this.vintageLineProgram);
        this.vintageLineRenderingActive = true;
        return true;
    }

    public void endVintageLineRendering() {
        if (!this.vintageLineRenderingActive) {
            return;
        }

        Program.unbind();
        this.celeritas$restoreBlendOverrides(this.vintageLineBlendOverride, this.vintageLineBufferBlendOverrides);
        GbufferPrograms.endOutline();
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageLineRenderingActive = false;
        this.bindDefault();
    }

    public boolean beginVintageCrystalBeamRendering() {
        boolean shadow = CommonShadowRenderer.ACTIVE;
        VintageStageProgram beam = this.vintageOpaqueEntity == null ? null : this.vintageOpaqueEntity.stage;
        if (shadow ? this.vintageShadowEntityProgram == null || this.vintageShadowEntityFramebuffer == null : beam == null) {
            return false;
        }

        this.vintageCrystalBeamHadEntityParent = this.vintageShadowEntityRenderingActive
                || this.vintageActiveEntity != null || this.vintageEntityCompatRenderingActive;
        this.vintageCrystalBeamShadowPass = shadow;
        if (this.vintageCrystalBeamHadEntityParent) {
            this.celeritas$suspendVintageEntityRendering();
        } else {
            this.removePhaseIfNeeded();
            GbufferPrograms.beginEntities();
            GbufferPrograms.runPhaseChangeNotifier();
        }
        Program program;
        if (shadow) {
            program = this.vintageShadowEntityProgram;
            this.vintageShadowEntityFramebuffer.bind();
            this.celeritas$applyBlendOverrides(this.vintageShadowEntityBlendOverride,
                    this.vintageShadowEntityBufferBlendOverrides);
        } else {
            program = beam.program;
            (this.isBeforeTranslucent ? beam.framebufferBeforeTranslucent : beam.framebufferAfterTranslucent).bind();
            this.celeritas$applyBlendOverrides(beam.blendOverride, beam.bufferBlendOverrides);
            this.celeritas$applySourceAlphaTestOverride();
        }
        program.use();
        this.bindVintageEntityLightmap();
        GbufferPrograms.runFallbackEntityListener();
        this.customUniforms.push(program);
        this.vintageCrystalBeamRenderingActive = true;
        return true;
    }

    public void endVintageCrystalBeamRendering() {
        if (!this.vintageCrystalBeamRenderingActive) {
            return;
        }

        Program.unbind();
        if (this.vintageCrystalBeamShadowPass) {
            this.celeritas$restoreBlendOverrides(this.vintageShadowEntityBlendOverride,
                    this.vintageShadowEntityBufferBlendOverrides);
        } else {
            VintageStageProgram beam = this.vintageOpaqueEntity.stage;
            this.celeritas$restoreBlendOverrides(beam.blendOverride, beam.bufferBlendOverrides);
            this.celeritas$restoreSourceAlphaTest();
        }
        this.vintageCrystalBeamRenderingActive = false;
        if (this.vintageCrystalBeamHadEntityParent) {
            this.celeritas$resumeVintageEntityRendering();
        } else {
            GbufferPrograms.endEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            if (this.vintageCrystalBeamShadowPass) {
                this.bindDefaultShadow();
            } else {
                this.celeritas$restoreActiveVintageRenderProgram();
            }
        }
        this.vintageCrystalBeamHadEntityParent = false;
        this.vintageCrystalBeamShadowPass = false;
    }

    private void celeritas$restoreActiveVintageRenderProgram() {
        if (this.vintageEntityEyesRenderingActive) {
            this.celeritas$bindVintageEntityEyesProgram();
            return;
        }

        if (this.vintageEntityCompatRenderingActive && this.vintageEntityCompatFramebuffer != null) {
            this.vintageEntityCompatFramebuffer.bind();
            this.vintageEntityCompatProgram.use();
            this.bindVintageEntityLightmap();
            return;
        }

        if (this.vintageActiveEntity != null) {
            VintageStageProgram stage = this.vintageActiveEntity.stage;
            (this.isBeforeTranslucent ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent).bind();
            stage.program.use();
            this.bindVintageEntityLightmap();
            this.celeritas$pushVintageEntityCustomUniforms(stage.program, false);
            GbufferPrograms.runFallbackEntityListener();
            return;
        }

        if (this.vintageBlockEntityCompatRenderingActive) {
            this.updateVintageBlockEntityUniforms();
            return;
        }

        if (this.vintageActiveItemProgram != null) {
            this.celeritas$bindVintageStage(this.vintageActiveItemProgram, this.getPhase());
            return;
        }

        if (this.vintageActiveParticleProgram != null) {
            VintageStageProgram stage = this.vintageActiveParticleProgram;
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? stage.framebufferBeforeTranslucent : stage.framebufferAfterTranslucent;
            framebuffer.bind();
            stage.program.use();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(stage.program);
            return;
        }

        if (this.vintageParticleCompatRenderingActive) {
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? this.vintageParticleCompatFramebufferBeforeTranslucent
                    : this.vintageParticleCompatFramebufferAfterTranslucent;

            if (framebuffer != null) {
                framebuffer.bind();
                this.vintageParticleCompatProgram.use();
                this.bindVintageEntityLightmap();
                return;
            }
        }

        if (this.vintageActiveHandProgram != null) {
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? this.vintageActiveHandProgram.framebufferBeforeTranslucent
                    : this.vintageActiveHandProgram.framebufferAfterTranslucent;
            framebuffer.bind();
            this.vintageActiveHandProgram.program.use();
            this.bindVintageEntityLightmap();
            this.customUniforms.push(this.vintageActiveHandProgram.program);
            return;
        }

        if (this.vintageHandCompatRenderingActive) {
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? this.vintageHandCompatFramebufferBeforeTranslucent
                    : this.vintageHandCompatFramebufferAfterTranslucent;

            if (framebuffer != null) {
                framebuffer.bind();
                this.vintageHandCompatProgram.use();
                this.bindVintageEntityLightmap();
                return;
            }
        }

        if (this.vintageLineRenderingActive) {
            GlFramebuffer framebuffer = this.isBeforeTranslucent
                    ? this.vintageLineFramebufferBeforeTranslucent
                    : this.vintageLineFramebufferAfterTranslucent;

            if (framebuffer != null) {
                framebuffer.bind();
                this.vintageLineProgram.use();
                this.bindVintageEntityLightmap();
                this.customUniforms.push(this.vintageLineProgram);
                return;
            }
        }

        this.bindDefault();
    }

    public void endVintageEntityRendering() {
        this.setVintageEntityEyesRendering(false);
        if (this.vintageShadowEntityRenderingActive) {
            Program.unbind();
            this.celeritas$restoreBlendOverrides(this.vintageShadowEntityBlendOverride, this.vintageShadowEntityBufferBlendOverrides);
            GbufferPrograms.endEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            this.vintageShadowEntityRenderingActive = false;
            this.bindDefaultShadow();
            return;
        }

        if (this.vintageEntityCompatRenderingActive) {
            Program.unbind();
            this.celeritas$restoreBlendOverrides(this.vintageEntityCompatBlendOverride, this.vintageEntityCompatBufferBlendOverrides);
            GbufferPrograms.endEntities();
            GbufferPrograms.runPhaseChangeNotifier();
            this.vintageEntityCompatRenderingActive = false;
            this.bindDefault();
            return;
        }

        if (this.vintageActiveEntity == null) {
            return;
        }

        Program.unbind();
        VintageStageProgram stage = this.vintageActiveEntity.stage;
        this.celeritas$restoreBlendOverrides(stage.blendOverride, stage.bufferBlendOverrides);
        this.celeritas$restoreSourceAlphaTest();

        GbufferPrograms.endEntities();
        GbufferPrograms.runPhaseChangeNotifier();
        this.vintageActiveEntity = null;
        this.bindDefault();
    }

    @Override
    protected ShaderKey[] getShaderKeyValues() {
        // Terrain/entity shader replacement needs a 1.12 MCShaderInstance bridge first.
        return NO_SHADER_KEYS;
    }

    @Override
    protected CompletableFuture<MCShaderInstance> createShader(String name, Executor syncExecutor, ProgramSource source, ProgramId programId,
            AlphaTest fallbackAlpha, MCVertexFormat vertexFormat, FogMode fogMode, boolean isIntensity, boolean isFullbright, boolean isGlint, boolean isText)
            throws IOException {
        throw new UnsupportedOperationException("1.12 MCShaderInstance creation is not implemented yet");
    }

    @Override
    protected MCShaderInstance createFallbackShader(String name, ShaderKey key) throws IOException {
        throw new UnsupportedOperationException("1.12 fallback MCShaderInstance creation is not implemented yet");
    }

    @Override
    protected MCShaderInstance createFallbackShadowShader(String name, ShaderKey key) throws IOException {
        throw new UnsupportedOperationException("1.12 fallback shadow MCShaderInstance creation is not implemented yet");
    }

    @Override
    protected CompletableFuture<MCShaderInstance> createShadowShader(String name, Executor syncExecutor, ProgramSource source, ProgramId programId,
            AlphaTest fallbackAlpha, MCVertexFormat vertexFormat, boolean isIntensity, boolean isFullbright, boolean isText) throws IOException {
        throw new UnsupportedOperationException("1.12 shadow MCShaderInstance creation is not implemented yet");
    }

    @Override
    public RenderTargetStateListener getRenderTargetStateListener() {
        return this;
    }

    @Override
    public void destroy() {
        FbpPlacementRenderer.clear();
        this.celeritas$deleteVintageStage(this.vintageSkyBasicProgram);
        this.celeritas$deleteVintageStage(this.vintageSkyTexturedProgram);
        this.celeritas$deleteVintageStage(this.vintageCloudProgram);
        this.celeritas$deleteVintageStage(this.vintageWeatherProgram);
        this.celeritas$deleteVintageStage(this.vintageDamagedBlockProgram);
        this.celeritas$deleteVintageStage(this.vintageEntityEyesProgram);
        this.celeritas$deleteVintageStage(this.vintageHandSolidProgram);
        this.celeritas$deleteVintageStage(this.vintageHandTranslucentProgram);
        this.celeritas$deleteVintageStage(this.vintageEndPortalProgram);
        this.celeritas$deleteVintageStage(this.vintageSourceBlockEntityProgram);
        this.celeritas$deleteVintageStage(this.vintageTranslucentBlockEntityProgram);
        this.celeritas$deleteVintageStage(this.vintageFastBlockEntityProgram);
        this.celeritas$deleteVintageStage(this.vintageFastTranslucentBlockEntityProgram);
        this.vintageFastBlockEntityProgram = null;
        this.vintageFastTranslucentBlockEntityProgram = null;
        this.vintageActiveFastBlockEntityProgram = null;
        if (this.vintageFastShadowBlockProgram != null) {
            this.vintageFastShadowBlockProgram.delete();
            this.vintageFastShadowBlockProgram = null;
        }
        if (this.vintageFastBlockEntityIdBuffer != 0) {
            GL15.glDeleteBuffers(this.vintageFastBlockEntityIdBuffer);
            this.vintageFastBlockEntityIdBuffer = 0;
        }
        this.celeritas$deleteVintageStage(this.vintageBeaconBeamProgram);
        this.celeritas$deleteVintageStage(this.vintageItemGlintProgram);
        this.celeritas$deleteVintageStage(this.vintageLateItemProgram);
        this.celeritas$deleteVintageStage(this.vintageTranslucentParticleProgram);
        this.celeritas$deleteVintageStage(this.vintageOpaqueParticleProgram);
        this.celeritas$deleteVintageStage(this.vintageFbpPlacementProgram);
        this.celeritas$deleteVintageStage(this.vintageFbpTranslucentPlacementProgram);
        this.celeritas$deleteVintageStage(this.vintageFbpShadowPlacementProgram);
        this.vintageSkyBasicProgram = null;
        this.vintageSkyTexturedProgram = null;
        this.vintageCloudProgram = null;
        this.vintageWeatherProgram = null;
        this.vintageEntityEyesProgram = null;
        this.vintageEntityEyesRenderingActive = false;
        if (this.vintageActiveHandProgram != null) {
            VintageHandRenderer.setTessellationProgram(0);
        }
        org.taumc.celeritas.impl.shaders.HandPatchDraw.destroy();
        this.vintageHandSolidProgram = null;
        this.vintageHandTranslucentProgram = null;
        this.vintageActiveHandProgram = null;
        this.vintageEndPortalProgram = null;
        this.vintageSourceBlockEntityProgram = null;
        this.vintageTranslucentBlockEntityProgram = null;
        this.vintageBeaconBeamProgram = null;
        this.vintageItemGlintProgram = null;
        this.vintageLateItemProgram = null;
        this.vintageWorldLastRendering = false;
        this.vintageActiveItemProgram = null;
        this.vintageTranslucentParticleProgram = null;
        this.vintageOpaqueParticleProgram = null;
        this.vintageFbpPlacementProgram = null;
        this.vintageFbpTranslucentPlacementProgram = null;
        this.vintageFbpShadowPlacementProgram = null;
        this.vintageActiveParticleProgram = null;
        this.vintageSourceBlockEntityPrograms.clear();

        this.vintageActiveEntity = null;
        if (this.vintageOpaqueEntity != null) {
            this.celeritas$deleteVintageStage(this.vintageOpaqueEntity.stage);
            this.vintageOpaqueEntity = null;
        }
        if (this.vintageTranslucentEntity != null) {
            this.celeritas$deleteVintageStage(this.vintageTranslucentEntity.stage);
            this.vintageTranslucentEntity = null;
        }
        if (this.vintageEntityOutlineProgram != null) {
            this.vintageEntityOutlineProgram.delete();
            this.vintageEntityOutlineProgram = null;
        }

        if (this.vintageLightningProgram != null) {
            this.vintageLightningProgram.delete();
            this.vintageLightningProgram = null;
        }

        if (this.vintageEntityCompatProgram != null) {
            this.vintageEntityCompatProgram.delete();
            this.vintageEntityCompatProgram = null;
        }

        if (this.vintageBlockEntityCompatProgram != null) {
            this.vintageBlockEntityCompatProgram.delete();
            this.vintageBlockEntityCompatProgram = null;
        }

        if (this.vintageShadowEntityProgram != null) {
            this.vintageShadowEntityProgram.delete();
            this.vintageShadowEntityProgram = null;
        }

        if (this.vintageShadowLightningProgram != null) {
            this.vintageShadowLightningProgram.delete();
            this.vintageShadowLightningProgram = null;
        }

        if (this.vintageShadowBlockProgram != null) {
            this.vintageShadowBlockProgram.delete();
            this.vintageShadowBlockProgram = null;
        }

        if (this.vintageParticleCompatProgram != null) {
            this.vintageParticleCompatProgram.delete();
            this.vintageParticleCompatProgram = null;
        }

        if (this.vintageHandCompatProgram != null) {
            this.vintageHandCompatProgram.delete();
            this.vintageHandCompatProgram = null;
        }

        if (this.vintageLineProgram != null) {
            this.vintageLineProgram.delete();
            this.vintageLineProgram = null;
        }

        super.destroy();
    }

    private void celeritas$deleteVintageStage(@Nullable VintageStageProgram stage) {
        if (stage != null) {
            stage.program.delete();
        }
    }
}
