#version 120
// World effects: a soft round light that faces the camera (the flash of a burst).
// gl_Vertex.xy = corner (-1..1).
uniform vec3 uOrigin; uniform float uRadius; uniform vec2 uView;
varying vec2 vAt;
void main(){
  vec4 c = gl_ModelViewProjectionMatrix*vec4(uOrigin, 1.);
  if (c.w < .05) { gl_Position = vec4(2., 2., 2., 1.); vAt = vec2(2.); return; }
  vec2 size = uRadius*vec2(gl_ProjectionMatrix[0][0], gl_ProjectionMatrix[1][1]);
  gl_Position = vec4(c.xy+gl_Vertex.xy*size, min(c.z, c.w*.99999), c.w);
  vAt = gl_Vertex.xy;
}
