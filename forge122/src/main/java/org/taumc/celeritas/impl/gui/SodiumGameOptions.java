package org.taumc.celeritas.impl.gui;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.config.ConfigMigrator;
import org.taumc.celeritas.impl.gui.options.TextProvider;
import org.taumc.celeritas.impl.util.ComponentUtil;

public class SodiumGameOptions {
    private static final String DEFAULT_FILE_NAME = "celeritas-options.json";
    public final QualitySettings quality = new QualitySettings();
    public final AdvancedSettings advanced = new AdvancedSettings();
    public final PerformanceSettings performance = new PerformanceSettings();
    public final NotificationSettings notifications = new NotificationSettings();
    private boolean readOnly;
    private Path configPath;
    private static final Gson GSON;

    public static SodiumGameOptions defaults() {
        SodiumGameOptions options = new SodiumGameOptions();
        options.configPath = getConfigPath("celeritas-options.json");
        return options;
    }

    public static SodiumGameOptions load() {
        return load("celeritas-options.json");
    }

    public static SodiumGameOptions load(String name) {
        Path path = getConfigPath(name);
        boolean resaveConfig = true;
        SodiumGameOptions config;
        if (Files.exists(path)) {
            try (FileReader reader = new FileReader(path.toFile())) {
                config = GSON.fromJson(reader, SodiumGameOptions.class);
            } catch (IOException e) {
                throw new RuntimeException("Could not parse config", e);
            } catch (JsonSyntaxException e) {
                CeleritasVintage.logger().error("Could not parse config, will fallback to default settings", e);
                config = new SodiumGameOptions();
                resaveConfig = false;
            }
        } else {
            config = new SodiumGameOptions();
        }

        config.configPath = path;
        config.notifications.forceDisableDonationPrompts = false;
        config.normalize();

        try {
            if (resaveConfig) {
                config.writeChanges();
            }

            return config;
        } catch (IOException e) {
            throw new RuntimeException("Couldn't update config file", e);
        }
    }

    private static Path getConfigPath(String name) {
        return ConfigMigrator.handleConfigMigration(name);
    }

    /** @deprecated */
    @Deprecated
    public void writeChanges() throws IOException {
        writeToDisk(this);
    }

