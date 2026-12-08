#version 120
// To the screen: bloom, a trace of chromatic aberration, vignette, ACES tone mapping, gamma, dither.
varying vec2 vUv;
uniform sampler2D uScene, uBloom; uniform float uTime, uBloomAmt;
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
vec3 aces(vec3 x){ return clamp((x*(2.51*x+.03))/(x*(2.43*x+.59)+.14), 0., 1.); }
vec3 hdr(vec2 uv){
  uv = clamp(uv, vec2(.0005), vec2(.9995));
  vec3 c = texture2D(uScene, uv).rgb, b = texture2D(uBloom, uv).rgb;
  return mix(c, b, uBloomAmt) + b*uBloomAmt*1.6;
}
void main(){
  vec2 c = vUv-.5; float r2 = dot(c, c);
  float vig = 1.-.38*smoothstep(.12, .62, r2);
  vec2 cav = c*.0007;
  vec3 col = vec3(hdr(vUv+cav).r, hdr(vUv).g, hdr(vUv-cav).b);
  col = pow(aces(col*vig*1.15), vec3(1./2.2));
  col += (hash(gl_FragCoord.xy+fract(uTime)*100.)-.5)*.016;
  gl_FragColor = vec4(col, 1.);
}
