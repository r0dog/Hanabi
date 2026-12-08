#version 120
// Night sky: gradient, nebula band, stars, three mountain ridges, lights on the far shore,
// the glow of recent bursts, and the firework trails accumulated in uTrail. Linear HDR.
varying vec2 vUv;
uniform vec2 uRes; uniform float uTime, uHy, uAspect;
uniform sampler2D uTrail;
uniform vec3 uLPos[4]; uniform vec3 uLCol[4];
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
float noise(vec2 p){
  vec2 i = floor(p), f = fract(p); f = f*f*(3.-2.*f);
  return mix(mix(hash(i), hash(i+vec2(1.,0.)), f.x), mix(hash(i+vec2(0.,1.)), hash(i+vec2(1.,1.)), f.x), f.y);
}
float fbm(vec2 p){ float a = .5, s = 0.; for (int i = 0; i < 5; i++) { s += a*noise(p); p = p*2.03+vec2(17.,9.); a *= .5; } return s; }

float ridge(float x, float seed){
  return fbm(vec2(x*1.7+seed, seed*.37)) + .32*fbm(vec2(x*6.1+seed*2.1, 4.2));
}
void main(){
  vec2 p = vUv*2.-1.;
  vec2 sp = vec2(p.x*uAspect, p.y);
  float el = vUv.y - uHy;
  float e = clamp(el/(1.-uHy), 0., 1.);

  vec3 col = mix(vec3(.036,.030,.060), vec3(.008,.013,.042), smoothstep(0., .40, e));
  col = mix(col, vec3(.0018,.0028,.0115), smoothstep(.28, 1., e));
  col += vec3(.17,.066,.034)*exp(-e*11.)*(.45+.55*exp(-p.x*p.x*1.8));

  float bx = sp.y-.62-sp.x*.26;
  float band = exp(-pow(bx*2.3, 2.));
  float neb = fbm(sp*1.7+vec2(0., uTime*.004));
  float dust = smoothstep(.35, .75, fbm(sp*3.3+vec2(5.2, 1.7)))*exp(-pow(bx*4.5, 2.));
  band *= 1.-.7*dust;
  col += (vec3(.030,.042,.110)*neb + vec3(.034,.022,.058)*fbm(sp*3.1+7.))*band*.55;

  float ext = .25+.75*smoothstep(0., .5, e);
  for (int L = 0; L < 3; L++) {
    float cell = L == 0 ? 26. : (L == 1 ? 13. : 6.5);
    vec2 gg = gl_FragCoord.xy/(cell*uRes.y/1080.) + float(L)*37.3;
    vec2 id = floor(gg), f = fract(gg);
    float h = hash(id+float(L)*5.1);
    float dens = L == 0 ? .15 : (L == 1 ? .13+.25*band : .07+.55*band);
    if (h < dens) {
      vec2 c = .15+.7*vec2(hash(id+3.1), hash(id+7.7));
      float d = length(f-c)*cell;
      float m = hash(id+1.9);
      float b = L == 0 ? pow(m, 7.)*2.4+.06 : (L == 1 ? pow(m, 3.)*.32+.025 : m*.08+.012);
      float r = .55+.75*sqrt(b);
      float tw = 1.-.25*min(b, 1.)*(.5+.5*sin(uTime*(1.+m*3.)+h*90.));
      vec3 sc = mix(vec3(.72,.82,1.), vec3(1.,.86,.72), hash(id+4.4));
      col += sc*(b*exp(-d*d/(r*r)) + b*b*.02*exp(-d/2.2))*tw*ext;
    }
  }

  vec3 haze = vec3(0.);
  for (int i = 0; i < 4; i++) {
    float d = distance(sp, vec2(uLPos[i].x*uAspect, uLPos[i].y));
    haze += uLCol[i]*uLPos[i].z*exp(-d*2.4);
  }
  col += haze*.11;

  float ax = abs(p.x);
  float env = .25+.75*smoothstep(.12, 1., ax);
  float mFar = (.03+.15*ridge(sp.x*.8, 3.7))*(.45+.55*env);
  float mMid = (.012+.20*ridge(sp.x*.7+1.3, 7.9))*smoothstep(.10, .95, ax)*.9;
  float mNear = .36*ridge(sp.x*.6, 11.3)*env*smoothstep(.34, 1., ax);
  mMid += (noise(vec2(sp.x*90., 9.))-.5)*.003*smoothstep(0., .02, mMid);
  mNear += (noise(vec2(sp.x*140., 3.))-.5)*.006*smoothstep(0., .02, mNear);
  vec3 mist = vec3(.05,.028,.036)+haze*.06;
  if (el < mFar) {
    vec3 mc = vec3(.013,.016,.038)+haze*.05+mist*exp(-el*40.);
    col = mix(col, mc, smoothstep(0., .004, mFar-el));
  }
  if (el < mMid) {
    vec3 mc = vec3(.007,.009,.023)+haze*.035+mist*.7*exp(-el*55.);
    col = mix(col, mc, smoothstep(0., .003, mMid-el));
  }
  if (el < mNear) {
    vec3 mc = vec3(.003,.004,.011)+haze*.022+mist*.35*exp(-el*70.);
    col = mix(col, mc, smoothstep(0., .003, mNear-el));
  }

  float sx = sp.x*70.; float sid = floor(sx);
  float sh = hash(vec2(sid, 5.3));
  float town = smoothstep(.42, .72, noise(vec2(sp.x*2.3+4., 1.7)));
  if (sh > .5 && el >= 0.) {
    float px = uRes.y/1080.;
    vec2 dpx = vec2((fract(sx)-.5)/70.*uRes.y*.5, (el-.003-.008*hash(vec2(sid, 9.1)))*uRes.y);
    float tw = .7+.3*sin(uTime*(1.+sh*5.)+sid);
    vec3 lc = mix(vec3(1.,.58,.22), vec3(.75,.9,1.), step(.93, sh));
    col += lc*exp(-dot(dpx, dpx)/(2.2*px*px))*3.2*town*tw;
  }

  col += texture2D(uTrail, vUv).rgb;
  gl_FragColor = vec4(max(col, 0.), 1.);
}
