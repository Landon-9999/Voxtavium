package org.taumc.celeritas.impl.gui;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.config.ConfigPaths;
import org.taumc.celeritas.impl.render.light.DynamicLightFrame;
import org.taumc.celeritas.impl.gui.options.TextProvider;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.PlatformUtil;

public class SodiumGameOptions {
    public final QualitySettings quality = new QualitySettings();
    public final AdvancedSettings advanced = new AdvancedSettings();
    public final PerformanceSettings performance = new PerformanceSettings();
    public final OverlaySettings overlay = new OverlaySettings();
    public final List<String> favoriteOptions = new ArrayList<>(List.of(
            "minecraft:vsync", "minecraft:max_frame_rate", "minecraft:render_distance",
            "minecraft:fullscreen", "minecraft:gui_scale"));
    public final Map<String, ShaderFavorite> favoriteShaderOptions = new HashMap<>();
    private boolean readOnly;
    private Path configPath;
    private static final Gson GSON;

    public static final class ShaderFavorite {
        public final String name;
        public final String tooltip;

        public ShaderFavorite(String name, String tooltip) {
            this.name = name;
            this.tooltip = tooltip;
        }
    }

    public static SodiumGameOptions defaults() {
        SodiumGameOptions options = new SodiumGameOptions();
        options.configPath = ConfigPaths.resolve(PlatformUtil.getConfigDir().toPath(), ConfigPaths.OPTIONS_FILE);
        return options;
    }

    public static SodiumGameOptions load() {
        return load(ConfigPaths.OPTIONS_FILE);
    }

