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
import org.embeddedt.embeddium.impl.render.ShaderModBridge;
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
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.impl.render.light.DynamicLightFrame;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.PlatformUtil;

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

    public static OptionPage display() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.WINDOW)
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
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.BACKGROUND_FRAMERATE)
                        .setName(ComponentUtil.translatable("celeritas.options.background_fps_limit.name"))
                        .setEnabled(!PlatformUtil.THALLIUM_GAMESCOPE)
                        .setTooltip(ComponentUtil.translatable(PlatformUtil.THALLIUM_GAMESCOPE
                                ? "celeritas.options.background_fps_limit.gamescope.tooltip"
                                : "celeritas.options.background_fps_limit.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 120, 10, value -> {
                            if (PlatformUtil.THALLIUM_GAMESCOPE) {
                                return ComponentUtil.translatable("celeritas.options.background_fps_limit.gamescope");
                            }
                            return value == 0 ? ComponentUtil.translatable("options.off")
                                    : ComponentUtil.translatable("options.framerate", value);
                        }))
                        .setBinding((opts, value) -> opts.performance.backgroundFpsLimit = value,
                                opts -> opts.performance.backgroundFpsLimit)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.INDICATORS)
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
                        .setId(StandardOptions.Option.VIEW_BOBBING)
                        .setName(ComponentUtil.translatable("options.viewBobbing"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.view_bobbing.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.viewBobbing = value, opts -> opts.viewBobbing)
                        .build())
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.FOV)
                        .setName(ComponentUtil.translatable("options.fov"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fov.tooltip"))
                        .setControl(option -> new SliderControl(option, (int) GameSettings.Options.FOV.getValueMin(),
                                (int) GameSettings.Options.FOV.getValueMax(), 1, ControlValueFormatter.fov()))
                        .setBinding((opts, value) -> opts.fovSetting = value, opts -> Math.round(opts.fovSetting))
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.FOV_EFFECTS)
                        .setName(ComponentUtil.translatable("celeritas.options.fov_effects.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fov_effects.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 100, 1, ControlValueFormatter.percentage()))
                        .setBinding((opts, value) -> opts.quality.fovEffects = value, opts -> opts.quality.fovEffects)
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
                .setId(StandardOptions.Group.FPS_OVERLAY)
                .add(OptionImpl.createBuilder(SodiumGameOptions.FpsOverlayMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.FPS_OVERLAY_MODE)
                        .setName(ComponentUtil.translatable("celeritas.options.fps_overlay.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fps_overlay.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.FpsOverlayMode.class, new ITextComponent[] {
                                ComponentUtil.translatable("options.off"),
                                ComponentUtil.translatable("celeritas.options.fps_overlay.simple"),
                                ComponentUtil.translatable("celeritas.options.fps_overlay.detailed") }))
                        .setBinding((opts, value) -> opts.overlay.fpsMode = value, opts -> opts.overlay.fpsMode)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.FpsOverlayPosition.class, sodiumOpts)
                        .setId(StandardOptions.Option.FPS_OVERLAY_POSITION)
                        .setName(ComponentUtil.translatable("celeritas.options.fps_overlay.position.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fps_overlay.position.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.FpsOverlayPosition.class, new ITextComponent[] {
                                ComponentUtil.translatable("celeritas.options.fps_overlay.top_left"),
                                ComponentUtil.translatable("celeritas.options.fps_overlay.top_right"),
                                ComponentUtil.translatable("celeritas.options.fps_overlay.bottom_left"),
                                ComponentUtil.translatable("celeritas.options.fps_overlay.bottom_right") }))
                        .setBinding((opts, value) -> opts.overlay.fpsPosition = value, opts -> opts.overlay.fpsPosition)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.FPS_OVERLAY_REFRESH_INTERVAL)
                        .setName(ComponentUtil.translatable("celeritas.options.fps_overlay.refresh_interval.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fps_overlay.refresh_interval.tooltip"))
                        .setControl(option -> new SliderControl(option, 250, 2000, 250,
                                ControlValueFormatter.translateVariable("celeritas.options.fps_overlay.milliseconds")))
                        .setBinding((opts, value) -> opts.overlay.refreshInterval = value, opts -> opts.overlay.refreshInterval)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.FPS_OVERLAY_SCALE)
                        .setName(ComponentUtil.translatable("celeritas.options.fps_overlay.scale.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fps_overlay.scale.tooltip"))
                        .setControl(option -> new SliderControl(option, 50, 200, 25, ControlValueFormatter.percentage()))
                        .setBinding((opts, value) -> opts.overlay.scale = value, opts -> opts.overlay.scale)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FPS_OVERLAY_BACKGROUND)
                        .setName(ComponentUtil.translatable("celeritas.options.fps_overlay.background.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fps_overlay.background.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.overlay.background = value, opts -> opts.overlay.background)
                        .build())
                .build());

        return new OptionPage(StandardOptions.Pages.GENERAL,
                ComponentUtil.translatable("celeritas.options.pages.display"),
                ImmutableList.copyOf(groups));
    }

    public static OptionPage appearance() {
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
                        .setImpact(OptionImpact.LOW)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.AntiAliasingMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.ANTI_ALIASING)
                        .setName(ComponentUtil.translatable("celeritas.options.anti_aliasing.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.anti_aliasing.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.AntiAliasingMode.class, new ITextComponent[] {
                                ComponentUtil.translatable("options.off"),
                                ComponentUtil.translatable("celeritas.options.anti_aliasing.fxaa") }))
                        .setBinding((opts, value) -> opts.quality.antiAliasing = value, opts -> opts.quality.antiAliasing)
                        .setImpact(OptionImpact.VARIES)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.GraphicsQuality.class, sodiumOpts)
                        .setId(StandardOptions.Option.WEATHER)
                        .setName(ComponentUtil.translatable("soundCategory.weather"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.weather_quality.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.GraphicsQuality.class))
                        .setBinding((opts, value) -> opts.quality.weatherQuality = value, opts -> opts.quality.weatherQuality)
                        .setImpact(OptionImpact.MEDIUM)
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
                .add(OptionImpl.createBuilder(boolean.class, vanillaOpts)
                        .setId(StandardOptions.Option.ENTITY_SHADOWS)
                        .setName(ComponentUtil.translatable("options.entityShadows"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.entity_shadows.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.entityShadows = value, opts -> opts.entityShadows)
                        .setImpact(OptionImpact.LOW)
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
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SMOOTH_SKY)
                        .setName(ComponentUtil.translatable("celeritas.options.smooth_sky.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.smooth_sky.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.useSmoothSky = value,
                                opts -> opts.quality.useSmoothSky)
                        .setImpact(OptionImpact.LOW)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.CLOUD_HEIGHT)
                        .setName(ComponentUtil.translatable("celeritas.options.cloud_height.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.cloud_height.tooltip"))
                        .setControl(option -> new SliderControl(option, -128, 256, 8,
                                value -> value == 0 ? ComponentUtil.translatable("generator.default")
                                        : ComponentUtil.translatable("celeritas.options.cloud_height.offset",
                                                value > 0 ? "+" + value : Integer.toString(value))))
                        .setBinding((opts, value) -> opts.quality.cloudHeightOffset = value,
                                opts -> opts.quality.cloudHeightOffset)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.TERRAIN_FOG)
                        .setName(ComponentUtil.translatable("celeritas.options.terrain_fog.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.terrain_fog.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.terrainFog = value, opts -> opts.quality.terrainFog)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.TERRAIN_FOG_DISTANCE)
                        .setName(ComponentUtil.translatable("celeritas.options.terrain_fog_distance.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.terrain_fog_distance.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 99, 1,
                                value -> value == 0 ? ComponentUtil.translatable("generator.default")
                                        : ComponentUtil.translatable("celeritas.options.terrain_fog_distance.closer", value)))
                        .setBinding((opts, value) -> opts.quality.terrainFogDistanceReduction = value,
                                opts -> opts.quality.terrainFogDistanceReduction)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.CHUNK_FADE_IN_DURATION)
                        .setName(ComponentUtil.translatable("celeritas.options.chunk_fade_in_duration.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.chunk_fade_in_duration.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 2000, 100,
                                value -> value == 0 ? ComponentUtil.translatable("options.off")
                                        : ComponentUtil.translatable("celeritas.options.chunk_fade_in_duration.value", value)))
                        .setBinding((opts, value) -> opts.quality.chunkFadeInDuration = value, opts -> opts.quality.chunkFadeInDuration)
                        .setImpact(OptionImpact.LOW)
                        .setEnabled(!Loader.isModLoaded("distanthorizons"))
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.LIGHTING)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.BRIGHTNESS)
                        .setName(ComponentUtil.translatable("options.gamma"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.brightness.tooltip"))
                        .setControl(opt -> new SliderControl(opt, 0, 100, 1, ControlValueFormatter.brightness()))
                        .setBinding((opts, value) -> opts.gammaSetting = (float) (value * 0.01D),
                                opts -> Math.round(opts.gammaSetting * 100.0F))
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
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SMOOTH_ENTITY_LIGHTING)
                        .setName(ComponentUtil.translatable("celeritas.options.smooth_entity_lighting.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.smooth_entity_lighting.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.quality.smoothEntityLighting = value,
                                opts -> opts.quality.smoothEntityLighting)
                        .setImpact(OptionImpact.VARIES)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DYNAMIC_LIGHTING)
                        .setName(ComponentUtil.translatable("celeritas.options.dynamic_lighting.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.dynamic_lighting.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> {
                            opts.quality.dynamicLighting = value;
                            DynamicLighting.clear();
                        }, opts -> opts.quality.dynamicLighting)
                        .setImpact(OptionImpact.VARIES)
                        .build())
                .add(OptionImpl.createBuilder(int.class, sodiumOpts)
                        .setId(StandardOptions.Option.DYNAMIC_LIGHT_LIMIT)
                        .setName(ComponentUtil.translatable("celeritas.options.dynamic_light_limit.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.dynamic_light_limit.tooltip"))
                        .setControl(option -> new SliderControl(option, DynamicLightFrame.MIN_LIGHT_LIMIT,
                                DynamicLightFrame.MAX_LIGHTS, 32, ControlValueFormatter.number()))
                        .setBinding((opts, value) -> {
                            opts.quality.dynamicLightLimit = value;
                            DynamicLighting.clear();
                        }, opts -> opts.quality.dynamicLightLimit)
                        .setImpact(OptionImpact.HIGH)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.DYNAMIC_LIGHT_NON_ITEM_SOURCES)
                        .setName(ComponentUtil.translatable("celeritas.options.dynamic_light_non_item_sources.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.dynamic_light_non_item_sources.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> {
                            opts.quality.dynamicLightNonItemSources = value;
                            DynamicLighting.clear();
                        }, opts -> opts.quality.dynamicLightNonItemSources)
                        .setImpact(OptionImpact.VARIES)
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
                .addConditionally(!BetterBiomeBlendCompat.isLoaded(), () ->
                        OptionImpl.createBuilder(int.class, sodiumOpts)
                                .setId(StandardOptions.Option.BIOME_BLEND)
                                .setName(ComponentUtil.translatable("sodium.options.biome_blend.name"))
                                .setTooltip(ComponentUtil.translatable("sodium.options.biome_blend.tooltip"))
                                .setControl(option -> new SliderControl(option, 0, 14, 1, ControlValueFormatter.biomeBlend()))
                                .setBinding((opts, value) -> opts.quality.legacyBiomeBlendRadius = value,
                                        opts -> opts.quality.legacyBiomeBlendRadius)
                                .setImpact(OptionImpact.LOW)
                                .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                                .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.RESOURCE_PACK_COMPATIBILITY)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.MIPMAP_LEVEL)
                        .setName(ComponentUtil.translatable("options.mipmapLevels"))
                        .setTooltip(ComponentUtil.translatable("sodium.options.mipmap_levels.tooltip"))
                        .setControl(option -> new SliderControl(option, 0, 4, 1, ControlValueFormatter.multiplier()))
                        .setBinding((opts, value) -> opts.mipmapLevels = value, opts -> opts.mipmapLevels)
                        .setImpact(OptionImpact.MEDIUM)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.EmissiveTextureMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.EMISSIVE_TEXTURES)
                        .setName(ComponentUtil.translatable("celeritas.options.emissive_textures.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.emissive_textures.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.EmissiveTextureMode.class, new ITextComponent[] {
                                ComponentUtil.translatable("options.off"),
                                ComponentUtil.translatable("celeritas.options.emissive_textures.vanilla"),
                                ComponentUtil.translatable("celeritas.options.emissive_textures.labpbr"),
                                ComponentUtil.translatable("celeritas.options.emissive_textures.both") }))
                        .setBinding((opts, value) -> opts.advanced.emissiveTextureMode = value,
                                opts -> opts.advanced.emissiveTextureMode)
                        .setFlags(OptionFlag.REQUIRES_ASSET_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(SodiumGameOptions.EntityEmissiveMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_EMISSIVE_MODE)
                        .setName(ComponentUtil.translatable("celeritas.options.entity_emissive_mode.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.entity_emissive_mode.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.EntityEmissiveMode.class, new ITextComponent[] {
                                ComponentUtil.translatable("celeritas.options.entity_emissive_mode.bright"),
                                ComponentUtil.translatable("celeritas.options.entity_emissive_mode.dull") }))
                        .setBinding((opts, value) -> opts.advanced.entityEmissiveMode = value,
                                opts -> opts.advanced.entityEmissiveMode)
                        .build())
                .build());

        return new OptionPage(StandardOptions.Pages.QUALITY,
                ComponentUtil.translatable("celeritas.options.pages.appearance"),
                ImmutableList.copyOf(groups));
    }

    public static OptionPage performance() {
        List<OptionGroup> groups = new ArrayList<>();

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.CHUNK_UPDATES)
                .add(OptionImpl.createBuilder(int.class, vanillaOpts)
                        .setId(StandardOptions.Option.RENDER_DISTANCE)
                        .setName(ComponentUtil.literal(I18n.format("options.renderDistance")))
                        .setTooltip(ComponentUtil.translatable("sodium.options.view_distance.tooltip"))
                        .setControl(option -> new SliderControl(option, 2, computeMaxRangeForRenderDistance(32), 1, ControlValueFormatter.translateVariable("options.chunks")))
                        .setBinding((options, value) -> options.renderDistanceChunks = value, options -> options.renderDistanceChunks)
                        .setImpact(OptionImpact.HIGH)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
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
                .build());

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
                .add(OptionImpl.createBuilder(SodiumGameOptions.LeafFaceCullingMode.class, sodiumOpts)
                        .setId(StandardOptions.Option.LEAF_FACE_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.leaf_face_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.leaf_face_culling.tooltip"))
                        .setControl(option -> new CyclingControl<>(option, SodiumGameOptions.LeafFaceCullingMode.class, new ITextComponent[] {
                                ComponentUtil.translatable("options.off"),
                                ComponentUtil.translatable("celeritas.options.leaf_face_culling.smart"),
                                ComponentUtil.translatable("celeritas.options.leaf_face_culling.aggressive") }))
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.performance.leafFaceCullingMode = value,
                                opts -> opts.performance.leafFaceCullingMode)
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
                        .setId(StandardOptions.Option.RENDER_PASS_OPTIMIZATION)
                        .setName(ComponentUtil.translatable("celeritas.options.render_pass_optimizations.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.render_pass_optimizations.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.LOW)
                        .setBinding((opts, value) -> opts.performance.useRenderPassOptimizations = value,
                                opts -> opts.performance.useRenderPassOptimizations)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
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

        return new OptionPage(StandardOptions.Pages.PERFORMANCE,
                ComponentUtil.translatable("sodium.options.pages.performance"),
                ImmutableList.copyOf(groups));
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
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useCpuCameraMatrices = value,
                                opts -> opts.advanced.useCpuCameraMatrices)
                        .build())
                .build());

        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.EXPERIMENTAL_RENDERING)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FLAT_OCCLUSION_TRAVERSAL)
                        .setName(ComponentUtil.translatable("celeritas.options.flat_occlusion_traversal.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.flat_occlusion_traversal.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.advanced.useFlatOcclusionTraversal = value,
                                opts -> opts.advanced.useFlatOcclusionTraversal)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.OPTIMIZED_TERRAIN_BATCHING)
                        .setName(ComponentUtil.translatable("celeritas.options.optimized_terrain_batching.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.optimized_terrain_batching.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
                        .setBinding((opts, value) -> opts.advanced.useOptimizedTerrainBatching = value,
                                opts -> opts.advanced.useOptimizedTerrainBatching)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD)
                        .build())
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
                        .setId(StandardOptions.Option.SRP_DISPLAY_LIST_TRACKING)
                        .setName(ComponentUtil.translatable("celeritas.options.srp_display_list_tracking.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.srp_display_list_tracking.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.advanced.useSrpDisplayListTracking = value,
                                opts -> opts.advanced.useSrpDisplayListTracking)
                        .setFlags(OptionFlag.REQUIRES_GAME_RESTART)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_STATE_OPTIMIZATIONS)
                        .setName(ComponentUtil.translatable("celeritas.options.entity_state_optimizations.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.entity_state_optimizations.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.advanced.useEntityStateOptimizations = value,
                                opts -> opts.advanced.useEntityStateOptimizations)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.ENTITY_OPTIMIZATIONS)
                        .setEnabled(!FastEntityRenderCompat.isPresent())
                        .setName(ComponentUtil.translatable("celeritas.options.entity_optimizations.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.entity_optimizations.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useEntityOptimizations = value,
                                opts -> opts.advanced.useEntityOptimizations)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.BLOCK_ENTITY_OPTIMIZATIONS)
                        .setName(ComponentUtil.translatable("celeritas.options.block_entity_optimizations.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.block_entity_optimizations.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.advanced.useBlockEntityOptimizations = value,
                                opts -> opts.advanced.useBlockEntityOptimizations)
                        .build())
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SPAWNER_PREVIEW_OPTIMIZATIONS)
                        .setName(ComponentUtil.translatable("celeritas.options.spawner_preview_optimizations.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.spawner_preview_optimizations.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.advanced.useSpawnerPreviewOptimizations = value,
                                opts -> opts.advanced.useSpawnerPreviewOptimizations)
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
                        .setId(StandardOptions.Option.ITEM_PERFORMANCE)
                        .setName(ComponentUtil.translatable("celeritas.options.item_performance.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.item_performance.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.HIGH)
                        .setBinding((opts, value) -> opts.performance.useItemPerformance = value,
                                opts -> opts.performance.useItemPerformance)
                        .build())
                .addConditionally(ShaderModBridge.isShaderModPresent(), () -> OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SOFT_SHADER_TERRAIN_RELOAD)
                        .setName(ComponentUtil.translatable("celeritas.options.soft_shader_terrain_reload.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.soft_shader_terrain_reload.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useSoftShaderTerrainReload = value,
                                opts -> opts.advanced.useSoftShaderTerrainReload)
                        .setFlags(OptionFlag.REQUIRES_SHADER_PIPELINE_RELOAD)
                        .build())
                .addConditionally(ShaderModBridge.isShaderModPresent(), () -> OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.AGGRESSIVE_SHADOW_CASTER_CULLING)
                        .setName(ComponentUtil.translatable("celeritas.options.aggressive_shadow_caster_culling.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.aggressive_shadow_caster_culling.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.VARIES)
                        .setBinding((opts, value) -> opts.advanced.useAggressiveShadowCasterCulling = value,
                                opts -> opts.advanced.useAggressiveShadowCasterCulling)
                        .setFlags(OptionFlag.REQUIRES_RENDERER_RELOAD, OptionFlag.REQUIRES_SHADER_PIPELINE_RELOAD)
                        .build())
                .build());

        return new OptionPage(StandardOptions.Pages.EXPERIMENTAL,
                ComponentUtil.translatable("celeritas.options.pages.advanced"),
                ImmutableList.copyOf(groups));
    }

    public static List<OptionPage> addonPages() {
        List<OptionPage> pages = new ArrayList<>();

        OptionPage zumePage = ZumeOptionPage.create();
        if (zumePage != null) {
            pages.add(zumePage);
        }

        OptionPage fbpPage = FbpOptionPage.create();
        if (fbpPage != null) {
            pages.add(fbpPage);
        }

        return ImmutableList.copyOf(pages);
    }

    public static ImmutableList<OptionGroup> shaderGlobalGroups() {
        List<OptionGroup> groups = new ArrayList<>();
        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.SHADER_OPTIMIZATIONS)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_SHADER_SAMPLER_BINDING)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_shader_sampler_binding.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_shader_sampler_binding.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setImpact(OptionImpact.MEDIUM)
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
                .build());
        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.RESOURCE_PACK_COMPATIBILITY)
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
        groups.add(OptionGroup.createBuilder()
                .setId(StandardOptions.Group.MOD_COMPATIBILITY)
                .add(OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.SHADOW_FALLBACK_FRAMEBUFFER)
                        .setName(ComponentUtil.translatable("celeritas.options.shadow_fallback_framebuffer.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.shadow_fallback_framebuffer.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setBinding((opts, value) -> opts.advanced.useShadowFallbackFramebuffer = value,
                                opts -> opts.advanced.useShadowFallbackFramebuffer)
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
                .addConditionally(FastEntityRenderCompat.isPresent(), () -> OptionImpl.createBuilder(boolean.class, sodiumOpts)
                        .setId(StandardOptions.Option.FAST_ENTITY_RENDER_SHADERS)
                        .setName(ComponentUtil.translatable("celeritas.options.fast_entity_render_shaders.name"))
                        .setTooltip(ComponentUtil.translatable("celeritas.options.fast_entity_render_shaders.tooltip"))
                        .setControl(TickBoxControl::new)
                        .setEnabled(FastEntityRenderCompat.isPresent())
                        .setBinding((opts, value) -> opts.advanced.useFastEntityRenderShaders = value,
                                opts -> opts.advanced.useFastEntityRenderShaders)
                        .build())
                .build());
        return ImmutableList.copyOf(groups);
    }

    public static OptionStorage<GameSettings> getVanillaOpts() {
        return vanillaOpts;
    }

    public static OptionStorage<SodiumGameOptions> getSodiumOpts() {
        return sodiumOpts;
    }
}
