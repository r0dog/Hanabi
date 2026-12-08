#version 120
// World effects: a shock wave. A ring that grows from a point bends the picture behind it, as a lens does,
// and carries a thin bright edge.
varying vec2 vUv;
uniform sampler2D uScene;
uniform vec2 uView;        // viewport in pixels
uniform vec4 uRing;        // centre x, y, radius, thickness, in pixels
uniform vec4 uTone;        // rgb of the edge, strength (1 at the start, 0 when the wave is gone)
void main(){
  vec2 p = vUv*uView-uRing.xy;
  float d = length(p);
  float x = (d-uRing.z)/max(uRing.w, 1.);
  float ring = exp(-x*x);
  if (ring < .004) discard;
  vec2 dir = d > 1e-3 ? p/d : vec2(0.);
  // the slope of the ring's profile pushes the picture outward ahead of it and inward behind it
  float bend = -2.*x*ring*uRing.w*.55*uTone.a;
  vec3 c = vec3(texture2D(uScene, vUv+dir*bend*1.12/uView).r, texture2D(uScene, vUv+dir*bend/uView).g,
                texture2D(uScene, vUv+dir*bend*.88/uView).b);
  float edge = exp(-(x-.35)*(x-.35)*9.);
  gl_FragColor = vec4(c+uTone.rgb*edge*.22*uTone.a, 1.);
}
