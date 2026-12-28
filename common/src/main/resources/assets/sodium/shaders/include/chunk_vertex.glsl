// The position of the vertex around the model origin
vec3 _vert_position;

// The block texture coordinate of the vertex
vec2 _vert_tex_diffuse_coord;

// The light texture coordinate of the vertex
ivec2 _vert_tex_light_coord;

// The color of the vertex
vec4 _vert_color;

// The "rdh factor" of the vertex, used when applying AO correction
vec4 _vert_rdh_factor;

// The index of the draw command which this vertex belongs to
uint _draw_id;

// The material bits for the primitive
uint _material_params;

const uint MATERIAL_OVERLAY_MASK = 8u;

float celeritas_overlayDepthScale(mat4 projection) {
    if ((_material_params & MATERIAL_OVERLAY_MASK) == 0u) return 0.0;
    const float texelSeparation = 1.0 / 16.0;
    float depthDeterminant = projection[2].z * projection[3].w - projection[2].w * projection[3].z;
    return abs(depthDeterminant) * texelSeparation;
}

uvec3 _get_relative_chunk_coord(uint pos) {
    // Packing scheme is defined by LocalSectionIndex
    return uvec3(pos) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u);
}

vec3 _get_draw_translation(uint pos) {
    return _get_relative_chunk_coord(pos) * vec3(16.0);
}

#ifdef USE_CHUNK_FADE
uniform float celeritas_SectionFade[200];

float celeritas_fadeAt(ivec3 cell) {
    int index = (cell.x * 10 + cell.z) * 2 + cell.y / 3;
    int shift = (cell.y % 3) * 8;
    return float((int(celeritas_SectionFade[index]) >> shift) & 255) / 255.0;
}

float celeritas_fadeEdge(float center, float neighbor, float weight) {
    return mix(center, max(center, neighbor), weight);
}

float celeritas_fadeColumn(ivec3 cell, ivec3 dy, float weight) {
    float center = celeritas_fadeAt(cell);
    if (weight == 0.0 || center == 1.0) return center;
    return celeritas_fadeEdge(center, celeritas_fadeAt(cell + dy), weight);
}

float celeritas_chunkFade() {
    if (celeritas_SectionFade[0] < 0.0) return 1.0;
    ivec3 cell = ivec3(_get_relative_chunk_coord(_draw_id)) + ivec3(1);
    vec3 delta = _vert_position - vec3(8.0);
    vec3 weight = smoothstep(vec3(4.0), vec3(8.0), abs(delta));
    ivec3 direction = ivec3(sign(delta));
    ivec3 dx = ivec3(direction.x, 0, 0);
    ivec3 dy = ivec3(0, direction.y, 0);
    ivec3 dz = ivec3(0, 0, direction.z);
    float center = celeritas_fadeColumn(cell, dy, weight.y);
    if (center == 1.0) return center;
    if (weight.x > 0.0) {
        center = celeritas_fadeEdge(center, celeritas_fadeColumn(cell + dx, dy, weight.y), weight.x);
    }
    if (weight.z == 0.0) return center;
    float across = celeritas_fadeColumn(cell + dz, dy, weight.y);
    if (weight.x > 0.0) {
        across = celeritas_fadeEdge(across, celeritas_fadeColumn(cell + dz + dx, dy, weight.y), weight.x);
    }
    return celeritas_fadeEdge(center, across, weight.z);
}
#endif

#ifdef USE_VERTEX_COMPRESSION
in uvec4 a_PosId;
in vec4 a_Color;
in vec2 a_TexCoord;
in ivec2 a_LightCoord;
in vec4 a_RdhFactor;

#if !defined(VERT_POS_SCALE)
#error "VERT_POS_SCALE not defined"
#elif !defined(VERT_POS_OFFSET)
#error "VERT_POS_OFFSET not defined"
#elif !defined(VERT_TEX_SCALE)
#error "VERT_TEX_SCALE not defined"
#endif

void _vert_init() {
    _vert_position = (vec3(a_PosId.xyz) * VERT_POS_SCALE + VERT_POS_OFFSET);
    _vert_tex_diffuse_coord = (a_TexCoord * VERT_TEX_SCALE);
    _vert_tex_light_coord = a_LightCoord;
    _vert_color = a_Color;
    _vert_rdh_factor = a_RdhFactor;

    _draw_id = (a_PosId.w >> 8u) & 0xFFu;
    _material_params = (a_PosId.w >> 0u) & 0xFFu;
}

#else

in vec3 a_PosId;
in vec4 a_Color;
in vec2 a_TexCoord;
in uint a_LightCoord;
in vec4 a_RdhFactor;

void _vert_init() {
    _vert_position = a_PosId;
    _vert_tex_diffuse_coord = a_TexCoord;
    _vert_color = a_Color;
    _vert_rdh_factor = a_RdhFactor;

    uint packed_draw_params = (a_LightCoord & 0xFFFFu);
    // Vertex Material
    _material_params = (packed_draw_params) & 0xFFu;

    // Vertex Mesh ID
    _draw_id  = (packed_draw_params >> 8) & 0xFFu;

    // Vertex Light
    _vert_tex_light_coord = ivec2((uvec2((a_LightCoord >> 16) & 0xFFFFu) >> uvec2(0, 8)) & uvec2(0xFFu));
}
#endif
