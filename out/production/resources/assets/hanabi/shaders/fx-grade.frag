#version 120
// World effects: the Ambience grade. Shadows lean to the chosen colour and highlights to its warm opposite,
// each kept at the brightness it had; then contrast, saturation and a vignette.
varying vec2 vUv;
uniform sampler2D uScene;
uniform vec3 uTint;        // the chosen colour
uniform vec4 uGrade;       // toning 0..1, contrast 0..1, saturation (1 = as is), vignette 0..1
uniform float uAspect;
float luma(vec3 c){ return dot(c, vec3(.2126, .7152, .0722)); }
void main(){
  vec3 c = texture2D(uScene, vUv).rgb;
  float l = luma(c);
  vec3 cool = uTint/max(luma(uTint), .05);
  vec3 opposite = vec3(1.)-uTint*.6;
  vec3 warm = opposite/max(luma(opposite), .05);
  c *= mix(vec3(1.), cool, uGrade.x*(1.-smoothstep(0., .55, l)));
  c *= mix(vec3(1.), warm, uGrade.x*.45*smoothstep(.5, 1., l));
  c = mix(vec3(luma(c)), c, uGrade.z);
  // contrast about a dark grey, as a power, so that a night scene keeps its blacks apart
  c = pow(max(c, 0.)/.25, vec3(1.+uGrade.y*.5))*.25;
  vec2 q = (vUv-.5)*vec2(mix(1., uAspect, .5), 1.);
  c *= 1.-uGrade.w*.75*smoothstep(.38, 1.05, length(q)*1.25);
  gl_FragColor = vec4(clamp(c, 0., 1.), 1.);
}
