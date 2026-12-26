package org.taumc.celeritas.api.options.structure;

import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.impl.util.ResourceLocationUtil;

public final class StandardOptions {
    public static class Group {
        public static final ResourceLocation RENDERING = ResourceLocationUtil.make("minecraft", "rendering");
        public static final ResourceLocation WINDOW = ResourceLocationUtil.make("minecraft", "window");
        public static final ResourceLocation INDICATORS = ResourceLocationUtil.make("minecraft", "indicators");
        public static final ResourceLocation GRAPHICS = ResourceLocationUtil.make("minecraft", "graphics");
        public static final ResourceLocation MIPMAPS = ResourceLocationUtil.make("minecraft", "mipmaps");
        public static final ResourceLocation DETAILS = ResourceLocationUtil.make("minecraft", "details");
        public static final ResourceLocation CHUNK_UPDATES = ResourceLocationUtil.make("celeritas", "chunk_updates");
        public static final ResourceLocation RENDERING_CULLING = ResourceLocationUtil.make("celeritas", "rendering_culling");
        public static final ResourceLocation RENDERING_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "rendering_optimizations");
        public static final ResourceLocation CPU_SAVING = ResourceLocationUtil.make("celeritas", "cpu_saving");
        public static final ResourceLocation CACHING = ResourceLocationUtil.make("celeritas", "caching");
        public static final ResourceLocation SHADER_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "shader_optimizations");
        public static final ResourceLocation EXPERIMENTAL_CACHES = ResourceLocationUtil.make("celeritas", "experimental_caches");
        public static final ResourceLocation EXPERIMENTAL_RENDERING = ResourceLocationUtil.make("celeritas", "experimental_rendering");
        public static final ResourceLocation ITEM_PERFORMANCE = ResourceLocationUtil.make("celeritas", "item_performance_group");
        public static final ResourceLocation MOD_COMPATIBILITY = ResourceLocationUtil.make("celeritas", "mod_compatibility");
        public static final ResourceLocation RESOURCE_PACK_COMPATIBILITY = ResourceLocationUtil.make("celeritas", "resource_pack_compatibility");
        public static final ResourceLocation SORTING = ResourceLocationUtil.make("celeritas", "sorting");
        public static final ResourceLocation LIGHTING = ResourceLocationUtil.make("celeritas", "lighting");
        public static final ResourceLocation FPS_OVERLAY = ResourceLocationUtil.make("celeritas", "fps_overlay");
    }

    public static class Pages {
        public static final OptionIdentifier<Void> GENERAL = OptionIdentifier.create("celeritas", "general");
        public static final OptionIdentifier<Void> QUALITY = OptionIdentifier.create("celeritas", "quality");
        public static final OptionIdentifier<Void> PERFORMANCE = OptionIdentifier.create("celeritas", "performance");
        public static final OptionIdentifier<Void> EXPERIMENTAL = OptionIdentifier.create("celeritas", "experimental");
        public static final OptionIdentifier<Void> COMPATIBILITY = OptionIdentifier.create("celeritas", "compatibility");
        public static final OptionIdentifier<Void> EXTRA = OptionIdentifier.create("celeritas", "extra");
        public static final OptionIdentifier<Void> SHADERS = OptionIdentifier.create("celeritas", "shaders");
    }

    public static class Option {
        public static final ResourceLocation RENDER_DISTANCE = ResourceLocationUtil.make("minecraft", "render_distance");
        public static final ResourceLocation BRIGHTNESS = ResourceLocationUtil.make("minecraft", "brightness");
        public static final ResourceLocation GUI_SCALE = ResourceLocationUtil.make("minecraft", "gui_scale");
        public static final ResourceLocation FULLSCREEN = ResourceLocationUtil.make("minecraft", "fullscreen");
        public static final ResourceLocation VSYNC = ResourceLocationUtil.make("minecraft", "vsync");
        public static final ResourceLocation MAX_FRAMERATE = ResourceLocationUtil.make("minecraft", "max_frame_rate");
        public static final ResourceLocation BACKGROUND_FRAMERATE = ResourceLocationUtil.make("celeritas", "background_frame_rate");
        public static final ResourceLocation VIEW_BOBBING = ResourceLocationUtil.make("minecraft", "view_bobbing");
        public static final ResourceLocation FOV = ResourceLocationUtil.make("minecraft", "fov");
        public static final ResourceLocation FOV_EFFECTS = ResourceLocationUtil.make("celeritas", "fov_effects");
        public static final ResourceLocation ATTACK_INDICATOR = ResourceLocationUtil.make("minecraft", "attack_indicator");
        public static final ResourceLocation GRAPHICS_MODE = ResourceLocationUtil.make("minecraft", "graphics_mode");
        public static final ResourceLocation ANTI_ALIASING = ResourceLocationUtil.make("celeritas", "anti_aliasing");
        public static final ResourceLocation CLOUDS = ResourceLocationUtil.make("minecraft", "clouds");
        public static final ResourceLocation WEATHER = ResourceLocationUtil.make("minecraft", "weather");
        public static final ResourceLocation SMOOTH_SKY = ResourceLocationUtil.make("celeritas", "smooth_sky");
        public static final ResourceLocation CLOUD_HEIGHT = ResourceLocationUtil.make("celeritas", "cloud_height");
        public static final ResourceLocation TERRAIN_FOG = ResourceLocationUtil.make("celeritas", "terrain_fog");
        public static final ResourceLocation TERRAIN_FOG_DISTANCE = ResourceLocationUtil.make("celeritas", "terrain_fog_distance");
        public static final ResourceLocation CHUNK_FADE_IN_DURATION = ResourceLocationUtil.make("celeritas", "chunk_fade_in_duration");
        public static final ResourceLocation FAST_CLOUD_CACHE = ResourceLocationUtil.make("celeritas", "fast_cloud_cache");
        public static final ResourceLocation PROVIDER_SHADER_DIMENSIONS = ResourceLocationUtil.make("celeritas", "provider_shader_dimensions");
        public static final ResourceLocation SHADOW_FALLBACK_FRAMEBUFFER = ResourceLocationUtil.make("celeritas", "shadow_fallback_framebuffer");
        public static final ResourceLocation LEAVES = ResourceLocationUtil.make("minecraft", "leaves");
        public static final ResourceLocation PARTICLES = ResourceLocationUtil.make("minecraft", "particles");
        public static final ResourceLocation SMOOTH_LIGHT = ResourceLocationUtil.make("minecraft", "smooth_lighting");
        public static final ResourceLocation SMOOTH_ENTITY_LIGHTING = ResourceLocationUtil.make("celeritas", "smooth_entity_lighting");
        public static final ResourceLocation DYNAMIC_LIGHTING = ResourceLocationUtil.make("celeritas", "dynamic_lighting");
        public static final ResourceLocation DYNAMIC_LIGHT_LIMIT = ResourceLocationUtil.make("celeritas", "dynamic_light_limit");
        public static final ResourceLocation DYNAMIC_LIGHT_NON_ITEM_SOURCES = ResourceLocationUtil.make("celeritas", "dynamic_light_non_item_sources");
        public static final ResourceLocation BIOME_BLEND = ResourceLocationUtil.make("minecraft", "biome_blend");
        public static final ResourceLocation ENTITY_DISTANCE = ResourceLocationUtil.make("minecraft", "entity_distance");
        public static final ResourceLocation ENTITY_SHADOWS = ResourceLocationUtil.make("minecraft", "entity_shadows");
        public static final ResourceLocation VIGNETTE = ResourceLocationUtil.make("minecraft", "vignette");
        public static final ResourceLocation MIPMAP_LEVEL = ResourceLocationUtil.make("minecraft", "mipmap_levels");
        public static final ResourceLocation CHUNK_UPDATE_THREADS = ResourceLocationUtil.make("celeritas", "chunk_update_threads");
        public static final ResourceLocation DEFFER_CHUNK_UPDATES = ResourceLocationUtil.make("celeritas", "defer_chunk_updates");
        public static final ResourceLocation BLOCK_FACE_CULLING = ResourceLocationUtil.make("celeritas", "block_face_culling");
        public static final ResourceLocation LEAF_FACE_CULLING = ResourceLocationUtil.make("celeritas", "leaf_face_culling");
        public static final ResourceLocation COMPACT_VERTEX_FORMAT = ResourceLocationUtil.make("celeritas", "compact_vertex_format");
        public static final ResourceLocation ITEM_PERFORMANCE = ResourceLocationUtil.make("celeritas", "item_performance");
        public static final ResourceLocation CAMERA_SECTION_OCCLUSION = ResourceLocationUtil.make("celeritas", "camera_section_occlusion");
        public static final ResourceLocation ENTITY_CULLING = ResourceLocationUtil.make("celeritas", "entity_culling");
        public static final ResourceLocation ANIMATE_VISIBLE_TEXTURES = ResourceLocationUtil.make("celeritas", "animate_only_visible_textures");
        public static final ResourceLocation CPU_FRAMES_AHEAD = ResourceLocationUtil.make("celeritas", "cpu_render_ahead_limit");
        public static final ResourceLocation TRANSLUCENT_FACE_SORTING = ResourceLocationUtil.make("celeritas", "translucent_face_sorting");
        public static final ResourceLocation RENDER_PASS_OPTIMIZATION = ResourceLocationUtil.make("celeritas", "render_pass_optimization");
        public static final ResourceLocation ASYNC_GRAPH_SEARCH = ResourceLocationUtil.make("celeritas", "async_graph_search");
        public static final ResourceLocation SOFT_SHADER_TERRAIN_RELOAD = ResourceLocationUtil.make("celeritas", "soft_shader_terrain_reload");
        public static final ResourceLocation AGGRESSIVE_SHADOW_CASTER_CULLING = ResourceLocationUtil.make("celeritas", "aggressive_shadow_caster_culling");
        public static final ResourceLocation FAST_ENTITY_RENDER_SHADERS = ResourceLocationUtil.make("celeritas", "fast_entity_render_shaders");
        public static final ResourceLocation EMISSIVE_TEXTURES = ResourceLocationUtil.make("celeritas", "emissive_textures");
        public static final ResourceLocation ENTITY_EMISSIVE_MODE = ResourceLocationUtil.make("celeritas", "entity_emissive_mode");
        public static final ResourceLocation FLAT_OCCLUSION_TRAVERSAL = ResourceLocationUtil.make("celeritas", "flat_occlusion_traversal");
        public static final ResourceLocation OPTIMIZED_TERRAIN_BATCHING = ResourceLocationUtil.make("celeritas", "optimized_terrain_batching");
        public static final ResourceLocation FAST_SHADER_SAMPLER_BINDING = ResourceLocationUtil.make("celeritas", "fast_shader_sampler_binding");
        public static final ResourceLocation DIRECT_SHADER_LIGHTMAP_BINDING = ResourceLocationUtil.make("celeritas", "direct_shader_lightmap_binding");
        public static final ResourceLocation CACHED_SHADER_BLEND_STATE = ResourceLocationUtil.make("celeritas", "cached_shader_blend_state");
        public static final ResourceLocation ENTITY_STATE_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "entity_state_optimizations");
        public static final ResourceLocation ENTITY_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "entity_optimizations");
        public static final ResourceLocation SRP_DISPLAY_LIST_TRACKING = ResourceLocationUtil.make("celeritas", "srp_display_list_tracking");
        public static final ResourceLocation BLOCK_ENTITY_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "block_entity_optimizations");
        public static final ResourceLocation SPAWNER_PREVIEW_OPTIMIZATIONS = ResourceLocationUtil.make("celeritas", "spawner_preview_optimizations");
        public static final ResourceLocation SPAWNER_PREVIEW_DISTANCE = ResourceLocationUtil.make("celeritas", "spawner_preview_distance");
        public static final ResourceLocation PBR_TERRAIN_TEXTURES = ResourceLocationUtil.make("celeritas", "pbr_terrain_textures");
        public static final ResourceLocation CPU_CAMERA_MATRICES = ResourceLocationUtil.make("celeritas", "cpu_camera_matrices");
        public static final ResourceLocation FPS_OVERLAY_MODE = ResourceLocationUtil.make("celeritas", "fps_overlay_mode");
        public static final ResourceLocation FPS_OVERLAY_POSITION = ResourceLocationUtil.make("celeritas", "fps_overlay_position");
        public static final ResourceLocation FPS_OVERLAY_REFRESH_INTERVAL = ResourceLocationUtil.make("celeritas", "fps_overlay_refresh_interval");
        public static final ResourceLocation FPS_OVERLAY_SCALE = ResourceLocationUtil.make("celeritas", "fps_overlay_scale");
        public static final ResourceLocation FPS_OVERLAY_BACKGROUND = ResourceLocationUtil.make("celeritas", "fps_overlay_background");
    }
}
