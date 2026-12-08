#version 120
// Bloom, dual Kawase: upsample and blend with the level above.
varying vec2 vUv;
uniform sampler2D uTex, uBase; uniform vec2 uTexel; uniform float uMix;
void main(){
  vec2 t = uTexel;
  vec3 c = texture2D(uTex, vUv+vec2(-t.x*2., 0.)).rgb + texture2D(uTex, vUv+vec2(t.x*2., 0.)).rgb
         + texture2D(uTex, vUv+vec2(0., t.y*2.)).rgb + texture2D(uTex, vUv+vec2(0., -t.y*2.)).rgb
         + 2.*(texture2D(uTex, vUv+vec2(-t.x, t.y)).rgb + texture2D(uTex, vUv+vec2(t.x, t.y)).rgb
             + texture2D(uTex, vUv+vec2(t.x, -t.y)).rgb + texture2D(uTex, vUv+vec2(-t.x, -t.y)).rgb);
  gl_FragColor = vec4(mix(texture2D(uBase, vUv).rgb, c/12., uMix), 1.);
}
