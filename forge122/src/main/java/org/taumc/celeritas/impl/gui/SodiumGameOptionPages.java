package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.text.ITextComponent;
import net.minecraftforge.fml.common.Loader;
import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.lwjgl.glfw.GLFW;
import org.taumc.celeritas.api.options.named.*;
import org.taumc.celeritas.api.options.structure.*;
import org.taumc.celeritas.impl.compat.modernui.MuiGuiScaleHook;
import org.taumc.celeritas.api.options.control.ControlValueFormatter;
import org.taumc.celeritas.api.options.control.CyclingControl;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.control.TickBoxControl;
import org.taumc.celeritas.api.options.storage.MinecraftOptionsStorage;
import org.taumc.celeritas.impl.compat.betterbiomeblend.BetterBiomeBlendCompat;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderCompat;
import org.taumc.celeritas.impl.gui.options.storage.SodiumOptionsStorage;
import net.minecraft.client.*;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.util.ArrayList;
import java.util.List;

public class SodiumGameOptionPages {
    private static final SodiumOptionsStorage sodiumOpts = new SodiumOptionsStorage();
    private static final MinecraftOptionsStorage vanillaOpts = new MinecraftOptionsStorage();
    private static final OptionStorage<Void> betterBiomeBlendOpts = new OptionStorage<Void>() {
        @Override
        public Void getData() {
            return null;
        }

        @Override
        public void save() {
            BetterBiomeBlendCompat.save();
        }
    };

    private static int computeMaxRangeForRenderDistance(@SuppressWarnings("SameParameterValue") int injectedRenderDistance) {
        return injectedRenderDistance;
    }

