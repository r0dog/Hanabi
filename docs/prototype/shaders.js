// 夜空与花火 —— 着色器。片元部分按 GLSL 1.20 也能写的方式组织，方便之后搬进 assets/hanabi/shaders。
window.GLSL = (function () {
  const HEAD = `#version 300 es
precision highp float;
`;
  const NOISE = `
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
float noise(vec2 p){
  vec2 i = floor(p), f = fract(p); f = f*f*(3.-2.*f);
  return mix(mix(hash(i), hash(i+vec2(1.,0.)), f.x), mix(hash(i+vec2(0.,1.)), hash(i+vec2(1.,1.)), f.x), f.y);
}
float fbm(vec2 p){ float a = .5, s = 0.; for (int i = 0; i < 5; i++) { s += a*noise(p); p = p*2.03+vec2(17.,9.); a *= .5; } return s; }
`;

  const quadVert = HEAD + `
in vec2 aPos; out vec2 vUv;
void main(){ vUv = aPos*.5+.5; gl_Position = vec4(aPos, 0., 1.); }`;

  // ---- 夜空：渐变、星云、星星、山脊、岸边灯火、烟花拖尾、发光字标 ----
  const sky = HEAD + NOISE + `
in vec2 vUv; out vec4 o;
uniform vec2 uRes; uniform float uTime, uHy, uAspect;
uniform sampler2D uTrail, uTitle;
uniform vec4 uTitleRect; uniform float uTitleGlow;
uniform vec3 uLPos[4]; uniform vec3 uLCol[4];

float ridge(float x, float seed){
  return fbm(vec2(x*1.7+seed, seed*.37)) + .32*fbm(vec2(x*6.1+seed*2.1, 4.2));
}
void main(){
  vec2 p = vUv*2.-1.;
  vec2 sp = vec2(p.x*uAspect, p.y);
  float el = vUv.y - uHy;
  float e = clamp(el/(1.-uHy), 0., 1.);

  vec3 col = mix(vec3(.050,.030,.064), vec3(.010,.014,.046), smoothstep(0., .40, e));
  col = mix(col, vec3(.0018,.0028,.0115), smoothstep(.28, 1., e));
  col += vec3(.17,.066,.034)*exp(-e*11.)*(.45+.55*exp(-p.x*p.x*1.8));

  float band = exp(-pow((sp.y-.62-sp.x*.26)*2.3, 2.));
  float neb = fbm(sp*1.7+vec2(0., uTime*.004));
  col += (vec3(.035,.042,.115)*neb + vec3(.055,.022,.064)*fbm(sp*3.1+7.))*band*.55;

  vec2 g = gl_FragCoord.xy/(uRes.y/90.);
  for (int L = 0; L < 2; L++) {
    vec2 gg = g*(L == 0 ? 1. : 2.3)+float(L)*37.;
    vec2 id = floor(gg), f = fract(gg)-.5;
    float h = hash(id);
    float th = L == 0 ? .94 : .90;
    if (h > th) {
      vec2 off = (vec2(hash(id+3.1), hash(id+7.7))-.5)*.7;
      float d = length(f-off);
      float tw = .65+.35*sin(uTime*(.8+h*4.)+h*60.);
      float b = (h-th)/(1.-th);
      col += mix(vec3(.7,.8,1.), vec3(1.,.85,.7), hash(id+1.3))
           * smoothstep(L == 0 ? .11 : .16, 0., d)*tw*(.15+b*b)*(L == 0 ? 2.6 : .7)*(.3+.7*e+band*.8);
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
  float mNear = .36*ridge(sp.x*.6, 11.3)*env*smoothstep(.34, 1., ax);
  if (el < mFar) {
    vec3 mc = vec3(.011,.013,.032)+haze*.05+vec3(.05,.024,.03)*exp(-el*40.);
    col = mix(col, mc, smoothstep(0., .004, mFar-el));
  }
  if (el < mNear) {
    vec3 mc = vec3(.0035,.0045,.012)+haze*.022;
    col = mix(col, mc, smoothstep(0., .004, mNear-el));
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

  col += texture(uTrail, vUv).rgb;

  vec2 tuv = (vUv-uTitleRect.xy)/uTitleRect.zw*.5+.5;
  if (tuv.x > 0. && tuv.x < 1. && tuv.y > 0. && tuv.y < 1.) {
    float a = texture(uTitle, tuv).r;
    float fl = .82+.36*noise(vec2(tuv.x*70., uTime*3.)+tuv.y*24.);
    col += mix(vec3(1.,.55,.20), vec3(1.,.94,.84), a)*a*uTitleGlow*2.1*fl;
  }
  o = vec4(max(col, 0.), 1.);
}`;

  // ---- 烟花拖尾的余辉衰减：蓝色衰减得最快，拖尾会从本色冷却成余烬的橙红 ----
  const decay = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uPrev; uniform vec3 uDecay;
void main(){ o = vec4(max(texture(uPrev, vUv).rgb*uDecay-.0004, 0.), 1.); }`;

  // ---- 烟花粒子：每粒是一段从上一帧位置到当前位置的胶囊形光迹，所以拖尾是连续的线 ----
  const pointVert = HEAD + `
in vec2 aCorner;
in vec3 aPos; in vec3 aPrev; in vec4 aCol; in float aTrail;
uniform float uAspect, uT, uHyN, uPx, uGain, uSize, uTrailMode; uniform vec2 uRes;
out vec3 vCol; out vec4 vL;
void main(){
  float z0 = max(aPos.z, .1), z1 = max(aPrev.z, .1);
  vec2 p0 = (vec2(aPos.x/(z0*uAspect*uT), uHyN+aPos.y/(z0*uT))*.5+.5)*uRes;
  vec2 p1 = (vec2(aPrev.x/(z1*uAspect*uT), uHyN+aPrev.y/(z1*uT))*.5+.5)*uRes;
  vec2 d = p0-p1; float len = length(d);
  vec2 dir = len > 1e-3 ? d/len : vec2(0., 1.);
  float w = aCol.a*uPx/z0*uSize*.5;
  float hw = max(w, .8);
  float along = aCorner.y > 0. ? len+hw : -hw;
  vec2 pos = p1+dir*along+vec2(-dir.y, dir.x)*aCorner.x*hw;
  vL = vec4(aCorner.x*hw, along, len, hw);
  vCol = aCol.rgb*uGain*mix(1., aTrail, uTrailMode)*min(1., w/hw);
  gl_Position = vec4(pos/uRes*2.-1., 0., 1.);
}`;
  const pointFrag = HEAD + `
in vec3 vCol; in vec4 vL; out vec4 o;
void main(){
  float dy = vL.y-clamp(vL.y, 0., vL.z);
  float a = max(1.-length(vec2(vL.x, dy))/vL.w, 0.);
  o = vec4(vCol*a*a, 1.);
}`;

  // ---- 湖面：波动方程 ----
  const sim = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uPrev; uniform vec2 uTexel;
uniform vec4 uDrop[8]; uniform int uDropN;
void main(){
  vec4 c = texture(uPrev, vUv);
  float avg = .25*(texture(uPrev, vUv+vec2(uTexel.x, 0.)).r + texture(uPrev, vUv-vec2(uTexel.x, 0.)).r
                 + texture(uPrev, vUv+vec2(0., uTexel.y)).r + texture(uPrev, vUv-vec2(0., uTexel.y)).r);
  float vel = (c.g+(avg-c.r)*2.)*.988;
  float h = (c.r+vel)*.9985;
  for (int i = 0; i < uDropN; i++) {
    vec2 d = (vUv-uDrop[i].xy)/uTexel;
    h += uDrop[i].z*exp(-dot(d, d)/(uDrop[i].w*uDrop[i].w));
  }
  vec2 m = smoothstep(0., .03, vUv)*smoothstep(1., .97, vUv);
  o = vec4(h*m.x*m.y, vel, 0., 1.);
}`;

  // ---- 场景合成：地平线以上取夜空，以下是带涟漪的倒影 ----
  const scene = HEAD + NOISE + `
in vec2 vUv; out vec4 o;
uniform sampler2D uSky, uSim;
uniform vec4 uRegion; uniform vec2 uSimTexel;
uniform float uTime, uHy, uAspect, uT, uCamH;
void main(){
  if (vUv.y >= uHy) { o = vec4(texture(uSky, vUv).rgb, 1.); return; }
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
    float hl = texture(uSim, suv-vec2(uSimTexel.x, 0.)).r, hr = texture(uSim, suv+vec2(uSimTexel.x, 0.)).r;
    float hd = texture(uSim, suv-vec2(0., uSimTexel.y)).r, hu = texture(uSim, suv+vec2(0., uSimTexel.y)).r;
    vec2 g = vec2(hr-hl, hu-hd);
    s += g*1.5; rip = g.y-g.x*.3;
  }

  float e = uHy-vUv.y;
  float dz = fract(52.9829189*fract(dot(gl_FragCoord.xy, vec2(.06711056, .00583715))));
  vec3 refl = vec3(0.); float ws = 0.;
  // 沿视线方向取多个样本，把亮点拉成竖直的光柱；模糊层级按样本间距取，避免出现条纹
  float lod = clamp(log2(e*.42/10.*float(textureSize(uSky, 0).y))+.8, 1., 5.);
  for (int k = 0; k < 10; k++) {
    float f = (float(k)+dz)/10.;
    float ek = e*(1.-.42*f) + s.y*(.5+.9*f)*(.25+e*3.);
    vec2 r = vec2(vUv.x+s.x*(.04+.55*e)*(1.+f), uHy+max(ek, .0015));
    float wk = 1.-.6*f;
    refl += textureLod(uSky, r, lod).rgb*wk; ws += wk;
  }
  refl /= ws;

  float graz = clamp(dy*uT, 0., 1.);
  float fres = mix(.30, .96, pow(max(1.-graz*1.55, 0.), 2.));
  vec3 col = refl*fres + vec3(.0018,.003,.009);
  col += vec3(.10,.15,.26)*max(rip, 0.)*2.2;
  col = mix(col, textureLod(uSky, vec2(vUv.x, uHy+.004), 3.).rgb*.8+vec3(.008,.008,.016), exp(-e*90.)*.6);
  o = vec4(max(col, 0.), 1.);
}`;

  // ---- 泛光：dual Kawase 降采样 / 升采样 ----
  const down = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uTex; uniform vec2 uTexel;
void main(){
  vec2 t = uTexel;
  vec3 c = texture(uTex, vUv).rgb*4. + texture(uTex, vUv+t).rgb + texture(uTex, vUv-t).rgb
         + texture(uTex, vUv+vec2(t.x, -t.y)).rgb + texture(uTex, vUv-vec2(t.x, -t.y)).rgb;
  o = vec4(min(c/8., 40.), 1.);
}`;
  const up = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uTex, uBase; uniform vec2 uTexel; uniform float uMix;
void main(){
  vec2 t = uTexel;
  vec3 c = texture(uTex, vUv+vec2(-t.x*2., 0.)).rgb + texture(uTex, vUv+vec2(t.x*2., 0.)).rgb
         + texture(uTex, vUv+vec2(0., t.y*2.)).rgb + texture(uTex, vUv+vec2(0., -t.y*2.)).rgb
         + 2.*(texture(uTex, vUv+vec2(-t.x, t.y)).rgb + texture(uTex, vUv+vec2(t.x, t.y)).rgb
             + texture(uTex, vUv+vec2(t.x, -t.y)).rgb + texture(uTex, vUv+vec2(-t.x, -t.y)).rgb);
  o = vec4(mix(texture(uBase, vUv).rgb, c/12., uMix), 1.);
}`;

  // ---- 最终合成：泛光、液态玻璃面板、色散脉冲、色调映射 ----
  const composite = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uScene, uBloom, uBlur;
uniform vec2 uRes, uCursor; uniform float uTime, uDpr, uPulse, uBloomAmt;
uniform int uPCount;
uniform vec4 uPRect[24], uPPar[24], uPTint[24], uPExt[24], uPLens[24];

float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
vec3 sceneAt(vec2 uv){
  vec3 c = texture(uScene, uv).rgb, b = texture(uBloom, uv).rgb;
  return mix(c, b, uBloomAmt) + b*uBloomAmt*1.6;
}
// 圆角矩形的有符号距离，yz 是梯度（外法线）
vec3 sdBox(vec2 p, vec2 b, float r){
  vec2 q = abs(p)-b+r; vec2 sg = vec2(p.x < 0. ? -1. : 1., p.y < 0. ? -1. : 1.);
  if (q.x > 0. && q.y > 0.) { float l = length(q); return vec3(l-r, sg*q/l); }
  return q.x > q.y ? vec3(q.x-r, sg.x, 0.) : vec3(q.y-r, 0., sg.y);
}
// 左上和右下两个角可以斜切（c 为切掉的边长），对应 logo 的斜切造型
vec3 sdPanel(vec2 p, vec2 b, float r, float c){
  vec3 s = sdBox(p, b, r);
  if (c > 0. && p.x*p.y < 0.) {
    vec2 q = abs(p)-b;
    float dc = (q.x+q.y+c)*.70710678;
    if (dc > s.x) s = vec3(dc, vec2(p.x < 0. ? -1. : 1., p.y < 0. ? -1. : 1.)*.70710678);
  }
  return s;
}
vec3 smin3(vec3 a, vec3 b, float k){
  float h = clamp(.5+.5*(b.x-a.x)/k, 0., 1.);
  return vec3(mix(b.x, a.x, h)-k*h*(1.-h), mix(b.yz, a.yz, h));
}
vec3 aces(vec3 x){ return clamp((x*(2.51*x+.03))/(x*(2.43*x+.59)+.14), 0., 1.); }

void main(){
  vec2 frag = gl_FragCoord.xy;
  vec2 c = vUv-.5; float r2 = dot(c, c);
  vec2 uv = .5+c*(1.-uPulse*.07*r2);
  vec2 cav = c*(.0007+uPulse*.011);
  vec3 col = vec3(sceneAt(uv+cav).r, sceneAt(uv).g, sceneAt(uv-cav).b);

  bool chain = false; vec3 acc = vec3(0.); float gk = 1.;
  for (int i = 0; i < uPCount; i++) {
    vec4 R = uPRect[i], P = uPPar[i], E = uPExt[i];
    vec2 lp = frag-R.xy;
    float cs = cos(P.y), sn = sin(P.y);
    vec2 q = vec2(cs*lp.x-sn*lp.y, sn*lp.x+cs*lp.y);
    vec3 sd = sdPanel(q, R.zw, min(P.x, min(R.z, R.w)), uPLens[i].z);
    sd.yz = vec2(cs*sd.y+sn*sd.z, -sn*sd.y+cs*sd.z);
    if (chain) sd = smin3(acc, sd, gk);
    if (E.x > 0.) { acc = sd; gk = E.x; chain = true; continue; }
    chain = false;
    float op = P.z;
    float d = sd.x;
    if (op < .004 || d > 70.*uDpr) continue;
    vec2 n = sd.yz; float nl = length(n); n = nl > 1e-4 ? n/nl : vec2(0., 1.);
    float cover = 1.-smoothstep(-.75, .75, d);
    float shd = E.z*op*.5*exp(-max(d+n.y*9.*uDpr, 0.)/(18.*uDpr));
    col *= 1.-shd*(1.-cover);
    if (cover > 0.) {
      vec4 L = uPLens[i], T = uPTint[i];
      float edge = clamp(1.+d/L.x, 0., 1.);
      float bend = edge*edge*edge;
      vec2 off = -n*bend*L.y/uRes;
      vec3 g = vec3(texture(uBlur, uv+off*.82).r, texture(uBlur, uv+off).g, texture(uBlur, uv+off*1.22).b);
      if (P.w < .99) {
        vec3 sh = vec3(sceneAt(uv+off*.82).r, sceneAt(uv+off).g, sceneAt(uv+off*1.22).b);
        g = mix(sh, g, P.w);
      }
      g /= 1.+1.6*max(g.r, max(g.g, g.b));   // 压住玻璃后面的高亮，烟花炸在窗口背后时文字仍然清楚
      g = mix(g, T.rgb, T.a);
      float rim = smoothstep(-2.6*uDpr, -.3*uDpr, d)*E.y;
      vec2 Ld = uCursor-frag; float ll = length(Ld); vec2 Ln = Ld/max(ll, 1.);
      float facing = pow(max(dot(n, Ln), 0.), 3.)*exp(-ll/(520.*uDpr));
      float skyl = pow(max(n.y, 0.), 2.)*.34 + pow(max(-n.y, 0.), 2.)*.07;
      g += vec3(.92,.96,1.)*rim*(.13+skyl+facing*1.1);
      g += vec3(.55,.70,1.)*bend*.04*E.y;
      col = mix(col, g, cover*op);
    }
  }

  col *= 1.-.38*smoothstep(.12, .62, r2);
  col = aces(col*1.15);
  col = pow(col, vec3(1./2.2));
  col += (hash(frag+fract(uTime)*100.)-.5)*.016;
  o = vec4(col, 1.);
}`;

  return { quadVert, sky, decay, pointVert, pointFrag, sim, scene, down, up, composite };
})();
