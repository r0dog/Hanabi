#version 120
// World effects: what a firework's burst lights up. Each pixel of the world is put back where it is from its
// depth, takes its facing from its neighbours, and is lit by up to four bursts.
// Drawn twice: with (DST_COLOR, ONE) the picture is multiplied by 1 + this, so textures keep their detail;
// then a little is added with (ONE, ONE), so that what the night leaves black is lit as well.
varying vec2 vUv;
uniform sampler2D uDepth;
uniform mat4 uInverse;     // clip space to the space the lights are given in (relative to the camera's place)
uniform vec4 uLight[4];    // place, reach
uniform vec3 uColor[4];    // colour times strength
uniform float uScale;
vec3 place(vec2 uv){
  vec4 p = uInverse*vec4(uv*2.-1., texture2D(uDepth, uv).r*2.-1., 1.);
  return p.xyz/p.w;
}
void main(){
  float z = texture2D(uDepth, vUv).r;
  if (z >= .999995) discard;                 // the sky is not lit; the glow layer covers it
  vec3 p = place(vUv);
  vec3 n = cross(dFdx(p), dFdy(p));
  float nl = length(n);
  n = nl > 1e-9 ? n/nl : vec3(0., 1., 0.);
  // it faces the camera: seen from a point on the near plane, since the space's origin is at the viewer's feet
  vec4 eye = uInverse*vec4(vUv*2.-1., -1., 1.);
  if (dot(n, p-eye.xyz/eye.w) > 0.) n = -n;
  vec3 sum = vec3(0.);
  for (int i = 0; i < 4; i++) {
    vec3 d = uLight[i].xyz-p;
    float dist = length(d), r = dist/max(uLight[i].w, 1e-3);
    float fall = 1./(1.+r*r);
    sum += uColor[i]*fall*(.35+.65*max(dot(n, d/max(dist, 1e-3)), 0.));
  }
  gl_FragColor = vec4(sum*uScale, 1.);
}
