#version 120
varying vec2 vUv; uniform sampler2D uTex; uniform vec4 uColor;
void main(){
  if (texture2D(uTex, vUv).a < .1) discard;
  gl_FragColor = uColor;
}
