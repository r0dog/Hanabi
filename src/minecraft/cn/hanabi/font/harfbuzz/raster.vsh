#version 120
varying vec3 uv;
varying vec4 tint;

void main() {
    gl_Position = ftransform();
    uv = gl_MultiTexCoord0.xyz;
    tint = gl_Color;
}
