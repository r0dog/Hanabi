// 夜空与花火 —— 渲染管线、烟花模拟、湖面波动。
(function () {
  'use strict';
  const S = window.Scene = {};
  const HY = 0.56, T = 0.45, CAMH = 1.0, HYN = HY * 2 - 1;
  const SIM = 512, REGION = [-9, 1.8, 18, 18];
  const MAXP = 26000, GRAV = 6, STRIDE = 11;
  const PAL = [
    [1.0, 0.70, 0.28], [1.0, 0.26, 0.14], [1.0, 0.40, 0.62],
    [0.30, 0.80, 1.0], [0.58, 0.42, 1.0], [0.36, 1.0, 0.62], [1.0, 0.93, 0.80],
  ];
  const GOLD = PAL[0], WHITE = PAL[6], EMBER = [1.0, 0.22, 0.06];
  S.HY = HY; S.PAL = PAL;
  S.title = { x: 0, y: 0, w: 1, h: 1, glow: 0 };
  S.bloom = 0.09; S.pulse = 0;
  S.mode = 'lake';   // 'lake' 夜湖和烟花；'world' 白天的方块地形（游戏内界面的背景）
  S.view = { x: 30.5, z: -6.5, up: 0, yaw: 0.55, pitch: -0.2 };   // 方块世界里的机位：位置、离地高度的增量、朝向

  let gl, canvas, W = 2, H = 2, dpr = 1, aspect = 1, time = 0;
  let prog = {}, tri, pointVao, pointBuf, pointData;
  let skyT, sceneT, trailA, trailB, simA, simB, levels = [], ups = [];
  let titleTex, titleMask = null, titleMW = 0, titleMH = 0;
  let simAcc = 0, worldN = 0, viewKey = '';
  const drops = [];
  const lights = [0, 1, 2, 3].map(() => ({ x: 0, y: 0, i: 0, r: 0, g: 0, b: 0 }));

  // ---------- GL 基础 ----------
  function compile(type, src) {
    const s = gl.createShader(type);
    gl.shaderSource(s, src); gl.compileShader(s);
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
    return s;
  }
  function program(vs, fs, attribs) {
    const p = gl.createProgram();
    gl.attachShader(p, compile(gl.VERTEX_SHADER, vs));
    gl.attachShader(p, compile(gl.FRAGMENT_SHADER, fs));
    (attribs || ['aPos']).forEach((a, i) => gl.bindAttribLocation(p, i, a));
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const cache = {};
    return { p, u: n => (n in cache ? cache[n] : (cache[n] = gl.getUniformLocation(p, n))) };
  }
  function target(w, h, internal, format, filter, mips) {
    const tex = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, tex);
    gl.texImage2D(gl.TEXTURE_2D, 0, internal, w, h, 0, format, gl.HALF_FLOAT, null);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mips ? gl.LINEAR_MIPMAP_LINEAR : filter);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, filter);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    if (mips) gl.generateMipmap(gl.TEXTURE_2D);
    const fbo = gl.createFramebuffer();
    gl.bindFramebuffer(gl.FRAMEBUFFER, fbo);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, tex, 0);
    gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT);
    return { tex, fbo, w, h };
  }
  function free(t) { if (t) { gl.deleteTexture(t.tex); gl.deleteFramebuffer(t.fbo); } }
  function bind(t) {
    gl.bindFramebuffer(gl.FRAMEBUFFER, t ? t.fbo : null);
    gl.viewport(0, 0, t ? t.w : W, t ? t.h : H);
  }
  function tex(unit, t, loc) {
    gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, t); gl.uniform1i(loc, unit);
  }
  function quad() { gl.bindVertexArray(tri); gl.drawArrays(gl.TRIANGLES, 0, 3); }

  S.init = function (c) {
    canvas = c;
    gl = canvas.getContext('webgl2', { antialias: false, alpha: false, powerPreference: 'high-performance' });
    if (!gl) throw new Error('需要 WebGL2');
    if (!gl.getExtension('EXT_color_buffer_float') && !gl.getExtension('EXT_color_buffer_half_float'))
      throw new Error('显卡不支持浮点渲染目标（EXT_color_buffer_float）');
    const G = window.GLSL;
    for (const k of ['sky', 'decay', 'sim', 'scene', 'down', 'up', 'composite', 'glass', 'world']) prog[k] = program(G.quadVert, G[k]);
    prog.point = program(G.pointVert, G.pointFrag, ['aCorner', 'aPos', 'aPrev', 'aCol', 'aTrail']);

    tri = gl.createVertexArray(); gl.bindVertexArray(tri);
    const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);

    // 粒子：一个四边形按实例重复，每个实例带当前位置、上一帧位置、颜色、粗细、拖尾强度
    pointData = new Float32Array(MAXP * STRIDE);
    pointVao = gl.createVertexArray(); gl.bindVertexArray(pointVao);
    const cb = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, cb);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    pointBuf = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, pointBuf);
    gl.bufferData(gl.ARRAY_BUFFER, pointData.byteLength, gl.DYNAMIC_DRAW);
    [[1, 3, 0], [2, 3, 12], [3, 4, 24], [4, 1, 40]].forEach(([loc, n, off]) => {
      gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, n, gl.FLOAT, false, STRIDE * 4, off); gl.vertexAttribDivisor(loc, 1);
    });
    gl.bindVertexArray(null);

    simA = target(SIM, SIM, gl.RG16F, gl.RG, gl.LINEAR);
    simB = target(SIM, SIM, gl.RG16F, gl.RG, gl.LINEAR);
    titleTex = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, titleTex);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(4));
    S.resize();
  };

  S.resize = function () {
    dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    W = Math.max(2, Math.floor(innerWidth * dpr)); H = Math.max(2, Math.floor(innerHeight * dpr));
    canvas.width = W; canvas.height = H; aspect = W / H; S.dpr = dpr;
    [skyT, sceneT, trailA, trailB, ...levels, ...ups].forEach(free);
    skyT = target(W, H, gl.RGBA16F, gl.RGBA, gl.LINEAR, true);
    sceneT = target(W, H, gl.RGBA16F, gl.RGBA, gl.LINEAR, true);   // 带模糊层：玻璃的磨砂从这里取
    trailA = target(W, H, gl.RGBA16F, gl.RGBA, gl.LINEAR);
    trailB = target(W, H, gl.RGBA16F, gl.RGBA, gl.LINEAR);
    levels = []; ups = [];
    let w = W, h = H;
    for (let i = 0; i < 6; i++) {
      w = Math.max(2, w >> 1); h = Math.max(2, h >> 1);
      levels.push(target(w, h, gl.RGBA16F, gl.RGBA, gl.LINEAR));
      ups.push(i < 5 ? target(w, h, gl.RGBA16F, gl.RGBA, gl.LINEAR) : null);
    }
  };

  // 字标画在 2D 画布上传成纹理：它属于场景，所以会泛光，也会倒映在湖里
  S.setTitle = function (cv) {
    gl.bindTexture(gl.TEXTURE_2D, titleTex);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, cv);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    const m = document.createElement('canvas');
    titleMW = m.width = 256; titleMH = m.height = Math.round(256 * cv.height / cv.width);
    const c2 = m.getContext('2d'); c2.drawImage(cv, 0, 0, titleMW, titleMH);
    const d = c2.getImageData(0, 0, titleMW, titleMH).data;
    titleMask = new Uint8Array(titleMW * titleMH);
    for (let i = 0; i < titleMask.length; i++) titleMask[i] = d[i * 4];
  };

  // ---------- 坐标换算 ----------
  // CSS 像素 → 世界坐标（给定深度 z）
  S.unproject = function (cx, cy, z) {
    const nx = cx / innerWidth * 2 - 1, ny = 1 - cy / innerHeight * 2;
    return [nx * z * aspect * T, (ny - HYN) * z * T, z];
  };
  // CSS 像素落在湖面上时，往波动模拟里投一滴水
  S.drop = function (cx, cy, strength, radius) {
    const ny = 1 - cy / innerHeight * 2;
    if (ny >= HYN - 0.01) return false;
    const z = CAMH / ((HYN - ny) * T), x = (cx / innerWidth * 2 - 1) * aspect * T * z;
    const u = (x - REGION[0]) / REGION[2], v = (z - REGION[1]) / REGION[3];
    if (u < 0 || u > 1 || v < 0 || v > 1) return false;
    if (drops.length < 32) drops.push(u, v, strength, radius || 2.5);
    return true;
  };

  // ---------- 烟花 ----------
  const KEYS = ['x', 'y', 'z', 'px', 'py', 'pz', 'vx', 'vy', 'vz', 'life', 'max', 'r', 'g', 'b', 'er', 'eg', 'eb', 'size', 'drag', 'grav', 'trail', 'sc'];
  const P = { n: 0 };
  for (const k of KEYS) P[k] = new Float32Array(MAXP);
  P.flag = new Uint8Array(MAXP); P.kind = new Uint8Array(MAXP); P.ci = new Uint8Array(MAXP);
  const ALL = KEYS.concat(['flag', 'kind', 'ci']);
  // flag：0 星 1 闪烁星 2 礼花弹 3 彗星（沿途掉余烬）4 末段爆裂 5 十字分裂 6 烟雾/闪光（柔光片）
  function spawn(x, y, z, vx, vy, vz, life, c, gain, e, egain, size, drag, grav, flag, trail) {
    if (P.n >= MAXP) return -1;
    const i = P.n++;
    P.x[i] = P.px[i] = x; P.y[i] = P.py[i] = y; P.z[i] = P.pz[i] = z; P.vx[i] = vx; P.vy[i] = vy; P.vz[i] = vz;
    P.life[i] = P.max[i] = life;
    P.r[i] = c[0] * gain; P.g[i] = c[1] * gain; P.b[i] = c[2] * gain;
    P.er[i] = e[0] * egain; P.eg[i] = e[1] * egain; P.eb[i] = e[2] * egain;
    P.size[i] = size; P.drag[i] = drag; P.grav[i] = grav; P.flag[i] = flag || 0; P.trail[i] = trail || 0;
    return i;
  }
  const rnd = (a, b) => a + Math.random() * (b - a);
  // 斐波那契球面：方向均匀分布，炸开是一个干净的球壳而不是一团乱点
  function shell(n, fn) {
    const a = rnd(0, 6.2832), b = rnd(0, 6.2832), ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
    for (let i = 0; i < n; i++) {
      const y = 1 - 2 * (i + 0.5) / n, r = Math.sqrt(1 - y * y), p = i * 2.39996323;
      const x = r * Math.cos(p), z = r * Math.sin(p), y2 = y * ca - z * sa, z2 = y * sa + z * ca;
      fn(x * cb + z2 * sb, y2, -x * sb + z2 * cb, i);
    }
  }
  function light(x, y, z, c, power) {
    let w = lights[0];
    for (const l of lights) if (l.i < w.i) w = l;
    w.x = x / (z * aspect * T); w.y = HYN + y / (z * T); w.i = power; w.r = c[0]; w.g = c[1]; w.b = c[2];
  }
  // 一层星：n 颗，初速 v（阻力大，所以是"砰地撑开再悬停下坠"）
  function stars(x, y, z, n, v, o) {
    shell(n, (dx, dy, dz) => {
      const s = v * rnd(0.955, 1.02);
      spawn(x, y, z, dx * s, dy * s, dz * s, o.life * rnd(0.9, 1.08), o.c, o.gain || 2.4, o.e || o.c, o.eg == null ? 0.5 : o.eg,
        o.size || 0.115, o.drag || 3.2, o.grav == null ? 1.9 : o.grav, o.flag || 0, o.trail == null ? 0.3 : o.trail);
    });
  }

  function explode(x, y, z, kind, ci, sc) {
    const c = PAL[ci % PAL.length], c2 = PAL[(ci + 3) % PAL.length];
    light(x, y, z, c, 1.1 * sc);
    spawn(x, y, z, 0, 0, 0, 0.10, c, 1.6, c, 1.6, 3.0 * sc, 0, 0, 6, 0);          // 闪光
    spawn(x, y, z, 0, 0.5, 0, 2.6, c, 0.085, c, 0.085, 13 * sc, 0, 0, 6, 0);     // 被照亮的烟
    switch (kind) {
      case 0:   // 牡丹：干净的球壳 + 异色花芯
        stars(x, y, z, 340, 27 * sc, { c, life: 1.9 });
        stars(x, y, z, 110, 12 * sc, { c: c2, life: 1.5 });
        break;
      case 1:   // 菊：每颗星拖一条长尾，末段爆成白色碎闪
        stars(x, y, z, 260, 26 * sc, { c, e: WHITE, eg: 1.2, life: 2.1, trail: 1.1, flag: 4 });
        break;
      case 2:   // 冠（垂柳）：金色长尾一直垂到水面附近
        stars(x, y, z, 190, 17 * sc, { c: GOLD, e: EMBER, eg: 0.9, gain: 2.0, life: 3.8, drag: 1.9, grav: 3.0, trail: 1.5, flag: 3 });
        break;
      case 3: { // 土星：环 + 球芯
        const a = rnd(0, 6.2832), tilt = rnd(0.25, 1.1), ct = Math.cos(tilt), st = Math.sin(tilt), ca = Math.cos(a), sa = Math.sin(a);
        for (let i = 0; i < 170; i++) {
          const t = i / 170 * 6.2832, rx = Math.cos(t), rz = Math.sin(t), ry = rz * st, rz2 = rz * ct, v = 27 * sc;
          spawn(x, y, z, (rx * ca + rz2 * sa) * v, ry * v, (-rx * sa + rz2 * ca) * v, rnd(1.8, 2.0), c2, 2.6, c2, 0.5, 0.125, 3.2, 1.8, 0, 0.45);
        }
        stars(x, y, z, 220, 15 * sc, { c, life: 1.7 });
        break;
      }
      case 4:   // 椰树：十几条粗彗星
        shell(15, (dx, dy, dz) => {
          const v = rnd(21, 26) * sc;
          spawn(x, y, z, dx * v, Math.abs(dy) * v * 0.7 + 4, dz * v, rnd(2.2, 2.7), GOLD, 2.8, EMBER, 1.0, 0.21, 2.4, 3.2, 3, 1.7);
        });
        stars(x, y, z, 90, 9 * sc, { c, life: 1.2, flag: 1 });
        break;
      case 5:   // 十字：飞到一半每颗星再裂成四瓣
        stars(x, y, z, 54, 24 * sc, { c, life: 1.25, size: 0.15, gain: 2.8, trail: 0.7, flag: 5 });
        break;
      case 6:   // 时雨：一团缓缓下落的闪烁金屑
        stars(x, y, z, 300, 14 * sc, { c: WHITE, e: GOLD, eg: 1.6, gain: 2.2, life: 3.2, drag: 2.6, grav: 1.5, trail: 0.12, flag: 1 });
        break;
      default:  // 双色大丽：星少而亮，中等长度的尾
        stars(x, y, z, 120, 25 * sc, { c, e: c2, eg: 2.0, life: 2.2, size: 0.15, gain: 2.8, trail: 0.8 });
        stars(x, y, z, 60, 11 * sc, { c: WHITE, life: 1.3, flag: 1 });
    }
  }
  S.explode = explode;
  S.KINDS = 8;

  // 从湖面升起一发礼花弹，在 (x,y,z) 炸开
  S.launch = function (x, y, z, kind, ci, sc) {
    const t = rnd(1.05, 1.45), y0 = -CAMH;
    const i = spawn(x * 0.94 + rnd(-1, 1), y0, z, (x * 0.06) / t, (y - y0) / t + 0.5 * GRAV * t, 0, t, GOLD, 1.5, GOLD, 1.5, 0.12, 0, GRAV, 2, 0.55);
    if (i < 0) return;
    P.kind[i] = kind == null ? (Math.random() * S.KINDS) | 0 : kind;
    P.ci[i] = ci == null ? (Math.random() * PAL.length) | 0 : ci;
    P.sc[i] = sc || rnd(0.8, 1.2);
  };
  S.launchAt = function (cx, cy, kind, ci, sc, z) {
    const w = S.unproject(cx, Math.min(cy, innerHeight * (1 - HY) - 30), z || rnd(40, 70));
    S.launch(w[0], w[1], w[2], kind, ci, sc);
  };
  S.burstAt = function (cx, cy, kind, ci, sc, z) {
    const w = S.unproject(cx, cy, z || 40);
    explode(w[0], w[1], w[2], kind, ci, sc || 1);
  };

  function step(dt) {
    for (let i = 0; i < P.n;) {
      P.life[i] -= dt;
      const f = P.flag[i], dead = P.life[i] <= 0;
      if (f === 5 && P.life[i] < P.max[i] * 0.5) {         // 十字分裂
        const vx = P.vx[i], vy = P.vy[i], l = Math.hypot(vx, vy) || 1, ux = -vy / l, uy = vx / l;
        const c = [P.r[i] / 2.8, P.g[i] / 2.8, P.b[i] / 2.8];
        for (let k = 0; k < 4; k++) {
          const a = k * 1.5708 + 0.785, ca = Math.cos(a) * 9, sa = Math.sin(a) * 9;
          spawn(P.x[i], P.y[i], P.z[i], ux * ca + vx / l * sa, uy * ca + vy / l * sa, 0, rnd(0.7, 0.85), c, 2.6, c, 0.4, 0.12, 3.0, 1.6, 0, 0.8);
        }
        P.life[i] = 0;
      }
      if (dead || P.life[i] <= 0 || P.y[i] < -CAMH - 0.2) {
        if (f === 2 && dead) explode(P.x[i], P.y[i], P.z[i], P.kind[i], P.ci[i], P.sc[i]);
        else if (f === 4 && dead)
          for (let k = 0; k < 2; k++)
            spawn(P.x[i], P.y[i], P.z[i], rnd(-1.5, 1.5), rnd(-1.5, 1.5), rnd(-1.5, 1.5), rnd(0.2, 0.55), WHITE, 2.4, GOLD, 1.2, 0.1, 3, 1, 1, 0);
        const l = --P.n;
        if (i !== l) for (const k of ALL) P[k][i] = P[k][l];
        continue;
      }
      P.px[i] = P.x[i]; P.py[i] = P.y[i]; P.pz[i] = P.z[i];
      const d = Math.exp(-P.drag[i] * dt);
      P.vx[i] *= d; P.vy[i] = P.vy[i] * d - P.grav[i] * dt; P.vz[i] *= d;
      P.x[i] += P.vx[i] * dt; P.y[i] += P.vy[i] * dt; P.z[i] += P.vz[i] * dt;
      if (f === 2) {                                        // 升空的弹体轻微摆动
        P.x[i] += Math.sin(P.life[i] * 23 + i) * 0.5 * dt;
      } else if (f === 3 && Math.random() < 34 * dt) {      // 彗星掉余烬
        spawn(P.x[i], P.y[i], P.z[i], P.vx[i] * 0.1 + rnd(-.25, .25), P.vy[i] * 0.1 + rnd(-.25, .25), P.vz[i] * 0.1,
          rnd(0.5, 1.2), GOLD, 1.3, EMBER, 0.4, 0.085, 2, 1.0, 1, 0);
      }
      i++;
    }
    for (const l of lights) l.i *= Math.exp(-dt * 2.4);
  }

  // 字标的笔画往下掉火星
  function titleSparks(dt) {
    const t = S.title;
    if (!titleMask || t.glow < 0.05) return;
    let n = 40 * dt * Math.min(t.glow, 1.2) * (t.sparks == null ? 1 : t.sparks);
    n = (n | 0) + (Math.random() < n % 1 ? 1 : 0);
    for (let k = 0; k < n; k++) {
      for (let tries = 0; tries < 6; tries++) {
        const u = Math.random(), v = Math.random();
        if (titleMask[((v * titleMH) | 0) * titleMW + ((u * titleMW) | 0)] < 120) continue;
        const w = S.unproject(t.x + (u - .5) * t.w, t.y + (v - .5) * t.h, 40);
        spawn(w[0], w[1], w[2], rnd(-.3, .3), rnd(-1.4, -.3), 0, rnd(0.8, 1.7), GOLD, 1.9, EMBER, 0.6, 0.075, 0.6, 1.6, 1, 0.25);
        break;
      }
    }
  }

  function upload() {
    const d = pointData; let o = 0;
    for (let i = 0; i < P.n; i++) {
      const k = P.life[i] / P.max[i], f = P.flag[i];
      let r, g, b;
      if (f === 6) { r = P.r[i] * k; g = P.g[i] * k; b = P.b[i] * k; }
      else {
        // 出生瞬间白热，随后是本色，最后四分之一迅速熄灭
        let br = (k < 0.28 ? Math.pow(k / 0.28, 1.5) : 1) * (1 + 1.4 * Math.max(0, (k - 0.84) / 0.16));
        if ((f === 1 || (f === 4 && k < 0.35)) && Math.random() < 0.5) br *= 0.1;
        const m = k * k * (3 - 2 * k);
        r = (P.er[i] + (P.r[i] - P.er[i]) * m) * br; g = (P.eg[i] + (P.g[i] - P.eg[i]) * m) * br; b = (P.eb[i] + (P.b[i] - P.eb[i]) * m) * br;
        const wh = Math.max(0, (k - 0.88) / 0.12) * 0.65, mx = Math.max(r, g, b);
        r += (mx - r) * wh; g += (mx - g) * wh; b += (mx - b) * wh;
      }
      d[o] = P.x[i]; d[o + 1] = P.y[i]; d[o + 2] = P.z[i];
      d[o + 3] = P.px[i]; d[o + 4] = P.py[i]; d[o + 5] = P.pz[i];
      d[o + 6] = r; d[o + 7] = g; d[o + 8] = b; d[o + 9] = P.size[i]; d[o + 10] = P.trail[i];
      o += STRIDE;
    }
    if (!o) return;
    gl.bindBuffer(gl.ARRAY_BUFFER, pointBuf);
    gl.bufferSubData(gl.ARRAY_BUFFER, 0, d, 0, o);
  }
  function drawPoints(gain, size, trailMode) {
    if (!P.n) return;
    const p = prog.point; gl.useProgram(p.p);
    gl.uniform1f(p.u('uAspect'), aspect); gl.uniform1f(p.u('uT'), T); gl.uniform1f(p.u('uHyN'), HYN);
    gl.uniform1f(p.u('uPx'), H / (2 * T)); gl.uniform1f(p.u('uGain'), gain); gl.uniform1f(p.u('uSize'), size);
    gl.uniform1f(p.u('uTrailMode'), trailMode); gl.uniform2f(p.u('uRes'), W, H);
    const tt = S.title;
    tex(0, titleTex, p.u('uTitle')); gl.uniform2f(p.u('uScr'), W, H);
    gl.uniform4f(p.u('uTitleRect'), tt.x / innerWidth, 1 - tt.y / innerHeight, tt.w / innerWidth / 2, tt.h / innerHeight / 2);
    gl.uniform1f(p.u('uMask'), trailMode ? 0 : Math.min(tt.glow, 1));
    gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE);
    gl.bindVertexArray(pointVao); gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, P.n);
    gl.disable(gl.BLEND);
  }

  // ---------- 每帧 ----------
  // panels: {count, rect, par, tint, ext, lens}（Float32Array，像素单位，y 向上）
  S.frame = function (dt, panels, cursorX, cursorY) {
    time += dt;
    gl.disable(gl.DEPTH_TEST); gl.disable(gl.BLEND);
    if (S.mode === 'world') {
      // 视角不动时每 4 帧重画一次世界就够；玻璃的合成仍然每帧都做
      const vk = S.view.x + ',' + S.view.z + ',' + S.view.yaw + ',' + S.view.pitch + ',' + W + ',' + H;
      const redraw = (worldN++ & 3) === 0 || vk !== viewKey;
      viewKey = vk;
      if (redraw) {
        const p = prog.world; gl.useProgram(p.p); bind(sceneT);
        gl.uniform2f(p.u('uRes'), W, H); gl.uniform1f(p.u('uTime'), time);
        gl.uniform3f(p.u('uEye'), S.view.x, S.view.up, S.view.z);
        gl.uniform2f(p.u('uLook'), S.view.yaw, S.view.pitch);
        quad();
      }
      finish(panels, cursorX, cursorY, !redraw);
      return;
    }
    step(dt); titleSparks(dt); upload();

    // 1. 拖尾余辉：先整体衰减，再把这一帧每粒星走过的线段叠上去
    let p = prog.decay; gl.useProgram(p.p); bind(trailB);
    tex(0, trailA.tex, p.u('uPrev'));
    gl.uniform3f(p.u('uDecay'), Math.exp(-dt * 2.7), Math.exp(-dt * 3.6), Math.exp(-dt * 4.8)); quad();
    drawPoints(0.5, 0.8, 1);
    [trailA, trailB] = [trailB, trailA];

    // 2. 夜空
    p = prog.sky; gl.useProgram(p.p); bind(skyT);
    gl.uniform2f(p.u('uRes'), W, H); gl.uniform1f(p.u('uTime'), time);
    gl.uniform1f(p.u('uHy'), HY); gl.uniform1f(p.u('uAspect'), aspect);
    tex(0, trailA.tex, p.u('uTrail')); tex(1, titleTex, p.u('uTitle'));
    const t = S.title, iw = innerWidth, ih = innerHeight;
    gl.uniform4f(p.u('uTitleRect'), t.x / iw, 1 - t.y / ih, t.w / iw / 2, t.h / ih / 2);
    gl.uniform1f(p.u('uTitleGlow'), t.glow);
    const lp = new Float32Array(12), lc = new Float32Array(12);
    lights.forEach((l, i) => { lp.set([l.x, l.y, l.i], i * 3); lc.set([l.r, l.g, l.b], i * 3); });
    gl.uniform3fv(p.u('uLPos'), lp); gl.uniform3fv(p.u('uLCol'), lc);
    quad();
    drawPoints(1, 1, 0);
    gl.bindTexture(gl.TEXTURE_2D, skyT.tex); gl.generateMipmap(gl.TEXTURE_2D);   // 倒影按粗糙度取模糊层

    // 3. 湖面波动（固定 60Hz 步进）
    simAcc = Math.min(simAcc + dt, 0.05);
    p = prog.sim; gl.useProgram(p.p);
    while (simAcc >= 1 / 60) {
      simAcc -= 1 / 60;
      bind(simB); tex(0, simA.tex, p.u('uPrev')); gl.uniform2f(p.u('uTexel'), 1 / SIM, 1 / SIM);
      const n = Math.min(8, drops.length / 4);
      gl.uniform1i(p.u('uDropN'), n);
      if (n) gl.uniform4fv(p.u('uDrop'), new Float32Array(drops.splice(0, n * 4)));
      quad();
      [simA, simB] = [simB, simA];
    }

    // 4. 场景 = 夜空 + 倒影
    p = prog.scene; gl.useProgram(p.p); bind(sceneT);
    tex(0, skyT.tex, p.u('uSky')); tex(1, simA.tex, p.u('uSim'));
    gl.uniform4fv(p.u('uRegion'), REGION); gl.uniform2f(p.u('uSimTexel'), 1 / SIM, 1 / SIM);
    gl.uniform1f(p.u('uTime'), time); gl.uniform1f(p.u('uHy'), HY); gl.uniform1f(p.u('uAspect'), aspect);
    gl.uniform1f(p.u('uT'), T); gl.uniform1f(p.u('uCamH'), CAMH);
    quad();

    finish(panels, cursorX, cursorY);
  };

  // 场景画完之后的部分：模糊层、泛光、合成（两种背景共用）
  function finish(panels, cursorX, cursorY, keep) {
    let p;
    const ih = innerHeight;
    if (!keep) {
    gl.bindTexture(gl.TEXTURE_2D, sceneT.tex); gl.generateMipmap(gl.TEXTURE_2D);

    // 5. 泛光金字塔
    p = prog.down; gl.useProgram(p.p);
    let src = sceneT;
    for (const l of levels) {
      bind(l); tex(0, src.tex, p.u('uTex')); gl.uniform2f(p.u('uTexel'), 0.5 / src.w, 0.5 / src.h); quad(); src = l;
    }
    p = prog.up; gl.useProgram(p.p);
    let acc = levels[5];
    for (let i = 4; i >= 0; i--) {
      bind(ups[i]); tex(0, acc.tex, p.u('uTex')); tex(1, levels[i].tex, p.u('uBase'));
      gl.uniform2f(p.u('uTexel'), 0.5 / acc.w, 0.5 / acc.h); gl.uniform1f(p.u('uMix'), 0.62); quad(); acc = ups[i];
    }

    }

    // 6. 合成到屏幕
    p = panels.liquid ? prog.glass : prog.composite; gl.useProgram(p.p); bind(null);   // liquid：menu.html 的液态玻璃
    tex(0, sceneT.tex, p.u('uScene')); tex(1, ups[0].tex, p.u('uBloom')); tex(2, ups[2].tex, p.u('uBlur'));
    gl.uniform2f(p.u('uRes'), W, H); gl.uniform2f(p.u('uCursor'), cursorX * dpr, (ih - cursorY) * dpr);
    gl.uniform1f(p.u('uTime'), time); gl.uniform1f(p.u('uDpr'), dpr);
    gl.uniform1f(p.u('uPulse'), S.pulse); gl.uniform1f(p.u('uBloomAmt'), S.mode === 'world' ? 0.03 : S.bloom);
    gl.uniform1i(p.u('uPCount'), panels.count);
    if (panels.count) {
      gl.uniform4fv(p.u('uPRect'), panels.rect); gl.uniform4fv(p.u('uPPar'), panels.par);
      gl.uniform4fv(p.u('uPTint'), panels.tint); gl.uniform4fv(p.u('uPExt'), panels.ext);
      gl.uniform4fv(p.u('uPLens'), panels.lens);
    }
    quad();
  }

  S.count = () => P.n;
})();
