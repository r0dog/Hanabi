#version 120
#extension GL_ARB_shader_texture_lod : enable
// The scene: sky above the horizon, its rippled reflection below. Linear HDR.
varying vec2 vUv;
uniform sampler2D uSky, uSim;
uniform vec4 uRegion; uniform vec2 uSimTexel;
uniform float uTime, uHy, uAspect, uT, uCamH, uSkyH;
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
float noise(vec2 p){
  vec2 i = floor(p), f = fract(p); f = f*f*(3.-2.*f);
  return mix(mix(hash(i), hash(i+vec2(1.,0.)), f.x), mix(hash(i+vec2(0.,1.)), hash(i+vec2(1.,1.)), f.x), f.y);
}
float fbm(vec2 p){ float a = .5, s = 0.; for (int i = 0; i < 5; i++) { s += a*noise(p); p = p*2.03+vec2(17.,9.); a *= .5; } return s; }

void main(){
  if (vUv.y >= uHy) { gl_FragColor = vec4(texture2D(uSky, vUv).rgb, 1.); return; }
  vec2 p = vUv*2.-1.; float hyN = uHy*2.-1.;
  float dy = max(hyN-p.y, 1e-4);
  float z = uCamH/(dy*uT), x = p.x*uAspect*uT*z;
  vec2 w = vec2(x, z); float t = uTime;
  vec2 q = vec2(w.x, w.y*.45);
  vec2 s;
  s.x = noise(q*1.1+vec2(t*.22, t*.31)) + .5*noise(q*2.7+vec2(-t*.3, t*.27)+13.) + .25*noise(q*6.1+vec2(t*.45, -t*.5)+47.) - .875;
  s.y = noise(q*1.1+vec2(-t*.19, t*.33)+71.) + .5*noise(q*2.7+vec2(t*.28, t*.24)+91.) + .25*noise(q*6.1+vec2(-t*.4, t*.55)+5.) - .875;
  s *= .085/(1.+z*.02);

  float rip = 0.;
  vec2 suv = (w-uRegion.xy)/uRegion.zw;
  if (suv.x > 0. && suv.x < 1. && suv.y > 0. && suv.y < 1.) {
    float hl = texture2D(uSim, suv-vec2(uSimTexel.x, 0.)).r, hr = texture2D(uSim, suv+vec2(uSimTexel.x, 0.)).r;
    float hd = texture2D(uSim, suv-vec2(0., uSimTexel.y)).r, hu = texture2D(uSim, suv+vec2(0., uSimTexel.y)).r;
    vec2 g = vec2(hr-hl, hu-hd);
    s += g*1.5; rip = g.y-g.x*.3;
  }

  float e = uHy-vUv.y;
  float dz = fract(52.9829189*fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715))));
  vec3 refl = vec3(0.); float ws = 0.;
  // Several samples along the view direction stretch bright points into vertical streaks.
  // The blur level follows the sample spacing, so the streaks do not band.
  float lod = clamp(log2(e*.42/10.*uSkyH)+.8, 1., 5.);
  for (int k = 0; k < 10; k++) {
    float f = (float(k)+dz)/10.;
    float ek = e*(1.-.42*f) + s.y*(.5+.9*f)*(.25+e*3.);
    vec2 r = vec2(vUv.x+s.x*(.04+.55*e)*(1.+f), uHy+max(ek, .0015));
    float wk = 1.-.6*f;
    vec4 sk = texture2DLod(uSky, r, lod);
    refl += sk.rgb*sk.a*wk; ws += wk;
  }
  refl /= ws;

  float graz = clamp(dy*uT, 0., 1.);
  float fres = mix(.30, .96, pow(max(1.-graz*1.55, 0.), 2.));
  vec3 col = refl*fres + vec3(.0018,.003,.009);
  col += vec3(.10,.15,.26)*max(rip, 0.)*2.2;
  col = mix(col, texture2DLod(uSky, vec2(vUv.x, uHy+.004), 3.).rgb*.8+vec3(.008,.008,.016), exp(-e*90.)*.6);
  gl_FragColor = vec4(max(col, 0.), 1.);
}
