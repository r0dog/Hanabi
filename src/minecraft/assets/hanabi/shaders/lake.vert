#version 120
// Full-target pass for the night lake scene (LakeScene). Vertices are already in clip space.
varying vec2 vUv;
void main(){ vUv = gl_MultiTexCoord0.xy; gl_Position = vec4(gl_Vertex.xy, 0., 1.); }
