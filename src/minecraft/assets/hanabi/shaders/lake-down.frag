#version 120
// Bloom, dual Kawase: downsample.
varying vec2 vUv;
uniform sampler2D uTex; uniform vec2 uTexel;
void main(){
  vec2 t = uTexel;
  vec3 c = texture2D(uTex, vUv).rgb*4. + texture2D(uTex, vUv+t).rgb + texture2D(uTex, vUv-t).rgb
         + texture2D(uTex, vUv+vec2(t.x, -t.y)).rgb + texture2D(uTex, vUv-vec2(t.x, -t.y)).rgb;
  gl_FragColor = vec4(min(c/8., 40.), 1.);
}
