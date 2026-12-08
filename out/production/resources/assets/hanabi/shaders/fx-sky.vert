#version 120
// World effects: the night sky, drawn on a box around the camera that turns with the stars.
varying vec3 vDir;
void main(){ vDir = gl_Vertex.xyz; gl_Position = ftransform(); }
