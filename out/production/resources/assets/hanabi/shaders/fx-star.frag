#version 120
varying vec3 vColor; varying float vSide;
void main(){
  float a = 1.-abs(vSide);
  gl_FragColor = vec4(vColor*a*a, 1.);
}
