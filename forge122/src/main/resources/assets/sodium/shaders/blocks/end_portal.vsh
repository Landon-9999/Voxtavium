#version 120

varying vec3 v_Clip;
varying vec2 v_Light;
varying float v_EyeZ;

void main() {
    gl_Position = ftransform();
    v_Clip = gl_Position.xyw;
    v_Light = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    v_EyeZ = (gl_ModelViewMatrix * gl_Vertex).z;
}
