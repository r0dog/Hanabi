#version 120
varying vec2 vAt; uniform vec3 uColor;
void main(){
  float d = dot(vAt, vAt);
  gl_FragColor = vec4(uColor*exp(-d*5.)*max(1.-d, 0.), 1.);
}
