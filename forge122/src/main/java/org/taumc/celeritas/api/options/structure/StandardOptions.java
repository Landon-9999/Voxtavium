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
        public static final ResourceLocation MOD_COMPATIBILITY = ResourceLocationUtil.make("celeritas", "mod_compatibility");
        public static final ResourceLocation SORTING = ResourceLocationUtil.make("celeritas", "sorting");
        public static final ResourceLocation LIGHTING = ResourceLocationUtil.make("celeritas", "lighting");
    }

    public static class Pages {
        public static final OptionIdentifier<Void> GENERAL = OptionIdentifier.create("celeritas", "general");
        public static final OptionIdentifier<Void> QUALITY = OptionIdentifier.create("celeritas", "quality");
        public static final OptionIdentifier<Void> PERFORMANCE = OptionIdentifier.create("celeritas", "performance");
        public static final OptionIdentifier<Void> ADVANCED = OptionIdentifier.create("celeritas", "advanced");
        public static final OptionIdentifier<Void> EXPERIMENTAL = OptionIdentifier.create("celeritas", "experimental");
        public static final OptionIdentifier<Void> COMPATIBILITY = OptionIdentifier.create("celeritas", "compatibility");
        public static final OptionIdentifier<Void> SHADERS = OptionIdentifier.create("celeritas", "shaders");
    }

    public static class Option {
        public static final ResourceLocation RENDER_DISTANCE = ResourceLocationUtil.make("minecraft", "render_distance");
        public static final ResourceLocation SIMULATION_DISTANCE = ResourceLocationUtil.make("minecraft", "simulation_distance");
        public static final ResourceLocation BRIGHTNESS = ResourceLocationUtil.make("minecraft", "brightness");
        public static final ResourceLocation GUI_SCALE = ResourceLocationUtil.make("minecraft", "gui_scale");
        public static final ResourceLocation FULLSCREEN = ResourceLocationUtil.make("minecraft", "fullscreen");
        public static final ResourceLocation FULLSCREEN_RESOLUTION = ResourceLocationUtil.make("minecraft", "fullscreen_resolution");
        public static final ResourceLocation VSYNC = ResourceLocationUtil.make("minecraft", "vsync");
        public static final ResourceLocation MAX_FRAMERATE = ResourceLocationUtil.make("minecraft", "max_frame_rate");
        public static final ResourceLocation VIEW_BOBBING = ResourceLocationUtil.make("minecraft", "view_bobbing");
        public static final ResourceLocation INACTIVITY_FPS_LIMIT = ResourceLocationUtil.make("minecraft", "inactivity_fps_limit");
        public static final ResourceLocation ATTACK_INDICATOR = ResourceLocationUtil.make("minecraft", "attack_indicator");
        public static final ResourceLocation AUTOSAVE_INDICATOR = ResourceLocationUtil.make("minecraft", "autosave_indicator");
        public static final ResourceLocation GRAPHICS_MODE = ResourceLocationUtil.make("minecraft", "graphics_mode");
        public static final ResourceLocation CLOUDS = ResourceLocationUtil.make("minecraft", "clouds");
        public static final ResourceLocation WEATHER = ResourceLocationUtil.make("minecraft", "weather");
        public static final ResourceLocation SMOOTH_SKY = ResourceLocationUtil.make("celeritas", "smooth_sky");
        public static final ResourceLocation FAST_CLOUD_CACHE = ResourceLocationUtil.make("celeritas", "fast_cloud_cache");
        public static final ResourceLocation DETECT_SHADER_CLOUDS = ResourceLocationUtil.make("celeritas", "detect_shader_clouds");
        public static final ResourceLocation LEAVES = ResourceLocationUtil.make("minecraft", "leaves");
        public static final ResourceLocation PARTICLES = ResourceLocationUtil.make("minecraft", "particles");
        public static final ResourceLocation SMOOTH_LIGHT = ResourceLocationUtil.make("minecraft", "smooth_lighting");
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
        public static final ResourceLocation FAST_ENCHANTMENT_GLINT_RENDERING = ResourceLocationUtil.make("celeritas", "fast_enchantment_glint_rendering");
        public static final ResourceLocation FAST_ITEM_VERTEX_COLORS = ResourceLocationUtil.make("celeritas", "fast_item_vertex_colors");
        public static final ResourceLocation BULK_ITEM_RENDERING = ResourceLocationUtil.make("celeritas", "bulk_item_rendering");
        public static final ResourceLocation STANDARD_ITEM_RENDERING = ResourceLocationUtil.make("celeritas", "standard_item_rendering");
        public static final ResourceLocation CACHED_ENCHANTMENT_GLINT_GEOMETRY = ResourceLocationUtil.make("celeritas", "cached_enchantment_glint_geometry");
        public static final ResourceLocation CAMERA_SECTION_OCCLUSION = ResourceLocationUtil.make("celeritas", "camera_section_occlusion");
        public static final ResourceLocation ENTITY_CULLING = ResourceLocationUtil.make("celeritas", "entity_culling");
        public static final ResourceLocation ANIMATE_VISIBLE_TEXTURES = ResourceLocationUtil.make("celeritas", "animate_only_visible_textures");
        public static final ResourceLocation NO_ERROR_CONTEXT = ResourceLocationUtil.make("celeritas", "no_error_context");
        public static final ResourceLocation PERSISTENT_MAPPING = ResourceLocationUtil.make("celeritas", "persistent_mapping");
        public static final ResourceLocation CPU_FRAMES_AHEAD = ResourceLocationUtil.make("celeritas", "cpu_render_ahead_limit");
        public static final ResourceLocation TRANSLUCENT_FACE_SORTING = ResourceLocationUtil.make("celeritas", "translucent_face_sorting");
        public static final ResourceLocation USE_QUAD_NORMALS_FOR_LIGHTING = ResourceLocationUtil.make("celeritas", "use_quad_normals_for_lighting");
        public static final ResourceLocation RENDER_PASS_OPTIMIZATION = ResourceLocationUtil.make("celeritas", "render_pass_optimization");
        public static final ResourceLocation RENDER_PASS_CONSOLIDATION = ResourceLocationUtil.make("celeritas", "render_pass_consolidation");
        public static final ResourceLocation USE_FASTER_CLOUDS = ResourceLocationUtil.make("celeritas", "use_faster_clouds");
        public static final ResourceLocation ASYNC_GRAPH_SEARCH = ResourceLocationUtil.make("celeritas", "async_graph_search");
        public static final ResourceLocation SOFT_SHADER_TERRAIN_RELOAD = ResourceLocationUtil.make("celeritas", "soft_shader_terrain_reload");
        public static final ResourceLocation SHADER_PACK_ZIP_CACHE = ResourceLocationUtil.make("celeritas", "shader_pack_zip_cache");
        public static final ResourceLocation SEPARATE_SHADER_TERRAIN_CULLING = ResourceLocationUtil.make("celeritas", "separate_shader_terrain_culling");
        public static final ResourceLocation LIGHT_ONLY_BLOCK_ENTITY_SHADOWS = ResourceLocationUtil.make("celeritas", "light_only_block_entity_shadows");
        public static final ResourceLocation SHADER_BLOCK_ENTITY_PROGRAMS = ResourceLocationUtil.make("celeritas", "shader_block_entity_programs");
        public static final ResourceLocation SHADER_TICK_UNIFORMS = ResourceLocationUtil.make("celeritas", "shader_tick_uniforms");
        public static final ResourceLocation SHADER_ENTITY_SKYLIGHT = ResourceLocationUtil.make("celeritas", "shader_entity_skylight");
        public static final ResourceLocation SHADER_TRANSLUCENT_BLOCK_ENTITIES = ResourceLocationUtil.make("celeritas", "shader_translucent_block_entities");
        public static final ResourceLocation SHADER_FAST_BLOCK_ENTITIES = ResourceLocationUtil.make("celeritas", "shader_fast_block_entities");
        public static final ResourceLocation SHADER_ITEM_GLINT = ResourceLocationUtil.make("celeritas", "shader_item_glint");
        public static final ResourceLocation SHADER_PARTICLE_PROGRAMS = ResourceLocationUtil.make("celeritas", "shader_particle_programs");
        public static final ResourceLocation SHADER_FBP_PLACEMENT = ResourceLocationUtil.make("celeritas", "shader_fbp_placement");
        public static final ResourceLocation SHADOW_BEAM_SUPPRESSION = ResourceLocationUtil.make("celeritas", "shadow_beam_suppression");
        public static final ResourceLocation FLAT_OCCLUSION_TRAVERSAL = ResourceLocationUtil.make("celeritas", "flat_occlusion_traversal");
        public static final ResourceLocation OPTIMIZED_TERRAIN_BATCHING = ResourceLocationUtil.make("celeritas", "optimized_terrain_batching");
        public static final ResourceLocation SEPARATE_TRANSLUCENT_SORT_RESULTS = ResourceLocationUtil.make("celeritas", "separate_translucent_sort_results");
        public static final ResourceLocation FAST_SHADER_SAMPLER_BINDING = ResourceLocationUtil.make("celeritas", "fast_shader_sampler_binding");
        public static final ResourceLocation DIRECT_SHADER_LIGHTMAP_BINDING = ResourceLocationUtil.make("celeritas", "direct_shader_lightmap_binding");
        public static final ResourceLocation CACHED_SHADER_BLEND_STATE = ResourceLocationUtil.make("celeritas", "cached_shader_blend_state");
        public static final ResourceLocation ENTITY_SHADER_STATE_CACHE = ResourceLocationUtil.make("celeritas", "entity_shader_state_cache");
        public static final ResourceLocation ENTITY_RENDER_STATE_BATCHING = ResourceLocationUtil.make("celeritas", "entity_render_state_batching");
        public static final ResourceLocation MODEL_PART_TRANSFORMS = ResourceLocationUtil.make("celeritas", "model_part_transforms");
        public static final ResourceLocation SRP_GPU_BATCHING = ResourceLocationUtil.make("celeritas", "srp_gpu_batching");
        public static final ResourceLocation SRP_PERSISTENT_UPLOADS = ResourceLocationUtil.make("celeritas", "srp_persistent_uploads");
        public static final ResourceLocation SRP_DISPLAY_LIST_TRACKING = ResourceLocationUtil.make("celeritas", "srp_display_list_tracking");
        public static final ResourceLocation BLOCK_ENTITY_STATE_CACHE = ResourceLocationUtil.make("celeritas", "block_entity_state_cache");
        public static final ResourceLocation BLOCK_ENTITY_FRUSTUM_CULLING = ResourceLocationUtil.make("celeritas", "block_entity_frustum_culling");
        public static final ResourceLocation SPAWNER_PREVIEW_CULLING = ResourceLocationUtil.make("celeritas", "spawner_preview_culling");
        public static final ResourceLocation SPAWNER_PREVIEW_DISTANCE = ResourceLocationUtil.make("celeritas", "spawner_preview_distance");
        public static final ResourceLocation SPAWNER_PREVIEW_GLINT = ResourceLocationUtil.make("celeritas", "spawner_preview_glint");
        public static final ResourceLocation SIGN_TEXT_CACHE = ResourceLocationUtil.make("celeritas", "sign_text_cache");
        public static final ResourceLocation FBP_PLACEMENT_LIGHTING = ResourceLocationUtil.make("celeritas", "fbp_placement_lighting");
        public static final ResourceLocation PARTICLE_CULLING = ResourceLocationUtil.make("celeritas", "particle_culling");
        public static final ResourceLocation FAST_PARTICLE_RENDERING = ResourceLocationUtil.make("celeritas", "fast_particle_rendering");
        public static final ResourceLocation PARTICLE_LIGHT_CACHE = ResourceLocationUtil.make("celeritas", "particle_light_cache");
        public static final ResourceLocation PBR_TERRAIN_TEXTURES = ResourceLocationUtil.make("celeritas", "pbr_terrain_textures");
        public static final ResourceLocation SHADOW_FRUSTUM_CACHE = ResourceLocationUtil.make("celeritas", "shadow_frustum_cache");
        public static final ResourceLocation BIOME_ID_CACHE = ResourceLocationUtil.make("celeritas", "biome_id_cache");
        public static final ResourceLocation RLFOLIAGE_COMPATIBILITY = ResourceLocationUtil.make("celeritas", "rlfoliage_compatibility");
        public static final ResourceLocation DISTANT_HORIZONS_COMPATIBILITY = ResourceLocationUtil.make("celeritas", "distant_horizons_compatibility");
        public static final ResourceLocation CPU_CAMERA_MATRICES = ResourceLocationUtil.make("celeritas", "cpu_camera_matrices");
    }
}
