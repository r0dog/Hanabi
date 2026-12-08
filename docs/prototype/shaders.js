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

  col += texture(uTrail, vUv).rgb;

  float keep = 1.;
  vec2 tuv = (vUv-uTitleRect.xy)/uTitleRect.zw*.5+.5;
  if (tuv.x > 0. && tuv.x < 1. && tuv.y > 0. && tuv.y < 1.) {
    float a = pow(texture(uTitle, tuv).r, 1.6)*min(uTitleGlow, 1.);
    col = mix(col, vec3(.74,.70,.63), a);   // 稳定的暖白，不闪烁；光晕交给泛光
    keep = 1.-.5*a;
  }
  o = vec4(max(col, 0.), keep);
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
uniform sampler2D uTitle; uniform vec4 uTitleRect; uniform vec2 uScr; uniform float uMask;
void main(){
  float dy = vL.y-clamp(vL.y, 0., vL.z);
  float a = max(1.-length(vec2(vL.x, dy))/vL.w, 0.);
  // 烟花在字标身后炸开：落在笔画上的部分被挡住
  if (uMask > 0.) {
    vec2 tuv = (gl_FragCoord.xy/uScr-uTitleRect.xy)/uTitleRect.zw*.5+.5;
    if (tuv.x > 0. && tuv.x < 1. && tuv.y > 0. && tuv.y < 1.) a *= 1.-pow(texture(uTitle, tuv).r, 1.6)*uMask;
  }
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
    vec4 sk = textureLod(uSky, r, lod);
    refl += sk.rgb*sk.a*wk; ws += wk;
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

  // 液态玻璃合成（menu.html 用）。玻璃的光学模型移植自 Liquid Glass UI
  // （github.com/bilalgursen/liquid-glass，MIT 许可，Copyright (c) 2026 Bilal Abdullah Gürşen）的 engine.ts，
  // 只保留单块玻璃用到的部分；带注释"原值"的常数照搬原实现，观感依赖这些数值，不要随手改。
  // 玻璃在显示空间（色调映射之后）着色，和原实现一致。每块玻璃的参数：
  //   uPRect  中心 x,y（设备像素，y 向上），半宽，半高
  //   uPPar   圆角半径，种类（0 面板 / 1 透镜），不透明度，罩染覆盖率
  //   uPTint  罩染颜色 rgb（显示空间），饱和度
  //   uPExt   磨砂的高斯标准差（像素），边线不透明度，投影强度，提亮量（悬停）
  //   uPLens  面板：一个设计像素对应的设备像素，横向折射量，纵向折射量（像素），0
  //           透镜：一个设计单位对应的设备像素（高度 / 120），斜面宽度，折射带宽度（0 = 胶囊形），折射量（设计单位）
  const glass = HEAD + `
in vec2 vUv; out vec4 o;
uniform sampler2D uScene, uBloom, uBlur;
uniform vec2 uRes, uCursor; uniform float uTime, uDpr, uPulse, uBloomAmt;
uniform int uPCount;
uniform vec4 uPRect[32], uPPar[32], uPTint[32], uPExt[32], uPLens[32];

float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p+45.32); return fract(p.x*p.y); }
vec3 aces(vec3 x){ return clamp((x*(2.51*x+.03))/(x*(2.43*x+.59)+.14), 0., 1.); }
float dim(float k){ return pow(clamp(k, 0., 1.), 1./2.2); }
vec3 dim(vec3 k){ return pow(clamp(k, 0., 1.), vec3(1./2.2)); }
float roundRect(vec2 p, vec2 b, float r){ vec2 q = abs(p)-b+r; return length(max(q, 0.))+min(max(q.x, q.y), 0.)-r; }
float bevelHeight(float dist, float bevel){
  float t = pow(clamp(-dist/bevel, 0., 1.), 1./1.4);
  return sqrt(1.-(1.-t)*(1.-t));
}
vec2 warp(vec2 uv){ vec2 c = uv-.5; return .5+c*(1.-uPulse*.07*dot(c, c)); }
// 场景的线性 HDR 颜色（含泛光）；lod 取 uScene 的模糊层
vec3 hdr(vec2 uv, float lod){
  uv = warp(clamp(uv, vec2(.0005), vec2(.9995)));
  vec3 c = textureLod(uScene, uv, lod).rgb, b = texture(uBloom, uv).rgb;
  return mix(c, b, uBloomAmt) + b*uBloomAmt*1.6;
}
// 线性 HDR -> 屏幕上显示的颜色
vec3 show(vec3 h, float vig){ return pow(aces(h*vig*1.15), vec3(1./2.2)); }

void main(){
  vec2 frag = gl_FragCoord.xy;
  vec2 c = vUv-.5; float r2 = dot(c, c);
  float vig = 1.-.38*smoothstep(.12, .62, r2);
  vec2 cav = c*(.0007+uPulse*.011);
  vec3 col = show(vec3(hdr(vUv+cav, 0.).r, hdr(vUv, 0.).g, hdr(vUv-cav, 0.).b), vig);

  for (int i = 0; i < uPCount; i++) {
    vec4 R = uPRect[i], P = uPPar[i], T = uPTint[i], E = uPExt[i], L = uPLens[i];
    float op = P.z;
    if (op < .004) continue;
    vec2 l = vec2(frag.x-R.x, R.y-frag.y);                 // 以玻璃中心为原点，y 向下（和原实现一致）
    float rad = min(P.x, min(R.z, R.w));
    float d = roundRect(l, R.zw, rad);
    if (d > 150.*uDpr) continue;
    float mask = 1.-smoothstep(-.75, .75, d);
    vec3 g = col;

    if (P.y < .5) {
      // ---------- 面板：边缘把身后的画面向中心拉，再整体轻度磨砂、加饱和、罩一层深色（原实现的 GlassCard） ----------
      float u = L.x;
      // 投影：对应原实现的两层 CSS 阴影（0 16.5px 36px、0 26.4px 55.9px）
      float s1 = 1.-smoothstep(-36.*u, 36.*u, roundRect(l-vec2(0., 16.5*u), R.zw, rad));
      float s2 = 1.-smoothstep(-56.*u, 56.*u, roundRect(l-vec2(0., 26.4*u), R.zw, rad));
      col *= 1.-(s1+s2)*E.z*(1.-mask)*op;
      if (mask > 0.) {
        float band = min(R.z, R.w)*.7;                     // 原值：折射只发生在靠边的这一带
        // 每个采样点各自被折射：折射量 = (1 - 到边缘的距离 / band)^12，方向指向面板中心
        #define RBEND(t, dt) (-(t)/max(length(t), 1e-4)*pow(clamp(1.-abs(dt)/band, 0., 1.), 12.)*smoothstep(1.5*u, -.5*u, dt)*L.yz)
        vec2 at = l + RBEND(l, d);
        vec3 h;
        float sigma = E.x;
        if (sigma > 0.) {
          // 磨砂：金角螺旋上 32 个采样点的高斯模糊，每个点读取和采样间距相当的模糊层；玻璃之外的点不计入
          float lod = max(log2(sigma*.8)-.5, 0.);
          vec3 sum = vec3(0.); float total = 0.;
          for (int j = 0; j < 32; j++) {
            float f = float(j)+.5;
            float r = sqrt(f/32.)*2.5*sigma, a = f*2.39996323;
            vec2 t = l + r*vec2(cos(a), sin(a));
            float dt = roundRect(t, R.zw, rad);
            float w = exp(-.5*r*r/(sigma*sigma))*step(dt, 0.);
            vec2 bt = t + RBEND(t, dt);
            sum += textureLod(uScene, warp(clamp((R.xy+vec2(bt.x, -bt.y))/uRes, vec2(.0005), vec2(.9995))), lod).rgb*w;
            total += w;
          }
          vec2 uvb = (R.xy+vec2(at.x, -at.y))/uRes;
          if (total > 1e-4) {
            vec3 b = texture(uBloom, warp(clamp(uvb, vec2(.0005), vec2(.9995)))).rgb;
            h = mix(sum/total, b, uBloomAmt) + b*uBloomAmt*1.6;
          } else h = hdr(uvb, lod);
        } else h = hdr((R.xy+vec2(at.x, -at.y))/uRes, 0.);
        g = show(h, vig);
        g = max(mix(vec3(dot(g, vec3(.2126, .7152, .0722))), g, T.a), 0.);
        g = mix(g, T.rgb, P.w);
        float gl = max(dot(g, vec3(.2126, .7152, .0722)), 1e-4);
        g *= pow(gl, 1./(1.+E.w))/gl;
        // 紧贴边缘内侧的一道细线（原值：0.95px 宽）
        g = mix(g, vec3(1.), smoothstep(-.95*u-.6, -.95*u+.6, d)*E.y);
      }
    } else {
      // ---------- 透镜：清玻璃，窄边强折射，边缘光（原实现的 GlassButton） ----------
      float unit = L.x, bevel = L.y, refr = L.w;
      vec2 q = l/unit; vec2 hf = R.zw/unit; float qr = rad/unit;
      float dist = d/unit;
      float ny = q.y/hf.y, nx = q.x/hf.x, ly = q.y;
      float devPx = 1./unit;
      // 投影：贴近的一层加范围更大的一层（原值：强度 0.066，柔和 20.4，偏移 11）
      float vFade = smoothstep(-.1, .9, ny)*.92+.08;
      float outside = smoothstep(-4., 14., dist);
      float near = 1.-smoothstep(-6., 20.4, roundRect(q-vec2(0., 11.), hf, qr));
      float far = 1.-smoothstep(-10., 30.6, roundRect(q-vec2(0., 17.6), hf, qr));
      float sh = clamp((near+far)*.066*E.z*vFade*outside, 0., .85);
      col = mix(col, col*dim(1.-sh), (1.-mask)*op);
      if (mask > 0.) {
        float e = 1.25;
        float h = bevelHeight(dist, bevel);
        float depth = clamp(1.-h, 0., 1.);
        float edge = 1.-smoothstep(0., bevel*.35, -dist);
        vec2 dir = normalize(vec2(roundRect(q+vec2(e, 0.), hf, qr)-dist, roundRect(q+vec2(0., e), hf, qr)-dist)+1e-6);
        // 折射：只在靠边的一带，把身后的画面向里推，红蓝两个通道略微错开
        float bendEdge = edge; vec2 bendDir = dir;
        if (L.z > 0.) {
          // 方角玻璃的折射带比圆角深：折射方向取一个圆角不小于折射带的形状，避免沿对角线断开
          float fr = min(max(qr, L.z), min(hf.x, hf.y));
          float fd = roundRect(q, hf, fr);
          bendDir = normalize(vec2(roundRect(q+vec2(e, 0.), hf, fr)-fd, roundRect(q+vec2(0., e), hf, fr)-fd)+1e-6);
          bendEdge = 1.-smoothstep(0., L.z, -fd);
        }
        vec2 bend = -bendDir*refr*pow(bendEdge, 1.6);                              // 原值：曲线 1.6
        float split = .12*.35;                                                     // 原值：色散
        float lod = max(mix(.35, 2.2, pow(bendEdge, 1.3))+log2(unit/2.27), 0.);    // 原值：中间 0.35 层，边缘 2.2 层
        #define UVQ(p) ((R.xy+vec2((p).x, -(p).y)*unit)/uRes)
        vec3 hd = vec3(hdr(UVQ(q+bend*(1.+split)), lod).r, hdr(UVQ(q+bend), lod).g, hdr(UVQ(q+bend*(1.-split)), lod).b);
        g = show(hd, vig);
        if (T.a != 1.) g = max(mix(vec3(dot(g, vec3(.2126, .7152, .0722))), g, T.a), 0.);
        // 顶部反射
        float top = (1.-smoothstep(-.05, .75, ny))*(1.-nx*.12)*.18+.02;
        g *= dim(1.-vec3(1., 1., .72)*top);
        g = mix(g, T.rgb, P.w);
        // 边缘内侧的明暗
        float up = clamp(-dir.y, 0., 1.), right = clamp(dir.x, 0., 1.), left = clamp(-dir.x, 0., 1.), down = clamp(dir.y, 0., 1.);
        float innerBand = smoothstep(bevel*-.19, bevel*-.024, dist);
        g *= dim(1.-innerBand*(up+left*.6+right*.3+down*.15)*.22);
        float deepBand = smoothstep(bevel*-.73, bevel*-.13, dist);
        g *= dim(1.-deepBand*left*.2);
        float hx = (dist+bevel*.45)/(bevel*.26);
        g *= dim(1.-exp(-hx*hx)*(right*.9+up*.5+left*.4+down*.3)*.15);
        // 边缘光：贴着边缘内侧的一道细线，右侧最亮，左侧次之，底部很弱；会略微偏向鼠标所在的方向
        float gm = abs(bevelHeight(dist+e, bevel)-h)/e*42.;
        float fres = pow(clamp(1.-inversesqrt(1.+gm*gm), 0., 1.), 6.);
        float rimW = max(devPx*1.1, 1.);
        float rimLine = 1.-smoothstep(0., rimW*1.6, abs(dist+rimW*1.8));
        float fall = exp(-(ly/30.)*(ly/30.));
        float studio = right*right*fall*.9 + down*down*.2 + left*left*.55;
        vec2 toC = vec2(uCursor.x-R.x, R.y-uCursor.y);
        float lc = dot(dir, toC/max(length(toC), 1.));
        float facing = clamp(lc, 0., 1.), away = clamp(-lc, 0., 1.);
        float lean = .4*smoothstep(1., 12., length(toC));
        float rimDir = mix(studio, facing*facing*.9+away*away*.55, lean);
        float front = mix(right, facing, lean), back = mix(left, away, lean);
        // 背光的一侧和底部由周围反弹回来的光照亮，带上周围的颜色（烟花在旁边炸开时边缘会染色）
        vec2 rimAt = q - dir*dist;
        float reach = clamp(hf.y*1.1, 24.*devPx*uDpr, 96.*devPx*uDpr);
        vec3 seen = show(texture(uBlur, warp(clamp(UVQ(rimAt+dir*reach*.7), vec2(.0005), vec2(.9995)))).rgb, vig);
        float seenMax = max(seen.r, max(seen.g, seen.b));
        vec3 bounce = mix(vec3(1.), seen/max(seenMax, 1e-3), smoothstep(.08, .5, seenMax));
        vec3 rimCol = mix(vec3(1.), bounce, down*.6);
        rimCol = mix(rimCol, bounce*.6, back*.85);
        g += rimCol*(rimLine*rimDir*.55 + fres*front*.02);
        // 悬停：玻璃整体略微提亮，鼠标所在的位置有一团柔光
        float gl = max(dot(g, vec3(.2126, .7152, .0722)), 1e-4);
        g *= pow(gl, 1./(1.+E.w*.3))/gl;
        float span = clamp(1.8*max(hf.x, hf.y), 36.*devPx*uDpr, 180.*devPx*uDpr);
        g = mix(g, vec3(1.), E.w*(.035+.11*max(1.-length(q-toC/unit)/span, 0.)));
        // 焦散：底边内侧聚起的一点暖光
        g += vec3(1., .92, .86)*smoothstep(.72, .98, depth)*down*.08;
      }
    }
    col = mix(col, clamp(g, 0., 1.), mask*op);
  }

  col += (hash(frag+fract(uTime)*100.)-.5)*.016;
  o = vec4(col, 1.);
}`;

  // 游戏内界面（HUD、ClickGUI）的背景：一片程序生成的方块地形，代替真实的游戏画面。
  // 体素光线步进（DDA）：地形高度来自噪声，零星的树，水面，方块云，太阳光加一条阴影光线。
  const world = HEAD + NOISE + `
in vec2 vUv; out vec4 o;
uniform vec2 uRes; uniform float uTime; uniform vec3 uEye; uniform vec2 uLook;
const float SEA = 5.;
const vec3 SUN = vec3(.48, .62, .62);

float h2(vec2 p){ return hash(p*.731+3.7); }
float ground(vec2 p){
  float n = noise(p*.028)*7.5 + noise(p*.085+11.)*3. + noise(p*.2+5.)*.9;
  float ridge = smoothstep(.56, 1., noise(p*.014+40.));
  return floor(3.+n+ridge*ridge*22.);
}
// 每 9 格一个候选位置，约一半长树。返回树干的 xz 和树根处的地面高度；没有树时高度为 -1
vec3 tree(vec2 cell){
  vec2 c = floor(cell/9.);
  vec2 t = c*9.+2.+floor(vec2(h2(c), h2(c+7.3))*5.);
  float g = ground(t+.5);
  return vec3(t, (h2(c+19.1) < .5 && g > SEA+1. && g < 19.) ? g : -1.);
}
// p 是方块的整数坐标。0 空气，1 地面，2 树干，3 树叶
int blockAt(vec3 p){
  float g = ground(p.xz+.5);
  if (p.y < g) return 1;
  if (p.y > g+13.) return 0;
  vec3 t = tree(p.xz);                    // 树冠宽 5 格，不会越过自己所在的候选格
  if (t.z < 0.) return 0;
  vec2 d = abs(p.xz-t.xy); float y = p.y-t.z, m = max(d.x, d.y);
  if (m < .5 && y >= 0. && y <= 4.) return 2;
  if (y >= 3. && y <= 4. && m <= 2. && !(d.x+d.y > 3.5 && h2(p.xz+y) < .55)) return 3;
  if (y >= 5. && y <= 6. && m <= 1. && !(y > 5.5 && d.x+d.y > 1.5)) return 3;
  return 0;
}
// 沿光线逐格前进。返回 x 距离（未命中为 -1），yzw 命中面的法线；id 输出方块种类
vec4 march(vec3 ro, vec3 rd, int steps, out int id){
  vec3 p = floor(ro), inv = 1./max(abs(rd), vec3(1e-5)), sg = sign(rd);
  vec3 side = (sg*(p-ro)+sg*.5+.5)*inv;
  vec3 mask = vec3(0.); id = 0;
  bool free = false;                       // 起点在方块里面时，先走到空气里再开始算命中
  for (int i = 0; i < steps; i++) {
    id = blockAt(p);
    if (id == 0) free = true;
    else if (free) return vec4(dot(side-inv, mask), -mask*sg);
    mask = side.x < side.y ? (side.x < side.z ? vec3(1., 0., 0.) : vec3(0., 0., 1.)) : (side.y < side.z ? vec3(0., 1., 0.) : vec3(0., 0., 1.));
    side += mask*inv; p += mask*sg;
  }
  id = 0; return vec4(-1.);
}
vec3 sky(vec3 rd){
  float up = clamp(rd.y, 0., 1.);
  vec3 c = mix(vec3(.50, .70, .96), vec3(.09, .28, .78), pow(up, .6));
  float s = max(dot(rd, SUN), 0.);
  c += vec3(1., .85, .6)*(pow(s, 220.)*5. + pow(s, 9.)*.22);
  // 方块云：固定高度的一层，按 12 格的方格取噪声
  if (rd.y > .02) {
    vec2 q = (rd.xz/rd.y)*52. + vec2(uTime*.9, 0.);
    float n = noise(floor(q/8.)*.37);
    float cl = step(.64, n)*smoothstep(.03, .16, rd.y);
    c = mix(c, vec3(1., 1., 1.02), cl*.9);
  }
  return c;
}
void main(){
  vec2 uv = (vUv*2.-1.)*vec2(uRes.x/uRes.y, 1.);
  float cy = cos(uLook.x), sy = sin(uLook.x), cp = cos(uLook.y), sp = sin(uLook.y);
  vec3 fw = vec3(sy*cp, sp, cy*cp), rt = vec3(cy, 0., -sy), upv = cross(fw, rt);
  vec3 rd = normalize(fw*1.35 + rt*uv.x + upv*uv.y);
  // 视点高度跟着脚下的地面走，四个相邻方块之间取平滑过渡
  vec3 ro = uEye;
  vec2 gp = ro.xz-.5, gi = floor(gp), gf = gp-gi;
  float gy = mix(mix(ground(gi+.5), ground(gi+vec2(1.5, .5)), gf.x), mix(ground(gi+vec2(.5, 1.5)), ground(gi+1.5), gf.x), gf.y);
  ro.y = max(gy, SEA)+2.62+uEye.y;
  int id; vec4 hit = march(ro, rd, 170, id);
  float tw = rd.y < 0. ? (SEA+.86-ro.y)/rd.y : -1.;      // 水面
  vec3 skyc = sky(rd);
  vec3 col = skyc; float dist = 400.;
  bool water = tw > 0. && (hit.x < 0. || tw < hit.x);
  if (hit.x > 0. && !water) {
    dist = hit.x;
    vec3 pos = ro+rd*hit.x, n = hit.yzw;
    vec3 cell = floor(pos-n*.5);
    // 每个面按 8x8 的小格取一点随机明暗，像低分辨率贴图
    vec3 f = fract(pos);
    vec2 fuv = abs(n.x) > .5 ? f.zy : (abs(n.y) > .5 ? f.xz : f.xy);
    float px = hash(floor(fuv*8.)+cell.xz*7.3+cell.y*3.1);
    float bv = h2(cell.xz+cell.y*.37);
    vec3 alb;
    if (id == 2) alb = vec3(.20, .13, .07)*(.8+.4*px);
    else if (id == 3) alb = vec3(.07, .26, .05)*(.65+.7*px);
    else {
      float g = ground(cell.xz+.5);
      bool topBlock = cell.y >= g-1.5;
      if (g <= SEA+1.) alb = vec3(.62, .55, .34)*(.85+.3*px);                                   // 沙
      else if (g > 21.) alb = topBlock && g > 25. ? vec3(.80, .83, .88)*(.9+.2*px) : vec3(.30, .30, .32)*(.75+.5*px);   // 雪、石
      else if (topBlock && (n.y > .5 || fuv.y > .78+.1*px)) alb = vec3(.16, .40, .08)*(.75+.5*px);   // 草
      else if (cell.y > g-4.5) alb = vec3(.26, .17, .09)*(.75+.5*px);                           // 土
      else alb = vec3(.30, .30, .32)*(.75+.5*px);                                              // 石
    }
    alb *= .92+.16*bv;
    float dif = max(dot(n, SUN), 0.);
    int sid; vec4 sh = march(pos+n*.02, SUN, 40, sid);
    float lit = sh.x > 0. ? 0. : 1.;
    vec3 light = vec3(1.25, 1.12, .92)*dif*lit + vec3(.30, .40, .58)*(.55+.45*n.y);
    col = alb*light;
  }
  if (water) {
    dist = tw;
    vec3 pos = ro+rd*tw;
    vec3 rr = reflect(rd, normalize(vec3(sin(pos.x*1.7+uTime)*.02, 1., sin(pos.z*1.3+uTime*.8)*.02)));
    float fr = pow(1.-max(-rd.y, 0.), 4.);
    float depth = hit.x > 0. ? clamp((hit.x-tw)*.25, 0., 1.) : 1.;
    vec3 body = mix(vec3(.07, .30, .38), vec3(.02, .09, .24), depth);
    int sid; vec4 sh = march(pos+vec3(0., .02, 0.), SUN, 40, sid);
    body *= sh.x > 0. ? .6 : 1.;
    col = mix(body, sky(rr), .12+.75*fr);
  }
  // 远处融进天色
  col = mix(col, mix(vec3(.52, .70, .95), skyc, .4), 1.-exp(-dist*dist*.000022));
  o = vec4(col*.82, 1.);
}`;

  return { quadVert, sky, decay, pointVert, pointFrag, sim, scene, down, up, composite, glass, world };
})();
