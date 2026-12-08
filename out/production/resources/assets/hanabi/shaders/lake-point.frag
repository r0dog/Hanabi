#version 120
varying vec3 vCol; varying vec4 vL;
void main(){
  float dy = vL.y-clamp(vL.y, 0., vL.z);
  float a = max(1.-length(vec2(vL.x, dy))/vL.w, 0.);
  // Alpha adds up under additive blending; the lake reflection weights by it (see lake-scene.frag).
  gl_FragColor = vec4(vCol*a*a, 1.);
}
