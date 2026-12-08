#version 120
// World effects: an entity as a flat shape, for its glowing outline.
varying vec2 vUv;
void main(){ vUv = (gl_TextureMatrix[0]*gl_MultiTexCoord0).xy; gl_Position = ftransform(); }
