// Hanabi ClickGUI 风格对比：同一套布局与交互，四种视觉语言。
// 动效只有状态过渡（约 120ms、无回弹），写在 CSS 里；这里只管数据、交互和玻璃面板参数。
(function () {
  'use strict';
  const $ = (s, r) => (r || document).querySelector(s);
  const ui = $('#ui'), win = $('#win'), rail = $('.rail'), rows = $('.rows'), sets = $('.sets'), search = $('.search input');
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  const rnd = (a, b) => a + Math.random() * (b - a);
  const svg = d => `<svg class="ic" viewBox="0 0 24 24">${d}</svg>`;
  const IC = {
    sword: svg('<path d="M14.5 4H20v5.5L10 19.5 4.5 14z"/><path d="M4 20l3.2-3.2M13 5.5l5.5 5.5"/>'),
    move: svg('<path d="M4 12h13M12 6l6 6-6 6"/>'),
    user: svg('<circle cx="12" cy="8" r="4"/><path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7"/>'),
    eye: svg('<path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>'),
    cube: svg('<path d="M12 2.5l8.5 4.8v9.4L12 21.5l-8.5-4.8V7.3z"/><path d="M3.5 7.3L12 12l8.5-4.7M12 12v9.5"/>'),
  };

  // 玻璃面板参数（设计像素）：圆角、斜切、底色（线性空间）、边缘高光、阴影、折射带宽与折射量
  const STYLES = {
    a: { zh: '斜切暗玻璃', glass: { r: 0, cham: 18, tint: [0.012, 0.020, 0.042, 0.82], rim: 0.9, shadow: 0.9, band: 10, refr: 8 } },
    b: { zh: '极简暗色', glass: { r: 10, cham: 0, tint: [0.014, 0.015, 0.019, 0.97], rim: 0, shadow: 1, band: 1, refr: 0 } },
    c: { zh: '圆角玻璃', glass: { r: 20, cham: 0, tint: [0.030, 0.034, 0.050, 0.62], rim: 1, shadow: 0.7, band: 26, refr: 28 } },
    d: { zh: '精修原版', glass: { r: 6, cham: 0, tint: [0.018, 0.020, 0.025, 0.72], rim: 0.15, shadow: 0.8, band: 1, refr: 0 } },
  };

  // ---------- 数据 ----------
  const CATS = [
    { zh: '战斗', ic: 'sword', mods: ['KillAura', 'TargetStrafe'] },
    { zh: '移动', ic: 'move', mods: ['Speed', 'Fly', 'Scaffold', 'VoidRescue'] },
    { zh: '玩家', ic: 'user', mods: ['ChestStealer', 'ChestAura', 'FreeLook', 'Freecam'] },
    { zh: '渲染', ic: 'eye', mods: ['TargetESP', 'ESP', 'PlayerESP', 'TargetHUD', 'HitMarker', 'NameTags', 'Tracers', 'Breadcrumbs', 'Trajectory',
      'Chams', 'Crosshair', 'Cape', 'ItemPhysics', 'BlockAnimation', 'MotionBlur', 'Ambience', 'Particles', 'Radar'] },
    { zh: '世界', ic: 'cube', mods: ['ChestESP', 'BlockESP', 'HoleESP', 'Waypoints', 'TimeShift', 'Weather', 'XRay'] },
  ];
  const ESPM = ['方框', '底部轮廓', '四角取景框', '生命刻度尺'];
  // [类型, 名称, …]：modes 选项+默认项；color 默认色；slider 最小、最大、默认、步长、单位；toggle 默认值
  const SETS = {
    TargetESP: [['modes', '模式', ['Sigma 扫描环', 'Nurik 旋转准标', '星轨仪', '地面声波', '方框'], 0], ['color', '颜色', 3],
      ['slider', '半径', 0.5, 3, 1.2, 0.1, ' 格'], ['slider', '旋转速度', 0, 100, 60, 1, '%'], ['toggle', '击杀烟花', true], ['toggle', '命中冲击波', true]],
    ESP: [['modes', '模式', ESPM, 0], ['color', '颜色', 5], ['toggle', '轮廓发光', true], ['slider', '发光强度', 0, 100, 70, 1, '%']],
    PlayerESP: [['modes', '模式', ESPM, 2], ['color', '颜色', 3], ['toggle', '轮廓发光', true]],
    HitMarker: [['modes', '样式', ['命中十字', '伤害飘字', '命中文字', '暴击', '魔法', '爱心'], 0], ['color', '颜色', 0]],
    Crosshair: [['modes', '样式', ['十字', '圆点', '十字加点'], 0], ['color', '颜色', 3], ['slider', '尺寸', 2, 12, 5, 1, '']],
    BlockAnimation: [['modes', '动作', ['1.7 经典', 'Exhibition', 'Tap', 'Slide', 'Wack', 'ZeroDay'], 1]],
    MotionBlur: [['slider', '残影强度', 5, 98, 95, 1, '%']],
    Cape: [['color', '颜色', 3], ['slider', '风力', 0, 100, 40, 1, '%'], ['toggle', '身体碰撞', true]],
    KillAura: [['slider', '攻击距离', 3, 6, 3.8, 0.1, ' 格'], ['slider', '每刻最大转角', 10, 180, 80, 1, '°'], ['slider', '搜索视野', 30, 360, 180, 1, '°']],
    Scaffold: [['toggle', '搭路时疾跑', false], ['slider', '延迟', 0, 6, 1, 1, ' 刻']],
    TargetHUD: [['modes', '位置', ['屏幕顶部', '准星旁', '自由摆放'], 0]],
    Ambience: [['color', '色调', 4], ['slider', '强度', 0, 100, 55, 1, '%']],
  };
  const DEF = [['color', '颜色', 0], ['slider', '不透明度', 0, 100, 80, 1, '%'], ['toggle', '发光', true]];
  const COLORS = ['#ffd27a', '#ff7a45', '#ff8fc7', '#6fd3ff', '#a78bfa', '#6ee7a0'];
  const enabled = new Set(['KillAura', 'Scaffold', 'ESP', 'TargetESP', 'TargetHUD', 'HitMarker', 'Cape', 'MotionBlur', 'ChestStealer']);
  const vals = {}, keys = {};
  const defOf = s => s[0] === 'modes' ? s[3] : s[0] === 'slider' ? s[4] : s[2];
  const setsOf = m => SETS[m] || DEF;
  const valsOf = m => vals[m] || (vals[m] = setsOf(m).map(defOf));
  const state = { cat: 3, mod: 'TargetESP', q: '', style: 'a' };

  // ---------- 渲染 ----------
  function renderRail() {
    rail.innerHTML = CATS.map((c, i) => `<button class="cat" data-c="${i}" title="${c.zh}">${IC[c.ic]}</button>`).join('');
  }
  function syncRail() { rail.querySelectorAll('.cat').forEach((b, i) => b.classList.toggle('on', i === state.cat)); }
  function renderList() {
    const q = state.q.trim().toLowerCase();
    const ms = q ? CATS.flatMap(c => c.mods).filter(m => m.toLowerCase().includes(q)) : CATS[state.cat].mods;
    rows.innerHTML = ms.length ? ms.map(m =>
      `<div class="row${enabled.has(m) ? ' en' : ''}${m === state.mod ? ' sel' : ''}" data-m="${m}"><span>${m}</span>` +
      `<button class="tg${enabled.has(m) ? ' on' : ''}" data-m="${m}"><i></i></button></div>`).join('') : '<div class="none">无结果</div>';
    rows.scrollTop = 0;
  }
  const fmt = (s, v) => (s[5] < 1 ? v.toFixed(1) : String(v)) + s[6];
  function renderDetail() {
    const m = state.mod, v = valsOf(m);
    $('.dhead h1').textContent = m;
    const t = $('.dhead .tg'); t.dataset.m = m; t.classList.toggle('on', enabled.has(m));
    sets.innerHTML = setsOf(m).map((s, i) => {
      if (s[0] === 'modes') return `<div class="set col"><span>${s[1]}</span><div class="chips" data-i="${i}">` +
        s[2].map((o, k) => `<button class="${k === v[i] ? 'on' : ''}" data-v="${k}">${o}</button>`).join('') + '</div></div>';
      if (s[0] === 'color') return `<div class="set"><span>${s[1]}</span><div class="sws" data-i="${i}">` +
        COLORS.map((c, k) => `<button class="${k === v[i] ? 'on' : ''}" data-v="${k}" style="--c:${c}"><i></i></button>`).join('') + '</div></div>';
      if (s[0] === 'slider') return `<div class="set"><span>${s[1]}</span><div class="sl"><div class="trk" data-i="${i}" style="--f:${(v[i] - s[2]) / (s[3] - s[2])}"><i></i><b></b></div>` +
        `<output>${fmt(s, v[i])}</output></div></div>`;
      return `<div class="set"><span>${s[1]}</span><button class="tg${v[i] ? ' on' : ''}" data-i="${i}"><i></i></button></div>`;
    }).join('') + `<div class="set"><span>快捷键</span><button class="key">${keys[m] || '无'}</button></div>`;
    sets.scrollTop = 0;
  }

  // ---------- 交互 ----------
  function setEnabled(m, on) {
    on ? enabled.add(m) : enabled.delete(m);
    win.querySelectorAll('.tg[data-m]').forEach(t => { if (t.dataset.m === m) t.classList.toggle('on', on); });
    rows.querySelectorAll('.row').forEach(r => { if (r.dataset.m === m) r.classList.toggle('en', on); });
  }
  function select(m) {
    state.mod = m; state.cat = CATS.findIndex(c => c.mods.includes(m));
    rows.querySelectorAll('.row').forEach(r => r.classList.toggle('sel', r.dataset.m === m));
    syncRail(); renderDetail();
  }
  let waiting = null;                                   // 正在等待按键的快捷键按钮
  function stopWait(name) {
    if (!waiting) return;
    if (name !== undefined) keys[state.mod] = name;
    waiting.classList.remove('wait'); waiting.textContent = keys[state.mod] || '无'; waiting = null;
  }
  win.addEventListener('click', e => {
    const b = e.target.closest('button'), row = e.target.closest('.row');
    if (waiting && b !== waiting) stopWait();
    if (b && b.classList.contains('cat')) {
      state.cat = +b.dataset.c; state.q = search.value = ''; state.mod = CATS[state.cat].mods[0];
      syncRail(); renderList(); renderDetail();
    } else if (b && b.classList.contains('tg')) {
      if (b.dataset.m) setEnabled(b.dataset.m, !enabled.has(b.dataset.m));
      else { const v = valsOf(state.mod); v[b.dataset.i] = !v[b.dataset.i]; b.classList.toggle('on', v[b.dataset.i]); }
    } else if (b && b.classList.contains('key')) {
      if (waiting === b) stopWait(); else { waiting = b; b.classList.add('wait'); b.textContent = '按下按键'; }
    } else if (b && b.parentNode.dataset.i !== undefined) {   // 模式或颜色
      valsOf(state.mod)[b.parentNode.dataset.i] = +b.dataset.v;
      for (const o of b.parentNode.children) o.classList.toggle('on', o === b);
    } else if (row) select(row.dataset.m);
  });
  search.addEventListener('input', () => { state.q = search.value; renderList(); });
  addEventListener('keydown', e => {
    if (waiting) {
      e.preventDefault();
      stopWait(e.key === 'Escape' ? '' : e.key === ' ' ? 'SPACE' : e.key.length === 1 ? e.key.toUpperCase() : e.code.replace(/Left$/, '').toUpperCase());
    } else if (document.activeElement !== search && 'abcd'['1234'.indexOf(e.key)]) setStyle('abcd'['1234'.indexOf(e.key)]);
    else if (e.key === 'Escape') search.blur();
  }, true);

  // 滑块和拖动窗口：都是按下即跟手，没有惯性
  let W = innerWidth, H = innerHeight, scale = 1, ww = 880, wh = 540, moved = false;
  const pos = { x: 0, y: 0 }, mouse = { x: W / 2, y: H / 2 };
  let drag = null;
  function slide(trk, x) {
    const r = trk.getBoundingClientRect(), i = +trk.dataset.i, s = setsOf(state.mod)[i];
    const raw = s[2] + clamp((x - r.left) / r.width, 0, 1) * (s[3] - s[2]);
    const v = +(Math.round(raw / s[5]) * s[5]).toFixed(4);
    valsOf(state.mod)[i] = v;
    trk.style.setProperty('--f', (v - s[2]) / (s[3] - s[2]));
    trk.parentNode.querySelector('output').textContent = fmt(s, v);
  }
  function place() {
    pos.x = Math.round(clamp(pos.x, 0, Math.max(0, W - ww))); pos.y = Math.round(clamp(pos.y, 0, Math.max(0, H - wh)));
    win.style.transform = `translate(${pos.x}px,${pos.y}px)`;
  }
  win.addEventListener('pointerdown', e => {
    if (e.button) return;
    const trk = e.target.closest('.trk');
    if (trk) { drag = { trk }; slide(trk, e.clientX); }
    else if ((e.target.closest('.dhead') || e.target === rail) && !e.target.closest('button')) drag = { ox: e.clientX - pos.x, oy: e.clientY - pos.y };
    else return;
    win.setPointerCapture(e.pointerId); e.preventDefault();
    if (document.activeElement === search) search.blur();
  });
  win.addEventListener('pointermove', e => {
    if (!drag) return;
    if (drag.trk) slide(drag.trk, e.clientX);
    else { pos.x = e.clientX - drag.ox; pos.y = e.clientY - drag.oy; moved = true; place(); }
  });
  const endDrag = () => { drag = null; };
  win.addEventListener('pointerup', endDrag); win.addEventListener('pointercancel', endDrag);

  // 背景：点夜空放一发烟花，点湖面或划过湖面起涟漪
  ui.addEventListener('pointerdown', e => {
    if (e.target !== ui) return;
    if (waiting) stopWait();
    if (e.clientY < H * (1 - Scene.HY) - 6) Scene.launchAt(e.clientX, e.clientY);
    else Scene.drop(e.clientX, e.clientY, 1.5, 4);
  });
  addEventListener('pointermove', e => {
    mouse.x = e.clientX; mouse.y = e.clientY;
    if (e.target === ui && e.clientY > H * (1 - Scene.HY) + 4) {
      const sp = Math.hypot(e.movementX || 0, e.movementY || 0);
      if (sp > 1.5) Scene.drop(mouse.x, mouse.y, Math.min(0.5, sp * 0.02), 2.6);
    }
  });

  // ---------- 风格与布局 ----------
  const bar = $('#styles');
  bar.innerHTML = Object.keys(STYLES).map(k => `<button data-s="${k}">${STYLES[k].zh}</button>`).join('');
  bar.addEventListener('click', e => { const b = e.target.closest('button'); if (b) setStyle(b.dataset.s); });
  function setStyle(k) {
    state.style = ui.dataset.style = k;
    for (const b of bar.children) b.classList.toggle('on', b.dataset.s === k);
  }
  function layout() {
    W = innerWidth; H = innerHeight;
    // 界面跟着屏幕放大：1280×760 时是 1 倍，1080p 约 1.4 倍，2K 约 1.9 倍
    scale = clamp(Math.min(W / 1280, H / 760), 0.7, 2.6);
    document.documentElement.style.fontSize = 10 * scale + 'px';
    ww = win.offsetWidth; wh = win.offsetHeight;
    if (!moved) { pos.x = (W - ww) / 2; pos.y = (H - wh) / 2 + 14 * scale; }
    place();
  }
  addEventListener('resize', () => { Scene.resize(); layout(); });

  const PN = 24, panels = { rect: new Float32Array(PN * 4), par: new Float32Array(PN * 4), tint: new Float32Array(PN * 4),
    ext: new Float32Array(PN * 4), lens: new Float32Array(PN * 4), count: 1 };
  function writePanel() {
    const d = Scene.dpr, g = STYLES[state.style].glass, k = scale * d;
    panels.rect.set([(pos.x + ww / 2) * d, (H - pos.y - wh / 2) * d, ww / 2 * d, wh / 2 * d]);
    panels.par.set([g.r * k, 0, 1, 1]);
    panels.tint.set(g.tint);
    panels.ext.set([0, g.rim, g.shadow, 0]);
    panels.lens.set([Math.max(1, g.band * k), g.refr * k, g.cham * k, 0]);
  }

  // ---------- 主循环 ----------
  let last = 0, showT = 0.6;
  function tick(dt) {
    if ((showT -= dt) <= 0) {
      showT = rnd(2.2, 4.6);
      Scene.launchAt((Math.random() < 0.5 ? rnd(0.05, 0.3) : rnd(0.7, 0.95)) * W, rnd(0.08, 0.36) * H);
    }
    writePanel();
    Scene.frame(dt, panels, mouse.x, mouse.y);
  }
  function frame(now) {
    tick(clamp((now - last) / 1000, 0.001, 0.05)); last = now;
    requestAnimationFrame(frame);
  }

  const fail = e => { $('#err').textContent = '原型启动失败：' + (e && e.message || e); };
  addEventListener('error', e => fail(e.error || e.message));
  try {
    Scene.init($('#gl'));
    renderRail(); syncRail(); renderList(); renderDetail();
    // 调试：#s=b 指定风格，#t=6 先快进 6 秒，#m=0.5,0.7 把鼠标放到屏幕比例位置
    const hs = /s=([abcd])/.exec(location.hash), ff = /t=([\d.]+)/.exec(location.hash), hm = /m=([\d.]+),([\d.]+)/.exec(location.hash);
    setStyle(hs ? hs[1] : 'a');
    const boot = () => {
      layout();
      if (hm) { mouse.x = +hm[1] * W; mouse.y = +hm[2] * H; }
      if (ff) for (let i = 0; i < +ff[1] * 60; i++) tick(1 / 60);
      requestAnimationFrame(t => { last = t; frame(t); });
    };
    document.fonts && document.fonts.ready ? document.fonts.ready.then(boot, boot) : boot();
  } catch (e) { fail(e); }
})();
