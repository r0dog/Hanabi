#version 120
// World effects (WorldFx): adds a layer onto the picture. Blend with (ONE, ONE).
// With uOwn the layer's alpha says what to add: 1 where the light is only in the layer (fireworks, outlines),
// 0 where the world already shows it (overlays), which get the blurred glow and nothing more.
varying vec2 vUv;
uniform sampler2D uTex; uniform float uGain, uOwn;
void main(){
  vec4 t = texture2D(uTex, vUv);
  gl_FragColor = vec4(t.rgb*uGain*mix(1., min(t.a, 1.), uOwn), 1.);
}
