#version 120
// World effects: the line around the flat shapes drawn by fx-flat. A shape's alpha says how well it is seen:
// 1 in the open, less behind a wall. The line takes the colour and the alpha of the shape it borders.
// Blend with (ONE, ONE) into the glow layer.
varying vec2 vUv;
uniform sampler2D uTex; uniform vec2 uTexel; uniform float uWidth;
void main(){
  vec4 here = texture2D(uTex, vUv);
  if (here.a > .01) discard;                 // inside a shape: nothing, the entity itself shows
  vec4 best = vec4(0.);
  float hits = 0.;
  for (int i = 0; i < 12; i++) {
    float a = float(i)*.5235988;
    vec4 s = texture2D(uTex, vUv+vec2(cos(a), sin(a))*uTexel*uWidth);
    if (s.a > best.a) best = s;
    hits += step(.01, s.a);
    s = texture2D(uTex, vUv+vec2(cos(a+.26), sin(a+.26))*uTexel*uWidth*.5);
    if (s.a > best.a) best = s;
    hits += step(.01, s.a);
  }
  if (hits < .5) discard;
  // a pixel that few samples reach lies at the line's outer edge: it fades out there
  gl_FragColor = vec4(best.rgb*best.a*smoothstep(0., .3, hits/24.), 1.);
}