    public static SodiumGameOptions load(String name) {
        Path path = ConfigPaths.resolve(PlatformUtil.getConfigDir().toPath(), name);
        boolean resaveConfig = true;
        SodiumGameOptions config;
        if (Files.exists(path)) {
            try (FileReader reader = new FileReader(path.toFile())) {
                config = readConfig(reader);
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

    /** Voxtavium-authored grouped config migration (LGPL-3.0-only). */
    static SodiumGameOptions readConfig(Reader reader) {
        JsonElement json = new JsonParser().parse(reader);
        if (json.isJsonObject()) {
            migrateGroupedSettings(json.getAsJsonObject());
        }
        return GSON.fromJson(json, SodiumGameOptions.class);
    }

    /** Voxtavium-authored grouped config migration (LGPL-3.0-only). */
    private static void migrateGroupedSettings(JsonObject json) {
        JsonObject quality = getSettingsSection(json, "quality");
        if (quality != null) {
            JsonElement terrainLighting = quality.remove("dynamic_terrain_lighting");
            if (!quality.has("dynamic_lighting") && terrainLighting != null) {
                quality.add("dynamic_lighting", terrainLighting);
            }
        }

        JsonObject performance = getSettingsSection(json, "performance");
        if (performance != null) {
            collapseEnabledGroup(performance, "use_item_performance",
                    "use_standard_item_rendering", "use_bulk_item_rendering", "use_fast_item_vertex_colors",
                    "use_fast_enchantment_glint_rendering", "use_cached_enchantment_glint_geometry",
                    "use_retained_enchantment_glint_geometry");
            collapseEnabledGroup(performance, "use_render_pass_optimizations",
                    "use_render_pass_optimization", "use_render_pass_consolidation");
        }

        JsonObject advanced = getSettingsSection(json, "advanced");
        if (advanced != null) {
            collapseEnabledGroup(advanced, "use_entity_state_optimizations",
                    "use_entity_shader_state_cache", "use_entity_render_state_batching");
            collapseEnabledGroup(advanced, "use_block_entity_optimizations",
                    "use_block_entity_state_cache", "use_block_entity_frustum_culling", "use_sign_text_cache");
            collapseEnabledGroup(advanced, "use_spawner_preview_optimizations",
                    "use_spawner_preview_culling", "suppress_spawner_preview_glint", "suppress_spawner_preview_shadows");
            collapseEnabledGroup(advanced, "use_entity_optimizations",
                    "use_model_part_transform_optimizations", "use_srp_gpu_batching", "use_srp_rigid_cache",
                    "use_additional_srp_model_batching", "use_srp_persistent_uploads", "use_rigid_pose_ring",
                    "use_srp_shader_batching", "use_srp_shader_geometry_cache");
            if (!advanced.has("emissive_texture_mode")
                    && (advanced.has("use_vanilla_emissive_items") || advanced.has("use_shader_emissive_textures"))) {
                boolean vanilla = legacyEnabled(advanced, "use_vanilla_emissive_items", true);
                boolean labPbr = legacyEnabled(advanced, "use_shader_emissive_textures", false);
                EmissiveTextureMode mode = labPbr
                        ? (vanilla ? EmissiveTextureMode.BOTH : EmissiveTextureMode.LABPBR)
                        : (vanilla ? EmissiveTextureMode.VANILLA : EmissiveTextureMode.OFF);
                advanced.addProperty("emissive_texture_mode", mode.name());
            }
        }
    }

    /** Voxtavium-authored grouped config migration (LGPL-3.0-only). */
    private static JsonObject getSettingsSection(JsonObject json, String name) {
        JsonElement section = json.get(name);
        if (section == null) {
            return null;
        }
        if (!section.isJsonObject()) {
            throw new JsonSyntaxException("Expected " + name + " settings to be an object");
        }
        return section.getAsJsonObject();
    }

    /** Voxtavium-authored grouped config migration (LGPL-3.0-only). */
    private static void collapseEnabledGroup(JsonObject settings, String key, String... legacyKeys) {
        if (settings.has(key)) {
            return;
        }
        for (String legacyKey : legacyKeys) {
            if (!legacyEnabled(settings, legacyKey, true)) {
                settings.addProperty(key, false);
                return;
            }
        }
        settings.addProperty(key, true);
    }

    /** Voxtavium-authored grouped config migration (LGPL-3.0-only). */
    private static boolean legacyEnabled(JsonObject settings, String key, boolean defaultValue) {
        JsonElement value = settings.get(key);
        return value == null || value.isJsonNull() ? defaultValue : GSON.fromJson(value, boolean.class);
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
        this.performance.backgroundFpsLimit = Math.clamp(this.performance.backgroundFpsLimit, 0, 120);
        this.quality.fovEffects = Math.clamp(this.quality.fovEffects, 0, 100);
        this.quality.dynamicLightLimit = DynamicLightFrame.clampLightLimit(this.quality.dynamicLightLimit);
        this.quality.cloudHeightOffset = Math.clamp(this.quality.cloudHeightOffset, -128, 256);
        this.quality.terrainFogDistanceReduction = Math.clamp(this.quality.terrainFogDistanceReduction, 0, 99);
        if (this.advanced.entityEmissiveMode == null) {
            this.advanced.entityEmissiveMode = EntityEmissiveMode.BRIGHT;
        }
        if (this.performance.leafFaceCullingMode == null) {
            this.performance.leafFaceCullingMode = LeafFaceCullingMode.OFF;
        }
        if (this.quality.antiAliasing == null) {
            this.quality.antiAliasing = AntiAliasingMode.OFF;
        }
        if (this.overlay.fpsMode == null) {
            this.overlay.fpsMode = FpsOverlayMode.OFF;
        }
        if (this.overlay.fpsPosition == null) {
            this.overlay.fpsPosition = FpsOverlayPosition.TOP_LEFT;
        }
        this.overlay.refreshInterval = Math.clamp(this.overlay.refreshInterval, 250, 2000);
        this.overlay.scale = Math.clamp(this.overlay.scale, 50, 200);
    }

    static {
        GSON = (new GsonBuilder()).setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).setPrettyPrinting().excludeFieldsWithModifiers(new int[]{2}).create();
    }

    /* Voxtavium additions: LGPL-3.0-only. */
    public static final class Defaults {
        public static final int CHUNK_BUILDER_THREADS = 0;
        public static final int CPU_RENDER_AHEAD_LIMIT = 3;

        private Defaults() {
        }
    }

    public static class PerformanceSettings {
        public int chunkBuilderThreads = Defaults.CHUNK_BUILDER_THREADS;
        public int backgroundFpsLimit = 30;
        @SerializedName("always_defer_chunk_updates_v2")
        public boolean alwaysDeferChunkUpdates = true;
        public boolean animateOnlyVisibleTextures = true;
        public boolean useEntityCulling = true;
        public boolean useFogOcclusion = false;
        public boolean useCameraSectionOcclusion = true;
        public boolean useBlockFaceCulling = true;
        public LeafFaceCullingMode leafFaceCullingMode = LeafFaceCullingMode.OFF;
        public boolean useCompactVertexFormat = false;
        public boolean useItemPerformance = true;
        @SerializedName("use_translucent_face_sorting_v2")
        public boolean useTranslucentFaceSorting = true;
        public boolean useRenderPassOptimizations = true;
        public AsyncOcclusionMode asyncOcclusionMode;

        public int applyBackgroundFpsLimit(int currentLimit, boolean focused) {
            if (PlatformUtil.THALLIUM_GAMESCOPE || focused || this.backgroundFpsLimit <= 0) return currentLimit;
            return Math.min(currentLimit, this.backgroundFpsLimit);
        }

        public PerformanceSettings() {
            this.asyncOcclusionMode = AsyncOcclusionMode.ONLY_SHADOW;
        }
    }

    public static class AdvancedSettings {
        private static final int MIN_CPU_RENDER_AHEAD_LIMIT = 0;
        private static final int MAX_CPU_RENDER_AHEAD_LIMIT = 9;
        public int cpuRenderAheadLimit = Defaults.CPU_RENDER_AHEAD_LIMIT;
        public boolean useFastShaderSamplerBinding = true;
        public boolean useDirectShaderLightmapBinding = true;
        public boolean useCachedShaderBlendState = true;
        public boolean useEntityStateOptimizations = true;
        public boolean useVanillaEntityFog = true;
        public boolean useEntityOptimizations = true;
        public boolean useSrpDisplayListTracking = true;
        public boolean useBlockEntityOptimizations = true;
        public boolean useSpawnerPreviewOptimizations = true;
        public int spawnerPreviewDistance = 32;
        public boolean useFbpPlacementLighting = true;
        public boolean useParticleCulling = true;
        public boolean useFastParticleRendering = true;
        public boolean useParticleLightCache = true;
        public boolean enablePbrTerrainTextures = true;
        public boolean useShadowFallbackFramebuffer = true;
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
        public boolean useAggressiveShadowCasterCulling = false;
        public boolean useShaderBlockEntityPrograms = true;
        public boolean useShaderTickUniforms = true;
        public boolean useShaderEntitySkylight = true;
        public boolean useShaderTranslucentBlockEntities = true;
        public boolean useShaderFastBlockEntities = true;
        public boolean useShaderItemGlint = true;
        public boolean useShaderLateItems = true;
        public boolean useShaderSkyAlphaTest = true;
        public boolean useShaderCameraClipping = true;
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
        public EmissiveTextureMode emissiveTextureMode = EmissiveTextureMode.OFF;
        public EntityEmissiveMode entityEmissiveMode = EntityEmissiveMode.BRIGHT;
        public boolean useShaderFancyLeaves = true;
        public boolean useShadowBeamSuppression = true;
        public boolean useFlatOcclusionTraversal = true;
        public boolean useOptimizedTerrainBatching = true;
        public boolean useRLFoliageCompatibility = true;
        public boolean useRLFoliageShaderMaterials = true;
        public boolean useShaderHandDepth = true;
        public boolean useSourceShaderAlphaTest = true;
        public boolean useCpuCameraMatrices = true;

        public static int clampCpuRenderAheadLimit(int value) {
            return Math.max(MIN_CPU_RENDER_AHEAD_LIMIT, Math.min(MAX_CPU_RENDER_AHEAD_LIMIT, value));
        }
    }

    public static class QualitySettings {
        public AntiAliasingMode antiAliasing = AntiAliasingMode.OFF;
        public int fovEffects = 100;
        public int chunkFadeInDuration = 0;
        public int legacyBiomeBlendRadius = 0;
        public GraphicsQuality weatherQuality;
        public boolean enableVignette;
        public boolean smoothEntityLighting = false;
        public boolean dynamicLighting = false;
        public int dynamicLightLimit = DynamicLightFrame.DEFAULT_LIGHT_LIMIT;
        public boolean dynamicLightNonItemSources = true;
        public boolean useSmoothSky;
        public int cloudHeightOffset = 0;
        public boolean terrainFog = true;
        public int terrainFogDistanceReduction = 0;
        public boolean useFastCloudCache;
        public boolean preserveModdedFluidMaterials = true;
        public boolean useProviderShaderDimensions = true;

        public QualitySettings() {
            this.weatherQuality = SodiumGameOptions.GraphicsQuality.DEFAULT;
            this.enableVignette = true;
            this.useSmoothSky = false;
            this.useFastCloudCache = true;
        }

        public float applyFovEffects(float modifier) {
            return this.fovEffects == 100 ? modifier : 1.0F + (modifier - 1.0F) * (this.fovEffects * 0.01F);
        }

        public float getCloudHeight(float providerHeight) {
            return providerHeight + this.cloudHeightOffset;
        }

        public float getTerrainFogScale() {
            return (100 - this.terrainFogDistanceReduction) * 0.01F;
        }
    }

    public static class OverlaySettings {
        public FpsOverlayMode fpsMode = FpsOverlayMode.OFF;
        public FpsOverlayPosition fpsPosition = FpsOverlayPosition.TOP_LEFT;
        public int refreshInterval = 500;
        public int scale = 100;
        public boolean background = true;
    }

    public enum LeafFaceCullingMode {
        OFF,
        SMART,
        AGGRESSIVE
    }

    public enum AntiAliasingMode {
        OFF,
        FXAA
    }

    public enum FpsOverlayMode {
        OFF,
        SIMPLE,
        DETAILED
    }

    public enum FpsOverlayPosition {
        TOP_LEFT(false, false),
        TOP_RIGHT(true, false),
        BOTTOM_LEFT(false, true),
        BOTTOM_RIGHT(true, true);

        private final boolean right;
        private final boolean bottom;

        FpsOverlayPosition(boolean right, boolean bottom) {
            this.right = right;
            this.bottom = bottom;
        }

        public int x(int screenWidth, int overlayWidth) {
            return Math.max(0, this.right ? screenWidth - overlayWidth : 0);
        }

        public int y(int screenHeight, int overlayHeight) {
            return Math.max(0, this.bottom ? screenHeight - overlayHeight : 0);
        }
    }

    public enum EntityEmissiveMode {
        BRIGHT,
        DULL
    }

    public enum EmissiveTextureMode {
        OFF,
        VANILLA,
        LABPBR,
        BOTH;

        /** Voxtavium-authored mode predicates (LGPL-3.0-only). */
        public boolean usesVanillaTextures() {
            return this == VANILLA || this == BOTH;
        }

        /** Voxtavium-authored mode predicates (LGPL-3.0-only). */
        public boolean usesLabPbrTextures() {
            return this == LABPBR || this == BOTH;
        }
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
