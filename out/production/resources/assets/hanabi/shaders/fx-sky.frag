#version 120
// World effects: the night sky of the menu's lake over the world. Stars in three sizes whose brightness
// follows a power law, so a few are bright and most are faint, and a band of the Milky Way with dark dust lanes.
// Blend with (SRC_ALPHA, ONE) over the sky's own colour.
varying vec3 vDir;
uniform float uTime, uBright, uBand, uHeight;
uniform vec3 uUp;          // the world's up, in the sky's own turning frame
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
float hash3(vec3 p){ p = fract(p*vec3(.1031, .1030, .0973)); p += dot(p, p.yxz+33.33); return fract((p.x+p.y)*p.z); }
float noise(vec3 p){
  vec3 i = floor(p), f = fract(p); f = f*f*(3.-2.*f);
  return mix(mix(mix(hash3(i), hash3(i+vec3(1., 0., 0.)), f.x), mix(hash3(i+vec3(0., 1., 0.)), hash3(i+vec3(1., 1., 0.)), f.x), f.y),
             mix(mix(hash3(i+vec3(0., 0., 1.)), hash3(i+vec3(1., 0., 1.)), f.x), mix(hash3(i+vec3(0., 1., 1.)), hash3(i+vec3(1., 1., 1.)), f.x), f.y), f.z);
}
float fbm(vec3 p){ float a = .5, s = 0.; for (int i = 0; i < 4; i++) { s += a*noise(p); p = p*2.03+vec3(17., 9., 4.); a *= .5; } return s; }
vec3 onFace(int k, float s, vec2 c){ return normalize(k == 0 ? vec3(s, c) : (k == 1 ? vec3(c.x, s, c.y) : vec3(c, s))); }
void main(){
  vec3 d = normalize(vDir);
  // the Milky Way lies along a great circle
  float bx = dot(d, normalize(vec3(.34, .52, .78)));
  float band = exp(-pow(bx*4.2, 2.));
  float dust = smoothstep(.35, .75, fbm(d*5.2+vec3(5.2, 1.7, 3.1)))*exp(-pow(bx*8., 2.));
  band *= (1.-.7*dust)*uBand;
  vec3 col = (vec3(.030, .042, .110)*fbm(d*2.7)+vec3(.034, .022, .058)*fbm(d*4.9+7.))*band*1.5;

  // stars: the direction falls on one face of a cube, which is cut into cells that hold at most one star each
  vec3 a = abs(d);
  int k; float s; vec2 uv;
  if (a.x >= a.y && a.x >= a.z) { k = 0; s = sign(d.x); uv = d.yz/a.x; }
  else if (a.y >= a.z) { k = 1; s = sign(d.y); uv = d.xz/a.y; }
  else { k = 2; s = sign(d.z); uv = d.xy/a.z; }
  float perRadian = gl_ProjectionMatrix[1][1]*uHeight*.5;          // pixels
  for (int L = 0; L < 3; L++) {
    float cells = L == 0 ? 40. : (L == 1 ? 80. : 160.);
    vec2 gg = (uv*.5+.5)*cells;
    vec2 cell = floor(gg), id = cell+(float(k)*2.+s)*211.+float(L)*37.3;
    float h = hash(id+float(L)*5.1);
    float dens = L == 0 ? .15 : (L == 1 ? .13+.25*band : .07+.55*band);
    if (h < dens) {
      vec2 c = .15+.7*vec2(hash(id+3.1), hash(id+7.7));
      float dist = length(d-onFace(k, s, (cell+c)/cells*2.-1.))*perRadian;
      float m = hash(id+1.9);
      float b = L == 0 ? pow(m, 7.)*2.4+.06 : (L == 1 ? pow(m, 3.)*.32+.025 : m*.08+.012);
      float r = .6+.8*sqrt(b);
      float tw = 1.-.25*min(b, 1.)*(.5+.5*sin(uTime*(1.+m*3.)+h*90.));
      vec3 sc = mix(vec3(.72, .82, 1.), vec3(1., .86, .72), hash(id+4.4));
      col += sc*(b*exp(-dist*dist/(r*r))+b*b*.02*exp(-dist/2.2))*tw;
    }
  }
  // near the horizon the air takes most of the light
  col *= .12+.88*smoothstep(-.02, .45, dot(d, uUp));
  gl_FragColor = vec4(col*3.2, uBright);
}
