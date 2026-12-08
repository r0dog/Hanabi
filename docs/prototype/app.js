// Hanabi 原型的公共部分：屏幕缩放、界面切换、把玻璃元素交给着色器、主循环。
// 各个界面在 menu.js（主菜单、单人游戏、多人游戏）和 game.js（HUD、ClickGUI）里用 App.screen 注册。
(function () {
  'use strict';
  const $ = (s, r) => (r || document).querySelector(s);
  const $$ = (s, r) => [...(r || document).querySelectorAll(s)];
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const rnd = (a, b) => a + Math.random() * (b - a);
  const svg = d => `<svg viewBox="0 0 24 24">${d}</svg>`;
  const ICON = {
    person: svg('<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7"/>'),
    globe: svg('<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3.2 3 14.8 0 18M12 3c-3 3.2-3 14.8 0 18"/>'),
    sliders: svg('<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2"/><circle cx="9" cy="17" r="2"/>'),
    power: svg('<path d="M12 3v9"/><path d="M6.3 7.3a8 8 0 1 0 11.4 0"/>'),
    back: svg('<path d="M14.5 5.5 8 12l6.5 6.5"/>'),
    pencil: svg('<path d="M4 20l1-4.5L16.5 4a2.1 2.1 0 0 1 3 3L8.5 19z"/>'),
    trash: svg('<path d="M4.5 7h15M9.5 7V4.5h5V7M6.5 7l.9 12.5h9.2L17.5 7"/>'),
    refresh: svg('<path d="M19.5 12a7.5 7.5 0 1 1-2.4-5.5"/><path d="M19.5 4.5v4h-4"/>'),
    search: svg('<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4.5 4.5"/>'),
    chevron: svg('<path d="m7 10 5 5 5-5"/>'),
  };
  const mouse = { x: innerWidth / 2, y: innerHeight / 2 };
  const App = window.App = { $, $$, clamp, rnd, svg, ICON, mouse, W: innerWidth, H: innerHeight, rem: 10, cur: null };
  // 地址里的调试参数，如 #s=sp&t=6
  App.arg = k => { const m = new RegExp('(?:^|[#&])' + k + '=([^&]*)').exec(location.hash); return m ? decodeURIComponent(m[1]) : null; };

  // ---------- 界面切换 ----------
  // 每个界面是一个 <section class="screen" data-screen="名字">。scene 指定背景：'lake' 夜湖，'world' 方块世界。
  // 背景相同的界面之间直接淡入淡出；背景不同时先黑场再换。
  const screens = {}, veil = $('#veil');
  let busy = false;
  App.screen = (name, def) => { screens[name] = Object.assign({ el: $(`[data-screen="${name}"]`), scene: 'lake' }, def); };
  App.go = function (name, arg) {
    if (busy || name === App.cur || !screens[name]) return;
    const from = screens[App.cur], to = screens[name];
    const swap = !!from && from.scene !== to.scene;
    busy = true;
    if (from) { from.el.classList.remove('on'); if (from.leave) from.leave(); }
    if (swap) veil.classList.add('on');
    const enter = () => {
      Scene.mode = to.scene; App.cur = name; busy = false;
      to.el.classList.add('on'); veil.classList.remove('on');
      if (to.enter) to.enter(arg);
    };
    if (from) setTimeout(enter, swap ? 260 : 150); else enter();
  };

  // ---------- 玻璃 ----------
  // 每帧把当前可见的 .glass 元素的位置和材质参数传给着色器（shaders.js 的 glass）。
  // lens：清玻璃。只在靠边的一圈把身后的画面向里折射，带边缘光；悬停、按下或带 .on 时提亮。
  // card：磨砂面板。边缘把身后的画面向中心拉，整体轻度磨砂、加饱和，罩一层深色，边缘一道细线。
  // cover 是罩染的覆盖率（越大越暗、文字越稳），frost 是磨砂的模糊半径（设计像素）。
  // 元素上可以写 data-cover、data-frost、data-shadow（投影强度）覆盖对应的值；data-tone="light" 是白色玻璃，用于主要按钮。
  const KIND = {
    lens: { mode: 1, tint: [0, 0, 0], cover: 0.3, sat: 1, frost: 0, line: 0, shadow: 1 },
    card: { mode: 0, tint: [0.135, 0.14, 0.16], cover: 0.62, sat: 1.5, frost: 3, line: 0.45, shadow: 0.08 },
  };
  const PN = 32, panels = { liquid: true, rect: new Float32Array(PN * 4), par: new Float32Array(PN * 4), tint: new Float32Array(PN * 4),
    ext: new Float32Array(PN * 4), lens: new Float32Array(PN * 4), count: 0 };
  const state = new WeakMap();
  let frameNo = 0;
  function writePanels(dt) {
    const d = Scene.dpr, k = App.rem / 10 * d, H = App.H;
    const found = [];
    for (const name in screens) {
      const sec = screens[name].el, sop = +getComputedStyle(sec).opacity;
      if (sop < 0.01) continue;
      const fades = new Map();
      for (const el of sec.querySelectorAll('.glass')) {
        if (el.offsetParent === null) continue;
        let op = sop * +getComputedStyle(el).opacity;
        const fa = el.closest('[data-fade]');
        if (fa) { if (!fades.has(fa)) fades.set(fa, +getComputedStyle(fa).opacity); op *= fades.get(fa); }
        if (op < 0.01) continue;
        found.push({ el, op, K: KIND[el.dataset.glass] || KIND.lens });
      }
    }
    found.sort((a, b) => a.K.mode - b.K.mode);   // 先画面板，再画透镜
    let n = 0;
    for (const { el, op, K } of found) {
      if (n >= PN) break;
      let s = state.get(el);
      if (!s) state.set(el, s = { glow: 0, radius: 0, at: -99, rem: 0 });
      if (s.rem !== App.rem || frameNo - s.at > 20) { s.radius = parseFloat(getComputedStyle(el).borderRadius) || 0; s.rem = App.rem; s.at = frameNo; }
      const r = el.getBoundingClientRect(), o = n * 4;
      const hw = r.width / 2 * d, hh = r.height / 2 * d;
      if (hw < 1 || hh < 1) continue;
      const radius = Math.min(s.radius * d, hw, hh);
      const hot = el.tagName === 'BUTTON' || el.dataset.hot != null;
      const lit = el.classList.contains('on') ? 1 : (hot && el.matches(':hover') ? (el.matches(':active') ? 0.45 : 1) : 0);
      s.glow += (lit - s.glow) * (1 - Math.exp(-dt * 18));
      const light = el.dataset.tone === 'light';
      const cover = el.dataset.cover != null ? +el.dataset.cover : (light ? 0.8 : K.cover);
      panels.rect.set([(r.left + r.width / 2) * d, (H - r.top - r.height / 2) * d, hw, hh], o);
      panels.par.set([radius, K.mode, op, cover], o);
      panels.tint.set(light ? [1, 1, 1, K.sat] : [K.tint[0], K.tint[1], K.tint[2], K.sat], o);
      const frost = el.dataset.frost != null ? +el.dataset.frost : K.frost;
      panels.ext.set([frost * k, K.line, el.dataset.shadow != null ? +el.dataset.shadow : K.shadow, K.mode ? s.glow * (light ? 0.5 : 1) : 0], o);
      if (K.mode) {
        // 透镜按 120 个设计单位高来设计：斜面宽 50.4，折射量 44；不是胶囊形时斜面不超过圆角的 1.2 倍
        const unit = hh * 2 / 120, pill = radius >= Math.min(hw, hh) - 0.5;
        const bevel = pill ? 50.4 : Math.min(50.4, radius / unit * 1.2);
        panels.lens.set([unit, bevel, pill ? 0 : bevel * 0.35, 44], o);
      } else {
        // 面板边缘的折射量是视口的 6.5%，但不超过面板短边的一半多一点，小面板才不会折到很远的地方去
        const lim = 1.1 * Math.min(hw, hh);
        panels.lens.set([k, Math.min(0.065 * App.W * d, lim), Math.min(0.065 * H * d, lim), 0], o);
      }
      n++;
    }
    panels.count = n;
  }

  // ---------- 输入 ----------
  addEventListener('pointermove', e => {
    mouse.x = e.clientX; mouse.y = e.clientY;
    // 夜湖背景：鼠标划过湖面起涟漪
    if (Scene.mode === 'lake' && e.target.classList && e.target.classList.contains('screen') && e.clientY > App.H * (1 - Scene.HY) + 4) {
      const sp = Math.hypot(e.movementX || 0, e.movementY || 0);
      if (sp > 1.5) Scene.drop(mouse.x, mouse.y, Math.min(0.5, sp * 0.02), 2.6);
    }
  });
  // 夜湖背景：点夜空放一发烟花，点湖面起涟漪
  addEventListener('pointerdown', e => {
    if (Scene.mode !== 'lake' || !e.target.classList || !e.target.classList.contains('screen')) return;
    if (e.clientY < App.H * (1 - Scene.HY) - 6) Scene.launchAt(e.clientX, e.clientY);
    else Scene.drop(e.clientX, e.clientY, 1.5, 4);
  });
  addEventListener('keydown', e => { const s = screens[App.cur]; if (s && s.key && !busy) s.key(e); });
  addEventListener('contextmenu', e => e.preventDefault());

  function layout() {
    App.W = innerWidth; App.H = innerHeight;
    App.rem = 10 * clamp(Math.min(App.W / 1280, App.H / 760), 0.7, 2.6);
    document.documentElement.style.fontSize = App.rem + 'px';
  }
  addEventListener('resize', () => { Scene.resize(); layout(); });

  // ---------- 主循环 ----------
  let last = 0, showT = 1.2;
  function tick(dt) {
    frameNo++;
    if (Scene.mode === 'lake' && (showT -= dt) <= 0) {
      // 烟花大多放在界面右侧的天空，偶尔在界面上方：它和它的倒影会透过玻璃折射出来
      showT = rnd(2.2, 4.8);
      Scene.launchAt((Math.random() < 0.3 ? rnd(0.08, 0.34) : rnd(0.4, 0.95)) * App.W, rnd(0.07, 0.3) * App.H);
    }
    const s = screens[App.cur];
    if (s && s.tick) s.tick(dt);
    writePanels(dt);
    Scene.frame(dt, panels, mouse.x, mouse.y);
  }
  function frame(now) {
    tick(clamp((now - last) / 1000, 0.001, 0.05)); last = now;
    requestAnimationFrame(frame);
  }

  const fail = e => { $('#err').textContent = 'Failed to start: ' + (e && e.message || e); };
  addEventListener('error', e => fail(e.error || e.message));
  App.start = function () {
    try {
      Scene.init($('#gl'));
      const boot = () => {
        layout();
        // 调试参数：#s=sp 直接打开某个界面（main、sp、mp、game），#t=6 先快进 6 秒，
        // #m=0.5,0.7 把鼠标放到屏幕比例位置，#b=0.2,0.4 在该位置炸开一发烟花
        const ff = App.arg('t'), hm = App.arg('m'), hb = App.arg('b');
        if (hm) { const p = hm.split(','); mouse.x = +p[0] * App.W; mouse.y = +p[1] * App.H; }
        App.go(App.arg('s') || 'main', { debug: true });
        if (ff) for (let i = 0; i < +ff * 60; i++) tick(1 / 60);
        if (hb) { const p = hb.split(','); Scene.burstAt(+p[0] * App.W, +p[1] * App.H, 0, (Math.random() * 5) | 0); for (let i = 0; i < 40; i++) tick(1 / 60); }
        requestAnimationFrame(t => { last = t; frame(t); });
      };
      document.fonts.load('600 30px Inter', 'Hanabi').then(boot, boot);
    } catch (e) { fail(e); }
  };
})();
