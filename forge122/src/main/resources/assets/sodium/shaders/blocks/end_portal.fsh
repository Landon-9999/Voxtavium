#version 120

uniform sampler2D u_Sky;
uniform sampler2D u_Stars;
uniform sampler2D u_Lightmap;
uniform bool u_Lit;
uniform int u_FogMode;
uniform int u_Layers;
uniform float u_Time;
uniform float u_AlphaRef;
uniform vec4 u_Transform[16];
uniform vec3 u_Color[16];
varying vec3 v_Clip;
varying vec2 v_Light;
varying float v_EyeZ;

vec2 coordinates(vec2 p, vec4 layer) {
    return mat2(layer.x, layer.y, -layer.y, layer.x) * p + vec2(layer.z, 0.5 + u_Time * layer.w);
}

float visibility() {
    float depth = abs(v_EyeZ);
    if (u_FogMode == 9729) return clamp((gl_Fog.end - depth) * gl_Fog.scale, 0.0, 1.0);
    float density = gl_Fog.density * depth;
    if (u_FogMode == 2048) return exp(-density);
    if (u_FogMode == 2049) return exp(-density * density);
    return 1.0;
}

void main() {
    vec2 p = v_Clip.xy / v_Clip.z;
    vec4 sky = texture2D(u_Sky, coordinates(p, u_Transform[0]));
    bool covered = sky.a > u_AlphaRef;
    float opacity = covered ? sky.a : 0.0;
    vec3 color = sky.rgb * u_Color[0] * opacity;
    for (int i = 1; i < u_Layers; i++) {
        vec4 stars = texture2D(u_Stars, coordinates(p, u_Transform[i]));
        if (stars.a > u_AlphaRef) {
            color += stars.rgb * u_Color[i];
            covered = true;
        }
    }
    if (!covered) discard;
    if (u_Lit) color *= texture2D(u_Lightmap, v_Light).rgb;
    gl_FragColor = vec4(mix(gl_Fog.color.rgb * opacity, color, visibility()), opacity);
}