    public static OptionPage general() {
        List<OptionGroup> groups = new ArrayList<>();
        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.RENDERING)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.RENDER_DISTANCE)
                        .setName(ComponentUtil.literal(I18n.format("options.renderDistance")))
                        .setTooltip(ComponentUtil.translatable("sodium.options.view_distance.tooltip"))
                        .setControl(option -> new SliderControl(option, 2, computeMaxRangeForRenderDistance(32), 1, ControlValueFormatter.translateVariable("options.chunks")))
                        .setBinding((options, value) -> options.renderDistanceChunks = value, options -> options.renderDistanceChunks)
                        .setImpact(OptionImpact.HIGH)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.BRIGHTNESS)
                        .setName(ComponentUtil.translatable("options.gamma"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.brightness.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 100, 1, ControlValueFormatter.brightness()))
                        .setBinding((opts, value) -> opts.gammaSetting = (float) (value * 0.01D), (opts) -> (int) (opts.gammaSetting / 0.01D))
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.WINDOW)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.GUI_SCALE)
                        .setName(ComponentUtil.translatable("options.guiScale"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.gui_scale.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, MuiGuiScaleHook.getMaxGuiScale(), 1, ControlValueFormatter.guiScale()))
                        .setBinding((opts, value) -> {
                            opts.guiScale = value;

                            Minecraft mc = Minecraft.getMinecraft();
                            mc.resize(mc.displayWidth, mc.displayHeight);
                        }, opts -> opts.guiScale)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, vanillaOpts)
                        .setId(StandardOptions.Option.FULLSCREEN)
                        .setName(ComponentUtil.translatable("options.fullscreen"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.fullscreen.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> {
                            opts.fullScreen = value;

                            Minecraft client = Minecraft.getMinecraft();

                            if (client.isFullScreen() != opts.fullScreen) {
                                client.toggleFullscreen();

                                // The client might not be able to enter full-screen mode
                                opts.fullScreen = client.isFullScreen();
                            }
                        }, (opts) -> opts.fullScreen)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, vanillaOpts)
                        .setId(StandardOptions.Option.VSYNC)
                        .setName(ComponentUtil.translatable("options.vsync"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.v_sync.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> {
                            opts.enableVsync = value;
                            GLFW.glfwSwapInterval(opts.enableVsync ? 1 : 0);
                        }, opts -> opts.enableVsync)
                        .setImpact(OptionImpact.VARIES)
                        .build())
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.MAX_FRAMERATE)
                        .setName(ComponentUtil.translatable("options.framerateLimit"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.fps_limit.tooltip"))
                        .setControl(option -> new SliderControl(option, 10, 260, 10, ControlValueFormatter.fpsLimit()))
                        .setBinding((opts, value) -> opts.limitFramerate = value, opts -> opts.limitFramerate)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.INDICATORS)
                .add(OptionImpl.createBuilder(boolean.class, vanillaOpts)
                        .setId(StandardOptions.Option.VIEW_BOBBING)
                        .setName(ComponentUtil.translatable("options.viewBobbing"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.view_bobbing.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.viewBobbing = value, opts -> opts.viewBobbing)
                        .build())
                .add(OptionImpl.createBuilder(AttackIndicator.class, vanillaOpts)
                        .setId(StandardOptions.Option.ATTACK_INDICATOR)
                        .setName(ComponentUtil.translatable("options.attackIndicator"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.attack_indicator.tooltip"))
                        .setControl(opts -> new CyclingControl<>(opts, AttackIndicator.class, new ITextComponent[] {
                                ComponentUtil.translatable(AttackIndicator.OFF.getTranslationKey()),
                                ComponentUtil.translatable(AttackIndicator.CROSSHAIR.getTranslationKey()),
                                ComponentUtil.translatable(AttackIndicator.HOTBAR.getTranslationKey()) }))
                        .setBinding((opts, value) -> opts.attackIndicator = value.getId(), (opts) -> AttackIndicator.byId(opts.attackIndicator))
                        .build())
                .build());

        return new OptionPage(ComponentUtil.translatable("stat.generalButton"), ImmutableList.copyOf(groups));
    }

    public static OptionPage quality() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.GRAPHICS)
                .add(OptionImpl.createBuilder(GraphicsStatus.class, vanillaOpts)
                        .setId(StandardOptions.Option.GRAPHICS_MODE)
                        .setName(ComponentUtil.translatable("options.graphics"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.graphics_quality.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, GraphicsStatus.class, new ITextComponent[] {
                                ComponentUtil.translatable(GraphicsStatus.FAST.getTranslationKey()),
                                ComponentUtil.translatable(GraphicsStatus.FANCY.getTranslationKey()) }))
                        .setBinding((opts, value) -> opts.fancyGraphics = value.getValue(), opts -> GraphicsStatus.fromBoolean(opts.fancyGraphics))
                        .setImpact(OptionImpact.HIGH)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.DETAILS)
                .add(OptionImpl.createBuilder(CloudStatus.class, vanillaOpts)
                        .setId(StandardOptions.Option.CLOUDS)
                        .setName(ComponentUtil.translatable("options.renderClouds"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.clouds_quality.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, CloudStatus.class, new ITextComponent[] {
                                ComponentUtil.translatable(CloudStatus.OFF.getTranslationKey()),
                                ComponentUtil.translatable(CloudStatus.FAST.getTranslationKey()),
                                ComponentUtil.translatable(CloudStatus.FANCY.getTranslationKey()) }))
                        .setBinding((opts, value) -> {
                            opts.clouds = value.getId();
                        }, opts -> {
                            return CloudStatus.byId(opts.clouds);
                        })
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.GraphicsQuality.class, sodiumOpts)
                        .setId(StandardOptions.Option.WEATHER)
                        .setName(ComponentUtil.translatable("soundCategory.weather"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.weather_quality.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.GraphicsQuality.class))
                        .setBinding((opts, value) -> opts.quality.weatherQuality = value, opts -> opts.quality.weatherQuality)
                        .setImpact(OptionImpact.MEDIUM)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SMOOTH_SKY)
                        .setName(ComponentUtil.translatable("celeritas.options.smooth_sky.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.smooth_sky.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.useSmoothSky = value,
                                opts -> opts.quality.useSmoothSky)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(ParticleMode.class, vanillaOpts)
                        .setId(StandardOptions.Option.PARTICLES)
                        .setName(ComponentUtil.translatable("options.particles"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.particle_quality.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, ParticleMode.class, new ITextComponent[] {
                                ComponentUtil.translatable(ParticleMode.ALL.getTranslationKey()),
                                ComponentUtil.translatable(ParticleMode.DECREASED.getTranslationKey()),
                                ComponentUtil.translatable(ParticleMode.MINIMAL.getTranslationKey()) }))
                        .setBinding((opts, value) -> opts.particleSetting = value.ordinal(), (opts) -> ParticleMode.byId(opts.particleSetting))
                        .setImpact(OptionImpact.MEDIUM)
                        .build())
                .add(OptionImpl.createBuilder(SmoothLighting.class, vanillaOpts)
                        .setId(StandardOptions.Option.SMOOTH_LIGHT)
                        .setName(ComponentUtil.translatable("options.ao"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.smooth_lighting.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SmoothLighting.class, new ITextComponent[] {
                                ComponentUtil.translatable(SmoothLighting.OFF.getTranslationKey()),
                                ComponentUtil.translatable(SmoothLighting.MINIMAL.getTranslationKey()),
                                ComponentUtil.translatable(SmoothLighting.MAXIMUM.getTranslationKey()) }))
                        .setBinding((opts, value) -> opts.ambientOcclusion = value.getId(), opts -> SmoothLighting.byId(opts.ambientOcclusion))
                        .setImpact(OptionImpact.LOW)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .addConditionally(BetterBiomeBlendCompat.isLoaded(), () ->
                        OptionImpl.createBuilder(int.class, betterBiomeBlendOpts)
                                .setId(StandardOptions.Option.BIOME_BLEND)
                                .setName(ComponentUtil.translatable("sodium.options.biome_blend.name"))
                                .setTooltip(ComponentUtil.translatable("sodium.options.biome_blend.tooltip"))
                                .setControl(option -> new SliderControl(option, 0, 14, 1, ControlValueFormatter.biomeBlend()))
                                .setBinding((unused, value) -> BetterBiomeBlendCompat.setBlendRadius(value),
                                        unused -> BetterBiomeBlendCompat.getBlendRadius())
                                .setImpact(OptionImpact.HIGH)
                                .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                                .build())
                .add(OptionImpl.createBuilder(boolean.class, vanillaOpts)
                        .setId(StandardOptions.Option.ENTITY_SHADOWS)
                        .setName(ComponentUtil.translatable("options.entityShadows"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.entity_shadows.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.entityShadows = value, opts -> opts.entityShadows)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.VIGNETTE)
                        .setName(ComponentUtil.translatable("sodium.options.vignette.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.vignette.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.enableVignette = value, opts -> opts.quality.enableVignette)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .build());


        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.MIPMAPS)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.MIPMAP_LEVEL)
                        .setName(ComponentUtil.translatable("options.mipmapLevels"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.mipmap_levels.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 4, 1, ControlValueFormatter.multiplier()))
                        .setBinding((opts, value) -> opts.mipmapLevels = value, opts -> opts.mipmapLevels)
                        .setImpact(OptionImpact.MEDIUM)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.SORTING)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.TRANSLUCENT_FACE_SORTING)
                        .setName(ComponentUtil.translatable("sodium.options.translucent_face_sorting.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.translucent_face_sorting.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.performance.useTranslucentFaceSorting = value, opts -> opts.performance.useTranslucentFaceSorting)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        return new OptionPage(ComponentUtil.translatable("sodium.options.pages.quality"), ImmutableList.copyOf(groups));
    }

    public static OptionPage performance() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.CHUNK_UPDATES)
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.CHUNK_UPDATE_THREADS)
                        .setName(ComponentUtil.translatable("sodium.options.chunk_update_threads.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.chunk_update_threads.tooltip"))
                        .setControl(o -> new SliderControl(o, 0, ChunkBuilder.getMaxThreadCount(), 1, ControlValueFormatter.quantityOrDisabled("threads", "Default")))
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.performance.chunkBuilderThreads = value, opts -> opts.performance.chunkBuilderThreads)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DEFFER_CHUNK_UPDATES)
                        .setName(ComponentUtil.translatable("sodium.options.always_defer_chunk_updates.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.always_defer_chunk_updates.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.performance.alwaysDeferChunkUpdates = value, opts -> opts.performance.alwaysDeferChunkUpdates)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_UPDATE)
                        .build())
                .build()
        );

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.RENDERING_CULLING)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.BLOCK_FACE_CULLING)
                        .setName(ComponentUtil.translatable("sodium.options.use_block_face_culling.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.use_block_face_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useBlockFaceCulling = value, opts -> opts.performance.useBlockFaceCulling)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.LEAF_FACE_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.leaf_face_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.leaf_face_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useLeafFaceCulling = value,
                                opts -> opts.performance.useLeafFaceCulling)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.CAMERA_SECTION_OCCLUSION)
                        .setName(ComponentUtil.translatable("celeritas.options.camera_section_occlusion.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.camera_section_occlusion.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.performance.useCameraSectionOcclusion = value,
                                opts -> opts.performance.useCameraSectionOcclusion)
                        .setImpact(OptionImpact.HIGH)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_CULLING)
                        .setName(ComponentUtil.translatable("sodium.options.use_entity_culling.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.use_entity_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useEntityCulling = value, opts -> opts.performance.useEntityCulling)
                        .build()
                )
                .add(OptionImpl.createBuilder(AsyncOcclusionMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.ASYNC_GRAPH_SEARCH)
                        .setName(ComponentUtil.translatable("celeritas.options.async_graph_search.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.async_graph_search.tooltip"))
                        .setControl(o -> new CyclingControl<>(o, AsyncOcclusionMode.class, new ITextComponent[] {
                                ComponentUtil.literal("Off"),
                                ComponentUtil.literal("Only Shadows"),
                                ComponentUtil.literal("Everything") }))
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.asyncOcclusionMode = value, opts -> opts.performance.asyncOcclusionMode)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.RENDERING_OPTIMIZATIONS)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.COMPACT_VERTEX_FORMAT)
                        .setName(ComponentUtil.translatable("sodium.options.use_compact_vertex_format.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.use_compact_vertex_format.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> {
                            opts.performance.useCompactVertexFormat = value;
                        }, opts -> opts.performance.useCompactVertexFormat)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ANIMATE_VISIBLE_TEXTURES)
                        .setName(ComponentUtil.translatable("sodium.options.animate_only_visible_textures.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.animate_only_visible_textures.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.performance.animateOnlyVisibleTextures = value, opts -> opts.performance.animateOnlyVisibleTextures)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_UPDATE)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.RENDER_PASS_CONSOLIDATION)
                        .setName(ComponentUtil.translatable("celeritas.options.use_render_pass_consolidation.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.use_render_pass_consolidation.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.performance.useRenderPassConsolidation = value, opts -> opts.performance.useRenderPassConsolidation)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.RENDER_PASS_OPTIMIZATION)
                        .setName(ComponentUtil.translatable("celeritas.options.use_render_pass_optimization.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.use_render_pass_optimization.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.performance.useRenderPassOptimization = value, opts -> opts.performance.useRenderPassOptimization)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        return new OptionPage(ComponentUtil.translatable("sodium.options.pages.performance"), ImmutableList.copyOf(groups));
    }

    public static OptionPage advanced() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.CPU_SAVING)
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.CPU_FRAMES_AHEAD)
                        .setName(ComponentUtil.translatable("sodium.options.cpu_render_ahead_limit.name"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.cpu_render_ahead_limit.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 9, 1, ControlValueFormatter.translateVariable("sodium.options.cpu_render_ahead_limit.value")))
                        .setBinding((opts, value) -> opts.advanced.cpuRenderAheadLimit = value, opts -> opts.advanced.cpuRenderAheadLimit)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.CPU_CAMERA_MATRICES)
                        .setName(ComponentUtil.translatable("celeritas.options.cpu_camera_matrices.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.cpu_camera_matrices.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useCpuCameraMatrices = value,
                                opts -> opts.advanced.useCpuCameraMatrices)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.SHADER_OPTIMIZATIONS)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_SHADER_SAMPLER_BINDING)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_shader_sampler_binding.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_shader_sampler_binding.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useFastShaderSamplerBinding = value,
                                opts -> opts.advanced.useFastShaderSamplerBinding)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DIRECT_SHADER_LIGHTMAP_BINDING)
                        .setName(ComponentUtil.translatable("celeritas.options.direct_shader_lightmap_binding.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.direct_shader_lightmap_binding.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useDirectShaderLightmapBinding = value,
                                opts -> opts.advanced.useDirectShaderLightmapBinding)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.CACHED_SHADER_BLEND_STATE)
                        .setName(ComponentUtil.translatable("celeritas.options.cached_shader_blend_state.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.cached_shader_blend_state.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useCachedShaderBlendState = value,
                                opts -> opts.advanced.useCachedShaderBlendState)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PBR_TERRAIN_TEXTURES)
                        .setName(ComponentUtil.translatable("celeritas.options.pbr_terrain_textures.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.pbr_terrain_textures.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.enablePbrTerrainTextures = value,
                                opts -> opts.advanced.enablePbrTerrainTextures)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        return new OptionPage(ComponentUtil.translatable("sodium.options.pages.advanced"), ImmutableList.copyOf(groups));
    }

    public static OptionPage experimental() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.EXPERIMENTAL_RENDERING)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SOFT_SHADER_TERRAIN_RELOAD)
                        .setName(ComponentUtil.translatable("celeritas.options.soft_shader_terrain_reload.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.soft_shader_terrain_reload.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSoftShaderTerrainReload = value,
                                opts -> opts.advanced.useSoftShaderTerrainReload)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_PACK_ZIP_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_pack_zip_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_pack_zip_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useShaderPackZipCache = value,
                                opts -> opts.advanced.useShaderPackZipCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SEPARATE_SHADER_TERRAIN_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.separate_shader_terrain_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.separate_shader_terrain_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSeparateShaderTerrainCulling = value,
                                opts -> opts.advanced.useSeparateShaderTerrainCulling)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.LIGHT_ONLY_BLOCK_ENTITY_SHADOWS)
                        .setName(ComponentUtil.translatable("celeritas.options.light_only_block_entity_shadows.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.light_only_block_entity_shadows.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.advanced.useLightOnlyBlockEntityShadows = value,
                                opts -> opts.advanced.useLightOnlyBlockEntityShadows)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_BLOCK_ENTITY_PROGRAMS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_block_entity_programs.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_block_entity_programs.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useShaderBlockEntityPrograms = value,
                                opts -> opts.advanced.useShaderBlockEntityPrograms)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_TICK_UNIFORMS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_tick_uniforms.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_tick_uniforms.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderTickUniforms = value,
                                opts -> opts.advanced.useShaderTickUniforms)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_FINAL_COPY)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_final_copy.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_final_copy.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderFinalCopy = value,
                                opts -> opts.advanced.useShaderFinalCopy)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_TEXTURE_SAMPLER_RENAME)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_texture_sampler_rename.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_texture_sampler_rename.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderTextureSamplerRename = value,
                                opts -> opts.advanced.useShaderTextureSamplerRename)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ENTITY_ID_COMPATIBILITY)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_entity_id_compatibility.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_entity_id_compatibility.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEntityIdCompatibility = value,
                                opts -> opts.advanced.useShaderEntityIdCompatibility)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PRESERVE_SHADER_TEXTURE_CHANNELS)
                        .setName(ComponentUtil.translatable("celeritas.options.preserve_shader_texture_channels.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.preserve_shader_texture_channels.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.preserveShaderTextureChannels = value,
                                opts -> opts.advanced.preserveShaderTextureChannels)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_MODERN_LIGHT_MAP)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_modern_light_map.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_modern_light_map.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderModernLightMap = value,
                                opts -> opts.advanced.useShaderModernLightMap)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_STAINED_GLASS_ALIASES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_stained_glass_aliases.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_stained_glass_aliases.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderStainedGlassAliases = value,
                                opts -> opts.advanced.useShaderStainedGlassAliases)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_UNMAPPED_BLOCK_IDS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_unmapped_block_ids.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_unmapped_block_ids.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderUnmappedBlockIds = value,
                                opts -> opts.advanced.useShaderUnmappedBlockIds)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_TRANSLUCENT_TERRAIN_STATE)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_translucent_terrain_state.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_translucent_terrain_state.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderTranslucentTerrainState = value,
                                opts -> opts.advanced.useShaderTranslucentTerrainState)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_SHADOW_TERRAIN_PHASE)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_shadow_terrain_phase.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_shadow_terrain_phase.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderShadowTerrainPhase = value,
                                opts -> opts.advanced.useShaderShadowTerrainPhase)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ENTITY_SKYLIGHT)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_entity_skylight.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_entity_skylight.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEntitySkylight = value,
                                opts -> opts.advanced.useShaderEntitySkylight)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_TRANSLUCENT_BLOCK_ENTITIES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_translucent_block_entities.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_translucent_block_entities.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.advanced.useShaderTranslucentBlockEntities = value,
                                opts -> opts.advanced.useShaderTranslucentBlockEntities)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_FAST_BLOCK_ENTITIES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_fast_block_entities.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_fast_block_entities.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useShaderFastBlockEntities = value,
                                opts -> opts.advanced.useShaderFastBlockEntities)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ITEM_GLINT)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_item_glint.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_item_glint.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.advanced.useShaderItemGlint = value,
                                opts -> opts.advanced.useShaderItemGlint)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_LATE_ITEMS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_late_items.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_late_items.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderLateItems = value,
                                opts -> opts.advanced.useShaderLateItems)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_CAMERA_CLIPPING)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_camera_clipping.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_camera_clipping.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderCameraClipping = value,
                                opts -> opts.advanced.useShaderCameraClipping)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DH_STABLE_PROJECTION)
                        .setName(ComponentUtil.translatable("celeritas.options.dh_stable_projection.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.dh_stable_projection.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useDistantHorizonsStableProjection = value,
                                opts -> opts.advanced.useDistantHorizonsStableProjection)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_SKY_ALPHA_TEST)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_sky_alpha_test.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_sky_alpha_test.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderSkyAlphaTest = value,
                                opts -> opts.advanced.useShaderSkyAlphaTest)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_PARTICLE_PROGRAMS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_particle_programs.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_particle_programs.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderParticlePrograms = value,
                                opts -> opts.advanced.useShaderParticlePrograms)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_LEGACY_PARTICLE_ORDER)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_legacy_particle_order.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_legacy_particle_order.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderLegacyParticleOrder = value,
                                opts -> opts.advanced.useShaderLegacyParticleOrder)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_FBP_PLACEMENT)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_fbp_placement.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_fbp_placement.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderFbpPlacement = value,
                                opts -> opts.advanced.useShaderFbpPlacement)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_FBP_VERTEX_ATTRIBUTES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_fbp_vertex_attributes.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_fbp_vertex_attributes.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderFbpVertexAttributes = value,
                                opts -> opts.advanced.useShaderFbpVertexAttributes)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_HAND_MATERIALS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_hand_materials.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_hand_materials.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderHandMaterials = value,
                                opts -> opts.advanced.useShaderHandMaterials)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ENTITY_MATERIAL_ISOLATION)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_entity_material_isolation.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_entity_material_isolation.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEntityMaterialIsolation = value,
                                opts -> opts.advanced.useShaderEntityMaterialIsolation)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ENTITY_TANGENTS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_entity_tangents.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_entity_tangents.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEntityTangents = value,
                                opts -> opts.advanced.useShaderEntityTangents)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_ENTITY_RENDER_SHADERS)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_entity_render_shaders.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_entity_render_shaders.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setEnabled(FastEntityRenderCompat.isPresent())
                        .setBinding((opts, value) -> opts.advanced.useFastEntityRenderShaders = value,
                                opts -> opts.advanced.useFastEntityRenderShaders)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ITEM_TANGENTS)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_item_tangents.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_item_tangents.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderItemTangents = value,
                                opts -> opts.advanced.useShaderItemTangents)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_ENTITY_PBR_TEXTURES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_entity_pbr_textures.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_entity_pbr_textures.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEntityPbrTextures = value,
                                opts -> opts.advanced.useShaderEntityPbrTextures)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_EMISSIVE_TEXTURES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_emissive_textures.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_emissive_textures.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderEmissiveTextures = value,
                                opts -> opts.advanced.useShaderEmissiveTextures)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.VANILLA_EMISSIVE_ITEMS)
                        .setName(ComponentUtil.translatable("celeritas.options.vanilla_emissive_items.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.vanilla_emissive_items.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useVanillaEmissiveItems = value,
                                opts -> opts.advanced.useVanillaEmissiveItems)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADER_FANCY_LEAVES)
                        .setName(ComponentUtil.translatable("celeritas.options.shader_fancy_leaves.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shader_fancy_leaves.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShaderFancyLeaves = value,
                                opts -> opts.advanced.useShaderFancyLeaves)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_BEAM_SUPPRESSION)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_beam_suppression.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_beam_suppression.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.advanced.useShadowBeamSuppression = value,
                                opts -> opts.advanced.useShadowBeamSuppression)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_OCCLUSION_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_occlusion_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_occlusion_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShadowOcclusionCulling = value,
                                opts -> opts.advanced.useShadowOcclusionCulling)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FLAT_OCCLUSION_TRAVERSAL)
                        .setName(ComponentUtil.translatable("celeritas.options.flat_occlusion_traversal.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.flat_occlusion_traversal.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useFlatOcclusionTraversal = value,
                                opts -> opts.advanced.useFlatOcclusionTraversal)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.OPTIMIZED_TERRAIN_BATCHING)
                        .setName(ComponentUtil.translatable("celeritas.options.optimized_terrain_batching.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.optimized_terrain_batching.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useOptimizedTerrainBatching = value,
                                opts -> opts.advanced.useOptimizedTerrainBatching)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SEPARATE_TRANSLUCENT_SORT_RESULTS)
                        .setName(ComponentUtil.translatable("celeritas.options.separate_translucent_sort_results.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.separate_translucent_sort_results.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSeparateTranslucentSortResults = value,
                                opts -> opts.advanced.useSeparateTranslucentSortResults)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_ENCHANTMENT_GLINT_RENDERING)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_enchantment_glint_rendering.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_enchantment_glint_rendering.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.performance.useFastEnchantmentGlintRendering = value,
                                opts -> opts.performance.useFastEnchantmentGlintRendering)
                        .build()
                )
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.CACHED_ENCHANTMENT_GLINT_GEOMETRY)
                        .setName(ComponentUtil.translatable("celeritas.options.cached_enchantment_glint_geometry.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.cached_enchantment_glint_geometry.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useCachedEnchantmentGlintGeometry = value,
                                opts -> opts.performance.useCachedEnchantmentGlintGeometry)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.RETAINED_ENCHANTMENT_GLINT_GEOMETRY)
                        .setName(ComponentUtil.translatable("celeritas.options.retained_enchantment_glint_geometry.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.retained_enchantment_glint_geometry.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.performance.useRetainedEnchantmentGlintGeometry = value,
                                opts -> opts.performance.useRetainedEnchantmentGlintGeometry)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.STANDARD_ITEM_RENDERING)
                        .setName(ComponentUtil.translatable("celeritas.options.standard_item_rendering.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.standard_item_rendering.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useStandardItemRendering = value,
                                opts -> opts.performance.useStandardItemRendering)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.BULK_ITEM_RENDERING)
                        .setName(ComponentUtil.translatable("celeritas.options.bulk_item_rendering.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.bulk_item_rendering.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useBulkItemRendering = value,
                                opts -> opts.performance.useBulkItemRendering)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_ITEM_VERTEX_COLORS)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_item_vertex_colors.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_item_vertex_colors.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.performance.useFastItemVertexColors = value,
                                opts -> opts.performance.useFastItemVertexColors)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_PARTICLE_RENDERING)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_particle_rendering.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_particle_rendering.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useFastParticleRendering = value,
                                opts -> opts.advanced.useFastParticleRendering)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PARTICLE_LIGHT_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.particle_light_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.particle_light_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useParticleLightCache = value,
                                opts -> opts.advanced.useParticleLightCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FBP_PLACEMENT_LIGHTING)
                        .setName(ComponentUtil.translatable("celeritas.options.fbp_placement_lighting.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fbp_placement_lighting.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useFbpPlacementLighting = value,
                                opts -> opts.advanced.useFbpPlacementLighting)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PARTICLE_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.particle_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.particle_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useParticleCulling = value,
                                opts -> opts.advanced.useParticleCulling)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.EXPERIMENTAL_CACHES)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_CLOUD_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_cloud_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_cloud_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.useFastCloudCache = value,
                                opts -> opts.quality.useFastCloudCache)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_SHADER_STATE_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.entity_shader_state_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.entity_shader_state_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useEntityShaderStateCache = value,
                                opts -> opts.advanced.useEntityShaderStateCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_RENDER_STATE_BATCHING)
                        .setName(ComponentUtil.translatable("celeritas.options.entity_render_state_batching.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.entity_render_state_batching.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useEntityRenderStateBatching = value,
                                opts -> opts.advanced.useEntityRenderStateBatching)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.MODEL_PART_TRANSFORMS)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.model_part_transforms.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.model_part_transforms.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useModelPartTransformOptimizations = value,
                                opts -> opts.advanced.useModelPartTransformOptimizations)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SRP_GPU_BATCHING)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.srp_gpu_batching.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_gpu_batching.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.setSrpGpuBatching(value),
                                opts -> opts.advanced.isSrpGpuBatchingEnabled())
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SRP_SHADER_BATCHING)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.srp_shader_batching.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_shader_batching.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSrpShaderBatching = value,
                                opts -> opts.advanced.useSrpShaderBatching)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SRP_SHADER_GEOMETRY_CACHE)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.srp_shader_geometry_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_shader_geometry_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSrpShaderGeometryCache = value,
                                opts -> opts.advanced.useSrpShaderGeometryCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SRP_PERSISTENT_UPLOADS)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.srp_persistent_uploads.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_persistent_uploads.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.setSrpPersistentUploads(value),
                                opts -> opts.advanced.isSrpPersistentUploadsEnabled())
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SRP_DISPLAY_LIST_TRACKING)
                        .setName(ComponentUtil.translatable("celeritas.options.srp_display_list_tracking.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_display_list_tracking.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useSrpDisplayListTracking = value,
                                opts -> opts.advanced.useSrpDisplayListTracking)
                        .setFlags(OptionFlag.REQUIRES_GAME_RESTART)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.BLOCK_ENTITY_STATE_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.block_entity_state_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.block_entity_state_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useBlockEntityStateCache = value,
                                opts -> opts.advanced.useBlockEntityStateCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.BLOCK_ENTITY_FRUSTUM_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.block_entity_frustum_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.block_entity_frustum_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useBlockEntityFrustumCulling = value,
                                opts -> opts.advanced.useBlockEntityFrustumCulling)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SPAWNER_PREVIEW_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.spawner_preview_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.spawner_preview_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useSpawnerPreviewCulling = value,
                                opts -> opts.advanced.useSpawnerPreviewCulling)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.SPAWNER_PREVIEW_DISTANCE)
                        .setName(ComponentUtil.translatable("celeritas.options.spawner_preview_distance.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.spawner_preview_distance.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 64, 4, ControlValueFormatter.number()))
                        .setBinding((opts, value) -> opts.advanced.spawnerPreviewDistance = value,
                                opts -> opts.advanced.spawnerPreviewDistance)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SPAWNER_PREVIEW_GLINT)
                        .setName(ComponentUtil.translatable("celeritas.options.spawner_preview_glint.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.spawner_preview_glint.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.suppressSpawnerPreviewGlint = value,
                                opts -> opts.advanced.suppressSpawnerPreviewGlint)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SPAWNER_PREVIEW_SHADOWS)
                        .setName(ComponentUtil.translatable("celeritas.options.spawner_preview_shadows.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.spawner_preview_shadows.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.suppressSpawnerPreviewShadows = value,
                                opts -> opts.advanced.suppressSpawnerPreviewShadows)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SIGN_TEXT_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.sign_text_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.sign_text_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useSignTextCache = value,
                                opts -> opts.advanced.useSignTextCache)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_FRUSTUM_CACHE)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_frustum_cache.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_frustum_cache.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useShadowFrustumCache = value,
                                opts -> opts.advanced.useShadowFrustumCache)
                        .build())
                .build());

        return new OptionPage(StandardOptions.Pages.EXPERIMENTAL,
                ComponentUtil.translatable("celeritas.options.pages.experimental"),
                ImmutableList.copyOf(groups));
    }

    public static OptionPage compatibility() {
        List<OptionGroup> groups = new ArrayList<>();
        boolean betterFoliageLoaded = Loader.isModLoaded("betterfoliage");
        boolean distantHorizonsLoaded = Loader.isModLoaded("distanthorizons");

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.MOD_COMPATIBILITY)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.VANILLA_ENTITY_FOG)
                        .setName(ComponentUtil.translatable("celeritas.options.vanilla_entity_fog.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.vanilla_entity_fog.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useVanillaEntityFog = value,
                                opts -> opts.advanced.useVanillaEntityFog)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DETECT_SHADER_CLOUDS)
                        .setName(ComponentUtil.translatable("celeritas.options.detect_shader_clouds.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.detect_shader_clouds.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.detectShaderClouds = value,
                                opts -> opts.quality.detectShaderClouds)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_FALLBACK_FRAMEBUFFER)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_fallback_framebuffer.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_fallback_framebuffer.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShadowFallbackFramebuffer = value,
                                opts -> opts.advanced.useShadowFallbackFramebuffer)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_TERRAIN_BACKFACE_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_terrain_backface_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_terrain_backface_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShadowTerrainBackfaceCulling = value,
                                opts -> opts.advanced.useShadowTerrainBackfaceCulling)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PRESERVE_MODDED_FLUID_MATERIALS)
                        .setName(ComponentUtil.translatable("celeritas.options.preserve_modded_fluid_materials.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.preserve_modded_fluid_materials.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.preserveModdedFluidMaterials = value,
                                opts -> opts.quality.preserveModdedFluidMaterials)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.PROVIDER_SHADER_DIMENSIONS)
                        .setName(ComponentUtil.translatable("celeritas.options.provider_shader_dimensions.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.provider_shader_dimensions.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.useProviderShaderDimensions = value,
                                opts -> opts.quality.useProviderShaderDimensions)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.UNDERNEATH_SHADERS)
                        .setName(ComponentUtil.translatable("celeritas.options.underneath_shaders.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.underneath_shaders.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.useNetherShadersForUnderneath = value,
                                opts -> opts.quality.useNetherShadersForUnderneath)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .addConditionally(betterFoliageLoaded, () ->
                            OptionImpl.createBuilder(boolean.class, sodiumOpts)
                                    .setId(StandardOptions.Option.RLFOLIAGE_COMPATIBILITY)
                                    .setName(ComponentUtil.translatable("celeritas.options.rlfoliage_compatibility.name"))
                                    .setTooltip(ComponentUtil.translatable("celeritas.options.rlfoliage_compatibility.tooltip"))
                                    .setControl(TickBoxControl::new)
                                    .setImpact(OptionImpact.HIGH)
                                    .setBinding((opts, value) -> opts.advanced.useRLFoliageCompatibility = value,
                                            opts -> opts.advanced.useRLFoliageCompatibility)
                                    .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                                    .build())
                .addConditionally(betterFoliageLoaded, () ->
                            OptionImpl.createBuilder(boolean.class, sodiumOpts)
                                    .setId(StandardOptions.Option.RLFOLIAGE_SHADER_MATERIALS)
                                    .setName(ComponentUtil.translatable("celeritas.options.rlfoliage_shader_materials.name"))
                                    .setTooltip(ComponentUtil.translatable("celeritas.options.rlfoliage_shader_materials.tooltip"))
                                    .setControl(TickBoxControl::new)
                                    .setBinding((opts, value) -> opts.advanced.useRLFoliageShaderMaterials = value,
                                            opts -> opts.advanced.useRLFoliageShaderMaterials)
                                    .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                                    .build())
                .addConditionally(distantHorizonsLoaded, () ->
                            OptionImpl.createBuilder(boolean.class, sodiumOpts)
                                    .setId(StandardOptions.Option.DISTANT_HORIZONS_COMPATIBILITY)
                                    .setName(ComponentUtil.translatable("celeritas.options.distant_horizons_compatibility.name"))
                                    .setTooltip(ComponentUtil.translatable("celeritas.options.distant_horizons_compatibility.tooltip"))
                                    .setControl(TickBoxControl::new)
                                    .setImpact(OptionImpact.HIGH)
                                    .setBinding((opts, value) -> opts.advanced.useDistantHorizonsCompatibility = value,
                                            opts -> opts.advanced.useDistantHorizonsCompatibility)
                                    .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                                    .build())
                .build());

        return new OptionPage(StandardOptions.Pages.COMPATIBILITY,
                ComponentUtil.translatable("celeritas.options.pages.compatibility"),
                ImmutableList.copyOf(groups));
    }

    public static OptionStorage<GameSettings> getVanillaOpts() {
        return vanillaOpts;
    }

    public static OptionStorage<SodiumGameOptions> getSodiumOpts() {
        return sodiumOpts;
    }
}
