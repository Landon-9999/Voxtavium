// SPDX-License-Identifier: LGPL-3.0-only
#version 150 compatibility

in vec3 partPosition;
in vec3 partNormal;
in vec2 partUv;
in float partIndex;
in vec3 partNormalBasis;
uniform bool rigidGroups;

layout(std140) uniform PartPoses {
    mat4 poses[256];
};
uniform int lightingEnabled;
uniform int lightMask;
uniform int normalMode;

vec3 illuminate(int index, vec3 eye, vec3 normal, vec3 ambient, vec3 diffuse) {
    vec4 position = gl_LightSource[index].position;
    vec3 direction;
    float attenuation = 1.0;
    if (position.w == 0.0) {
        direction = normalize(position.xyz);
    } else {
        vec3 delta = position.xyz / position.w - eye;
        float distance = length(delta);
        direction = distance > 0.0 ? delta / distance : vec3(0.0);
        attenuation = 1.0 / (gl_LightSource[index].constantAttenuation
                + gl_LightSource[index].linearAttenuation * distance
                + gl_LightSource[index].quadraticAttenuation * distance * distance);
    }
    if (gl_LightSource[index].spotCutoff != 180.0) {
        float cosine = max(dot(-direction, normalize(gl_LightSource[index].spotDirection)), 0.0);
        attenuation *= cosine >= gl_LightSource[index].spotCosCutoff
                ? pow(cosine, gl_LightSource[index].spotExponent) : 0.0;
    }
    return attenuation * (gl_LightSource[index].ambient.rgb * ambient
            + gl_LightSource[index].diffuse.rgb * diffuse * max(dot(normal, direction), 0.0));
}

void main() {
    mat4 pose = poses[int(partIndex)];
    if (pose[3][3] == 0.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    vec4 eye = gl_ModelViewMatrix * pose * vec4(partPosition, 1.0);
    gl_Position = gl_ProjectionMatrix * eye;
    mat3 normalMatrix = gl_NormalMatrix * mat3(pose);
    vec3 normal = normalMatrix * partNormal;
    if (normalMode == 2) normal = normalize(normal);
    else if (normalMode == 1) {
        vec3 basis = rigidGroups ? normalMatrix * partNormalBasis : normalMatrix[2];
        normal *= inversesqrt(dot(basis, basis));
    }
    vec4 color = gl_Color;
    if (lightingEnabled != 0) {
        vec3 ambient = lightingEnabled == 1 ? gl_Color.rgb : gl_FrontMaterial.ambient.rgb;
        vec4 diffuse = lightingEnabled == 1 ? gl_Color : gl_FrontMaterial.diffuse;
        vec3 light = gl_LightModel.ambient.rgb * ambient;
        if ((lightMask & 1) != 0) light += illuminate(0, eye.xyz, normal, ambient, diffuse.rgb);
        if ((lightMask & 2) != 0) light += illuminate(1, eye.xyz, normal, ambient, diffuse.rgb);
        color = vec4(gl_FrontMaterial.emission.rgb + light, diffuse.a);
    }
    gl_FrontColor = clamp(color, 0.0, 1.0);
    gl_BackColor = gl_FrontColor;
    gl_FrontSecondaryColor = vec4(0.0);
    gl_BackSecondaryColor = vec4(0.0);
    gl_TexCoord[0] = gl_TextureMatrix[0] * vec4(partUv, 0.0, 1.0);
    gl_TexCoord[1] = gl_TextureMatrix[1] * gl_MultiTexCoord1;
    gl_TexCoord[2] = gl_TextureMatrix[2] * gl_MultiTexCoord2;
    gl_FogFragCoord = abs(eye.z);
}