    public static void writeToDisk(SodiumGameOptions config) throws IOException {
        if (config.isReadOnly()) {
            throw new IllegalStateException("Config file is read-only");
        } else {
            config.normalize();
            Path dir = config.configPath.getParent();
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            } else if (!Files.isDirectory(dir)) {
                throw new IOException("Not a directory: " + dir);
            }

            Path tempPath = config.configPath.resolveSibling(config.configPath.getFileName() + ".tmp");
            Files.writeString(tempPath, GSON.toJson(config));
            Files.move(tempPath, config.configPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public boolean isReadOnly() {
        return this.readOnly;
    }

    public void setReadOnly() {
        this.readOnly = true;
    }

    public String getFileName() {
        return this.configPath.getFileName().toString();
    }

    private void normalize() {
        this.advanced.cpuRenderAheadLimit = AdvancedSettings.clampCpuRenderAheadLimit(this.advanced.cpuRenderAheadLimit);
        this.advanced.setSrpGpuBatching(this.advanced.isSrpGpuBatchingEnabled());
        this.advanced.setSrpPersistentUploads(this.advanced.isSrpPersistentUploadsEnabled());
    }

    static {
        GSON = (new GsonBuilder()).setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).setPrettyPrinting().excludeFieldsWithModifiers(new int[]{2}).create();
    }

    public static class PerformanceSettings {
        public int chunkBuilderThreads = 0;
        @SerializedName("always_defer_chunk_updates_v2")
        public boolean alwaysDeferChunkUpdates = true;
        public boolean animateOnlyVisibleTextures = true;
        public boolean useEntityCulling = true;
        public boolean useFogOcclusion = false;
        public boolean useCameraSectionOcclusion = true;
        public boolean useBlockFaceCulling = true;
        public boolean useLeafFaceCulling = true;
        public boolean useCompactVertexFormat = false;
        public boolean useFastEnchantmentGlintRendering = true;
        public boolean useCachedEnchantmentGlintGeometry = true;
        public boolean useRetainedEnchantmentGlintGeometry = true;
        public boolean useFastItemVertexColors = true;
        public boolean useBulkItemRendering = true;
        public boolean useStandardItemRendering = true;
        @SerializedName("use_translucent_face_sorting_v2")
        public boolean useTranslucentFaceSorting = true;
        public boolean useRenderPassOptimization = true;
        public boolean useRenderPassConsolidation = true;
        public AsyncOcclusionMode asyncOcclusionMode;

        public PerformanceSettings() {
            this.asyncOcclusionMode = AsyncOcclusionMode.ONLY_SHADOW;
        }
    }

    public static class AdvancedSettings {
        private static final int MIN_CPU_RENDER_AHEAD_LIMIT = 0;
        private static final int MAX_CPU_RENDER_AHEAD_LIMIT = 9;
        public int cpuRenderAheadLimit = 3;
        public boolean useFastShaderSamplerBinding = false;
        public boolean useDirectShaderLightmapBinding = true;
        public boolean useCachedShaderBlendState = true;
        public boolean useEntityShaderStateCache = true;
        public boolean useEntityRenderStateBatching = true;
        public boolean useVanillaEntityFog = true;
        public boolean useModelPartTransformOptimizations = false;
        public boolean useSrpGpuBatching = false;
        public boolean useSrpShaderBatching = false;
        public boolean useSrpShaderGeometryCache = true;
        public boolean useSrpRigidCache = false;
        public boolean useRigidPoseRing = false;

        public boolean useAdditionalSrpModelBatching = false;
        public boolean useSrpPersistentUploads = true;
        public boolean useSrpDisplayListTracking = true;
        public boolean useBlockEntityStateCache = true;
        public boolean useBlockEntityFrustumCulling = true;
        public boolean useSpawnerPreviewCulling = true;
        public int spawnerPreviewDistance = 32;
        public boolean suppressSpawnerPreviewGlint = true;
        public boolean suppressSpawnerPreviewShadows = true;
        public boolean useSignTextCache = true;
        public boolean useFbpPlacementLighting = true;
        public boolean useParticleCulling = true;
        public boolean useFastParticleRendering = true;
        public boolean useParticleLightCache = true;
        public boolean enablePbrTerrainTextures = true;
        public boolean useShadowFrustumCache = true;
        public boolean useShadowFallbackFramebuffer = true;
        public boolean useShadowTerrainBackfaceCulling = false;
        public boolean useShaderShadowTerrainPhase = true;
        public boolean useShaderStainedGlassAliases = true;
        public boolean useShaderUnmappedBlockIds = true;
        public boolean useShaderTranslucentTerrainState = true;
        public boolean useShaderModernLightMap = true;
        public boolean useShaderTextureSamplerRename = true;
        public boolean useShaderEntityIdCompatibility = true;
        public boolean preserveShaderTextureChannels = true;
        public boolean useShaderFinalCopy = true;
        public boolean allowIncompatibleShaderPacks = false;
        public boolean useRenderedCameraShadowOrigins = true;
        public boolean useRenderedCameraMatrixNormalization = true;
        public boolean useShadowCameraSnapping = true;
        public boolean useModernShadowDepthRange = true;
        public boolean useSoftShaderTerrainReload = true;
        public boolean useShaderPackZipCache = true;
        public boolean useSeparateShaderTerrainCulling = true;
        public boolean useLightOnlyBlockEntityShadows = true;
        public boolean useShaderBlockEntityPrograms = true;
        public boolean useShaderTickUniforms = true;
        public boolean useShaderEntitySkylight = true;
        public boolean useShaderTranslucentBlockEntities = true;
        public boolean useShaderFastBlockEntities = true;
        public boolean useShaderItemGlint = true;
        public boolean useShaderLateItems = true;
        public boolean useShaderSkyAlphaTest = true;
        public boolean useShaderCameraClipping = true;
        public boolean useDistantHorizonsStableProjection = true;
        public boolean useShaderParticlePrograms = true;
        public boolean useShaderLegacyParticleOrder = true;
        public boolean useShaderFbpPlacement = true;
        public boolean useShaderFbpVertexAttributes = true;
        public boolean useShaderHandMaterials = true;
        public boolean useShaderEntityMaterialIsolation = true;
        public boolean useShaderEntityPbrTextures = true;
        public boolean useShaderEntityTangents = true;
        public boolean useFastEntityRenderShaders = true;
        public boolean useShaderItemTangents = true;
        public boolean useShaderEmissiveTextures = false;
        public boolean useVanillaEmissiveItems = true;
        public boolean useShaderFancyLeaves = true;
        public boolean useShadowBeamSuppression = true;
        public boolean useShadowOcclusionCulling = true;
        public boolean useFlatOcclusionTraversal = false;
        public boolean useOptimizedTerrainBatching = false;
        public boolean useSeparateTranslucentSortResults = false;
        public boolean useRLFoliageCompatibility = true;
        public boolean useRLFoliageShaderMaterials = true;
        public boolean useDistantHorizonsCompatibility = true;
        public boolean useShaderHandDepth = true;
        public boolean useSourceShaderAlphaTest = true;
        public boolean useCpuCameraMatrices = false;

        public boolean isSrpGpuBatchingEnabled() {
            return this.useSrpGpuBatching && this.useSrpRigidCache && this.useAdditionalSrpModelBatching;
        }

        public void setSrpGpuBatching(boolean enabled) {
            this.useSrpGpuBatching = enabled;
            this.useSrpRigidCache = enabled;
            this.useAdditionalSrpModelBatching = enabled;
        }

        public boolean isSrpPersistentUploadsEnabled() {
            return this.useSrpPersistentUploads && this.useRigidPoseRing;
        }

        public void setSrpPersistentUploads(boolean enabled) {
            this.useSrpPersistentUploads = enabled;
            this.useRigidPoseRing = enabled;
        }

        public static int clampCpuRenderAheadLimit(int value) {
            return Math.max(MIN_CPU_RENDER_AHEAD_LIMIT, Math.min(MAX_CPU_RENDER_AHEAD_LIMIT, value));
        }
    }

    public static class QualitySettings {
        public int chunkFadeInDuration = 0;
        public int legacyBiomeBlendRadius = 0;
        public GraphicsQuality weatherQuality;
        public GraphicsQuality leavesQuality;
        public boolean enableVignette;
        public boolean useSmoothSky;
        public boolean useFastCloudCache;
        public boolean detectShaderClouds;
        public boolean preserveModdedFluidMaterials = true;
        public boolean useProviderShaderDimensions = true;
        @SerializedName(value = "use_nether_shaders_for_underneath", alternate = {"use_nether_shaders_for_no_sky_dimensions"})
        public boolean useNetherShadersForUnderneath = true;

        public QualitySettings() {
            this.weatherQuality = SodiumGameOptions.GraphicsQuality.DEFAULT;
            this.leavesQuality = SodiumGameOptions.GraphicsQuality.DEFAULT;
            this.enableVignette = true;
            this.useSmoothSky = true;
            this.useFastCloudCache = true;
            this.detectShaderClouds = true;
        }
    }

    public static class NotificationSettings {
        public boolean forceDisableDonationPrompts = false;
        public boolean hasClearedDonationButton = false;
        public boolean hasSeenDonationPrompt = false;
    }

    public enum GraphicsQuality implements TextProvider {
        DEFAULT("generator.default"),
        FANCY("options.clouds.fancy"),
        FAST("options.clouds.fast");

        private final ITextComponent name;

        GraphicsQuality(String name) {
            this.name = ComponentUtil.translatable(name);
        }

        public ITextComponent getLocalizedName() {
            return this.name;
        }

        public boolean isFancy(boolean fancyGraphics) {
            return this == FANCY || this == DEFAULT && fancyGraphics;
        }

        public boolean isFancy() {
            return this.isFancy(Minecraft.getMinecraft().gameSettings.fancyGraphics);
        }
    }
}
