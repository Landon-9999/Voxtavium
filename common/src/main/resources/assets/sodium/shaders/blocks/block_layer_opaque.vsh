#version 330 core

#import <sodium:include/fog.glsl>
#import <sodium:include/chunk_vertex.glsl>
#import <sodium:include/chunk_overlay.glsl>
#import <sodium:include/chunk_matrices.glsl>
#import <sodium:include/chunk_material.glsl>

out vec4 v_Color;
out vec4 v_RdhFactor;
out vec2 v_QuadCoord;
out vec2 v_TexCoord;

#ifdef CELERITAS_BLOCK_EMISSIVES
in vec2 a_EmissiveTexCoord;
out vec2 v_EmissiveTexCoord;
#endif

#ifdef USE_CHUNK_FADE
out float v_ChunkFade;
#endif

out float v_MaterialMipBias;
#ifdef USE_FRAGMENT_DISCARD
out float v_MaterialAlphaCutoff;
#endif

#if defined(USE_FOG_POSTMODERN)
out float v_SphericalFragDistance;
out float v_CylindricalFragDistance;
#elif defined(USE_FOG)
out float v_FragDistance;
#endif

uniform int u_FogShape;

uniform vec3 u_RegionOffset;

#ifndef CELERITAS_NO_LIGHTMAP
uniform sampler2D u_LightTex; // The light map texture sampler

vec4 _sample_lightmap(sampler2D lightMap, vec2 uv) {
    return texture(lightMap, clamp(uv / 256.0, vec2(0.5 / 16.0), vec2(15.5 / 16.0)));
}

#ifdef CELERITAS_DYNAMIC_LIGHT_VECTORS
uniform int celeritas_DynamicLightCount;
uniform float celeritas_DynamicLightRangeSquared;
#if CELERITAS_DYNAMIC_LIGHTS_UBO
layout(std140) uniform celeritas_DynamicLightData {
    vec4 celeritas_DynamicLights[CELERITAS_DYNAMIC_LIGHT_VECTORS];
};
#else
uniform vec4 celeritas_DynamicLights[CELERITAS_DYNAMIC_LIGHT_VECTORS];
#endif

float celeritas_dynamic_block_light(vec3 position, float blockLight) {
    if (celeritas_DynamicLightCount == 0 || blockLight >= 240.0
            || dot(position, position) > celeritas_DynamicLightRangeSquared) {
        return blockLight;
    }

    int count = celeritas_DynamicLightCount;
    int node = count + ((count + 3) >> 2);
    int i = 0;
    while (i < count) {
        int end = count;
        if (count > CELERITAS_LIGHT_LEAF_SIZE) {
            vec4 lower = celeritas_DynamicLights[node];
            vec4 upper = celeritas_DynamicLights[node + 1];
            end = int(lower.w);
            if (any(lessThan(position, lower.xyz)) || any(greaterThan(position, upper.xyz))) {
                i = end;
                node = int(upper.w);
                continue;
            }
            node += 2;
            if (end - i > CELERITAS_LIGHT_LEAF_SIZE) continue;
        }
        for (; i < end; i++) {
            vec4 light = celeritas_DynamicLights[i];
            vec3 delta = position - light.xyz;
            float distanceSquared = dot(delta, delta);
            float radius = celeritas_DynamicLights[count + (i >> 2)][i & 3];
            if (distanceSquared < radius * radius) {
                float contribution = light.w * (1.0 - sqrt(distanceSquared) / radius) * 16.0;
                blockLight = max(blockLight, contribution);
            }
        }
    }

    return blockLight;
}
#endif
#endif

void main() {
    _vert_init();

    // Transform the chunk-local vertex position into world model space
    vec3 translation = u_RegionOffset + _get_draw_translation(_draw_id);
    vec3 position = _vert_position + translation;
    vec4 viewPosition = u_ModelViewMatrix * vec4(position, 1.0);

#if defined(USE_FOG_POSTMODERN)
    v_SphericalFragDistance = getFragDistance(FOG_SHAPE_SPHERICAL, viewPosition.xyz);
    v_CylindricalFragDistance = getFragDistance(FOG_SHAPE_CYLINDRICAL, position);
#elif defined(USE_FOG)
    v_FragDistance = u_FogShape == FOG_SHAPE_CYLINDRICAL
            ? getFragDistance(FOG_SHAPE_CYLINDRICAL, position)
            : getFragDistance(FOG_SHAPE_SPHERICAL, viewPosition.xyz);
#endif

    // Transform the vertex position into model-view-projection space
    gl_Position = u_ProjectionMatrix * viewPosition;
    gl_Position.z -= celeritas_overlayClipBias(celeritas_overlayDepthScale(u_ProjectionMatrix), gl_Position.w);

    // Add the light color to the vertex color, and pass the texture coordinates to the fragment shader
    v_RdhFactor = _vert_rdh_factor * 2.0;
#ifdef CELERITAS_NO_LIGHTMAP
    v_Color = _vert_color;
#else
    vec2 lightCoord = vec2(_vert_tex_light_coord);
#ifdef CELERITAS_DYNAMIC_LIGHT_VECTORS
    lightCoord.x = celeritas_dynamic_block_light(position, lightCoord.x);
#endif
    vec4 lightColor = _sample_lightmap(u_LightTex, lightCoord);
    v_Color = _vert_color * lightColor;
    v_RdhFactor.rgb *= lightColor.rgb;
#endif

    int corner = gl_VertexID & 3;
    v_QuadCoord = vec2(corner >= 2 ? 1.0 : 0.0,
            corner == 1 || corner == 2 ? 1.0 : 0.0);
    v_TexCoord = _vert_tex_diffuse_coord;
#ifdef CELERITAS_BLOCK_EMISSIVES
#ifdef USE_VERTEX_COMPRESSION
    v_EmissiveTexCoord = (a_EmissiveTexCoord - 1.0) / 32768.0;
#else
    v_EmissiveTexCoord = a_EmissiveTexCoord;
#endif
#endif

    v_MaterialMipBias = _material_mip_bias(_material_params);
#ifdef USE_FRAGMENT_DISCARD
    v_MaterialAlphaCutoff = _material_alpha_cutoff(_material_params);
#endif
#ifdef USE_CHUNK_FADE
    v_ChunkFade = celeritas_chunkFade();
#endif
}
