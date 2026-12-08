// 游戏内界面：HUD、ClickGUI 和 HUD 布局编辑。背景是程序生成的方块世界，代替真实的游戏画面。
// 模块的开关状态是共用的：在 ClickGUI 里开关模块，HUD 的功能列表和通知会跟着变。
// 界面文字统一用英文（模块名本来就是英文，不做中英混排）。
(function () {
  'use strict';
  const { $, $$, ICON, svg, clamp, rnd } = App;
  const sec = $('[data-screen="game"]');
  const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

  // ---------- 模块数据（名称、分类和设置项取自客户端现有的模块，设置项名称译成了英文） ----------
  // when: [设置名, 值]，只有那一项等于这个值时才显示
  const M = (name, opts, def, x) => Object.assign({ type: 'mode', name, opts, v: def || 0, open: false }, x);
  const N = (name, min, max, step, def, unit, x) => Object.assign({ type: 'num', name, min, max, step, v: def, unit: unit || '' }, x);
  const B = (name, def, x) => Object.assign({ type: 'bool', name, v: !!def }, x);
  const C = (name, def, hue, x) => Object.assign({ type: 'color', name, v: def, h: hue }, x);
  const G = name => ({ type: 'group', name });
  const CAT_ICON = {
    Combat: svg('<path d="M4.5 19.5 16 8M14 4.5h5.5V10M19.5 19.5 8 8M10 4.5H4.5V10"/>'),
    Movement: svg('<path d="M13 3 5 13.5h6L10.5 21 19 10h-6z"/>'),
    Player: ICON.person,
    Render: svg('<path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="2.8"/>'),
    World: ICON.globe,
  };
  const CATS = [
    ['Combat', ['KillAura', 'AntiBot', 'AimAssist', 'KeepSprint', 'AutoClicker', 'AutoBow', 'Velocity', 'Criticals', 'ReverseKnockback']],
    ['Movement', ['Fly', 'Speed', 'NoSlow', 'Step', 'LongJump', 'Phase', 'Jesus', 'HighJump', 'Spider', 'FastLadder', 'NoWeb', 'Blink', 'TargetStrafe', 'AntiVoid', 'Parkour', 'Sprint', 'SafeWalk', 'AutoWalk', 'AutoJump', 'InventoryMove']],
    ['Player', ['NoFall', 'Reach', 'Regen', 'FastUse', 'FastBreak', 'ChestAura', 'ChestStealer', 'AutoArmor', 'AutoTool', 'InventoryManager', 'AutoRespawn', 'AutoFish', 'AutoGG', 'AutoReconnect', 'AutoQueue', 'ItemCounter']],
    ['Render', ['HUD', 'Notifications', 'TargetHUD', 'Scoreboard', 'Animations', 'Fullbright', 'Chams', 'NameProtect', 'NoRender', 'Crosshair', 'ItemPhysics', 'Ambience', 'BlockOverlay', 'Zoom', 'MotionBlur', 'HitMarker', 'FreeLook', 'Freecam', 'ESP', 'TargetESP', 'ItemESP', 'NameTags', 'Tracers', 'Radar', 'Trajectory']],
    ['World', ['Scaffold', 'Breaker', 'Surround', 'AutoFarm', 'Disabler', 'XRay', 'TimeShift', 'Weather', 'Timer', 'FastPlace', 'ChestESP', 'BlockESP', 'Waypoints']],
  ];
  const SETTINGS = {
    KillAura: [G('Target'), M('Priority', ['Closest', 'Lowest Health', 'Nearest to Crosshair']), M('Targeting', ['Lock', 'Reselect', 'Switch']), N('Switch Delay', 1, 60, 1, 12, ' ticks', { when: ['Targeting', 2] }),
      N('Range', 1, 6, 0.1, 3, ' blocks'), N('Field of View', 15, 360, 5, 360, '°'), B('Players', 1), B('Mobs', 1), B('Ignore Teammates', 1), B('Through Walls', 1),
      G('Aim'), M('Aim Point', ['Chest', 'Head', 'Nearest']), N('Max Turn per Tick', 1, 180, 1, 65, '°'),
      G('Attack'), M('Timing', ['CPS', 'Tick Interval']), N('Clicks per Second', 1, 20, 1, 6, '', { when: ['Timing', 0] }), N('Interval', 2, 20, 1, 10, ' ticks', { when: ['Timing', 1] }),
      B('Sword Only', 0), B('Wait for Hurt Time', 0), B('AutoBlock', 0), B('Hold Block Pose', 1, { when: ['AutoBlock', true] }), B('While Inventory Open', 0)],
    Speed: [M('Mode', ['Auto', 'Potion', 'BHop Low', 'BHop Mid', 'BHop High', 'Custom', 'Legit', 'Ground', 'Strafe Hop']), N('Multiplier', 105, 220, 1, 135, '%', { when: ['Mode', 0] }),
      N('Jump Height', 20, 80, 1, 42, '%'), N('Move Speed', 20, 150, 1, 70, '%'), N('Strafe Speed', 0, 150, 1, 70, '%'), N('Air Control', 0, 100, 1, 100, '%'), B('Limit Diagonal Speed', 0), B('Log Flag Snapshots', 0)],
    Fly: [M('Mode', ['Vanilla', 'Hypixel', 'Damage Boost', 'On Permission', 'On Jump']), N('Boost Speed', 50, 400, 5, 150, '%', { when: ['Mode', 2] })],
    TargetESP: [M('Mode', ['Box', 'Sigma Ring', 'Nurik Reticle', 'Astrolabe', 'Ground Pulse'], 1), C('Color', '#74DCFF', 194), B('Fill Box', 1, { when: ['Mode', 0] }), B('Outline', 1, { when: ['Mode', 0] }), N('Outline Width', 1, 5, 1, 2, ' px', { when: ['Mode', 0] })],
    ESP: [M('Mode', ['Box', 'Base Outline', 'Corner Frame', 'Health Ruler']), B('Show Armor Stands', 0)],
    HUD: [G('Module List'), M('Style', ['Glass', 'Side Line', 'Text']), M('Sort', ['Width', 'Name']), G('Brand'), B('FPS', 1), G('Status Bar'), B('Coordinates', 1), B('Speed', 1)],
    Scoreboard: [B('Show Scores', 1), N('Rows', 1, 8, 1, 8, '')],
    Notifications: [B('Toggle Feedback', 1)],
  };
  const KEYS = { KillAura: 'R', Fly: 'F', Speed: 'V', Scaffold: 'G' };
  const ON = ['KillAura', 'Velocity', 'Sprint', 'NoFall', 'AutoArmor', 'HUD', 'Notifications', 'TargetHUD', 'Scoreboard', 'ESP', 'NameTags', 'Fullbright'];
  const mods = {};
  CATS.forEach(([cat, names]) => names.forEach(n => { mods[n] = { name: n, cat, en: ON.includes(n), key: KEYS[n] || '', set: SETTINGS[n] || [] }; }));
  const opt = (mod, name) => mods[mod].set.find(s => s.name === name);
  const detail = m => { const s = m.set.find(x => x.type === 'mode'); return s ? s.opts[s.v] : ''; };
  const keyLabel = e => e.code === 'ShiftRight' ? 'RSHIFT' : e.code === 'Space' ? 'SPACE' : e.key.toUpperCase();
  // ClickGUI 自身的设置
  const ui = { material: M('Window Material', ['Liquid', 'Frosted', 'Solid']), key: 'RSHIFT' };
  // cover、frost 用在分栏上；pop 是设置面板的罩染，比分栏深一点，盖在分栏上面时才分得开
  const MATERIAL = [{ cover: '.74', frost: '7', pop: '.86' }, { cover: '.6', frost: '20', pop: '.76' }, { cover: '.97', frost: '0', pop: '.97' }];

  // ---------- 结构 ----------
  sec.innerHTML = `
    <div class="hud" data-fade>
      <div class="cross"></div>
      <div class="hotbar">${'<i></i>'.repeat(9)}</div>
      <div class="glass hud-brand num" data-glass="lens" data-cover=".5" data-w="brand"><b>Hanabi</b><span class="fps"></span></div>
      <div class="al" data-w="list"></div>
      <div class="glass hud-score" data-glass="card" data-w="score"></div>
      <div class="glass hud-stat num" data-glass="lens" data-cover=".5" data-w="stat"><span class="pos"></span><span class="bps"></span></div>
      <div class="glass hud-target" data-glass="card" data-w="target"><canvas width="8" height="8"></canvas>
        <div class="t"><div class="n"><b></b><span class="num"></span></div><div class="bar"><i class="trail"></i><i class="hp"></i></div><div class="m num"></div></div></div>
    </div>
    <div class="toasts"></div>
    <div class="cg" data-fade>
      <div class="glass cg-search" data-glass="lens" data-cover=".5">${ICON.search}<input placeholder="Search modules" spellcheck="false"></div>
      <button class="glass round cg-gear" data-glass="lens" data-cover=".5">${ICON.sliders}</button>
      <div class="glass cg-ins" data-glass="card" data-shadow=".2"></div>
    </div>
    <div class="edit" data-fade>
      <button class="glass btn soft reset" data-glass="lens" data-cover=".5">Reset</button>
      <button class="glass btn light done" data-glass="lens" data-tone="light">Done</button>
    </div>`;
  const hud = $('.hud', sec), cg = $('.cg', sec), toasts = $('.toasts', sec), ins = $('.cg-ins', sec), gear = $('.cg-gear', sec), editBar = $('.edit', sec);
  const hotbar = $$('.hotbar i', sec); hotbar[0].classList.add('sel');

  // ---------- 通知 ----------
  function toast(text, state, on) {
    if (!mods.Notifications.en || !opt('Notifications', 'Toggle Feedback').v) return;
    const el = document.createElement('div');
    el.className = 'glass toast' + (on ? '' : ' no'); el.dataset.glass = 'lens'; el.dataset.cover = '.5';
    el.innerHTML = `<i></i>${esc(text)}<span>${state}</span>`;
    toasts.appendChild(el);
    while (toasts.children.length > 3) toasts.firstChild.remove();
    requestAnimationFrame(() => requestAnimationFrame(() => el.classList.add('show')));
    setTimeout(() => { el.classList.remove('show'); setTimeout(() => el.remove(), 220); }, 2200);
  }

  // ---------- HUD ----------
  const al = $('.al', sec), score = $('.hud-score', sec), brand = $('.hud-brand', sec), stat = $('.hud-stat', sec);
  const HIDDEN = ['HUD', 'Notifications', 'TargetHUD', 'Scoreboard'];   // 不进功能列表的模块：界面类
  let listed = [];
  // 功能列表。Glass 样式下每一行是一颗清玻璃胶囊，和品牌、状态栏同一种材质
  function renderList() {
    const style = opt('HUD', 'Style').v, byName = opt('HUD', 'Sort').v === 1;
    al.className = 'al ' + (style === 0 ? 'caps' : style === 1 ? 'sh line' : 'sh');
    const cap = style === 0 ? ' glass" data-glass="lens" data-cover=".5' : '';
    const names = Object.values(mods).filter(m => m.en && !HIDDEN.includes(m.name)).map(m => m.name);
    al.innerHTML = names.map(n => `<div class="al-row${listed.includes(n) ? '' : ' new'}${cap}" data-n="${n}"><b>${n}</b>${detail(mods[n]) ? `<span>${esc(detail(mods[n]))}</span>` : ''}</div>`).join('');
    const rows = [...al.children];
    rows.sort(byName ? (a, b) => a.dataset.n.localeCompare(b.dataset.n) : (a, b) => b.offsetWidth - a.offsetWidth).forEach(r => al.appendChild(r));
    listed = names;
  }
  const SCORE = [['Red', '#ff6b6b', '✓'], ['Blue', '#6ba8ff', '✓'], ['Green', '#7fd6a0', '2'], ['Yellow', '#e9c46a', '✗'], null, ['Kills', '', '5'], ['Final Kills', '', '1'], ['Beds Broken', '', '1']];
  function renderHud() {
    const on = mods.HUD.en;
    brand.classList.toggle('off', !on); stat.classList.toggle('off', !on || !(opt('HUD', 'Coordinates').v || opt('HUD', 'Speed').v));
    $('.fps', brand).classList.toggle('off', !opt('HUD', 'FPS').v);
    $('.pos', stat).classList.toggle('off', !opt('HUD', 'Coordinates').v);
    $('.bps', stat).classList.toggle('off', !opt('HUD', 'Speed').v);
    score.classList.toggle('off', !mods.Scoreboard.en);
    score.classList.toggle('noval', !opt('Scoreboard', 'Show Scores').v);
    score.innerHTML = '<h2>Bed Wars</h2>' + SCORE.slice(0, opt('Scoreboard', 'Rows').v).map(r => r ? `<div><em>${r[1] ? `<i style="background:${r[1]}"></i>` : ''}${r[0]}</em><b>${r[2]}</b></div>` : '<hr>').join('');
    if (on) renderList(); else al.classList.add('off');
  }

  // 目标面板：点一下画面算一次攻击
  const tg = $('.hud-target', sec), tgc = $('canvas', tg).getContext('2d');
  const NAMES = ['Notch_7', 'xXSteveXx', 'Herobrine', 'BedDefender', 'SkyRunner'];
  let target = null, trail = 1, idle = 0;
  function face(seed) {
    // 8x8 的像素头像，按名字生成
    let h = 0; for (const c of seed) h = (h * 31 + c.charCodeAt(0)) >>> 0;
    const r = () => (h = (h * 1664525 + 1013904223) >>> 0) / 4294967296;
    const skin = `hsl(${24 + r() * 14} ${40 + r() * 20}% ${58 + r() * 14}%)`, hair = `hsl(${r() * 360} ${20 + r() * 40}% ${18 + r() * 22}%)`;
    for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) {
      tgc.fillStyle = y < 2 || (y < 3 && (x < 1 || x > 6)) ? hair : skin; tgc.fillRect(x, y, 1, 1);
    }
    tgc.fillStyle = '#fff'; tgc.fillRect(1, 4, 2, 1); tgc.fillRect(5, 4, 2, 1);
    tgc.fillStyle = '#2b3a67'; tgc.fillRect(2, 4, 1, 1); tgc.fillRect(5, 4, 1, 1);
    tgc.fillStyle = 'rgba(90,40,30,.55)'; tgc.fillRect(3, 6, 2, 1);
  }
  function newTarget() { target = { name: NAMES[(Math.random() * NAMES.length) | 0], hp: 20, armor: (rnd(4, 18)) | 0, dist: rnd(2.2, 4) }; trail = 1; face(target.name); $('.n b', tg).textContent = target.name; }
  function attack() {
    if (!mods.TargetHUD.en) return;
    if (!target || target.hp <= 0) newTarget();
    target.hp = Math.max(0, target.hp - rnd(1.5, 4.5)); target.dist = clamp(target.dist + rnd(-0.4, 0.4), 1.5, 4.5); idle = 0;
    tg.classList.add('show');
  }
  function tickTarget(dt) {
    if (!target) return;
    idle += dt;
    const f = target.hp / 20;
    trail += (f - trail) * (1 - Math.exp(-dt * 4));
    $('.hp', tg).style.width = f * 100 + '%';
    $('.hp', tg).style.background = f > 0.5 ? '#7fd6a0' : f > 0.25 ? '#e9c46a' : '#ff8f8f';
    $('.trail', tg).style.width = Math.max(f, trail) * 100 + '%';
    $('.n span', tg).textContent = `${Math.ceil(target.hp)} / 20`;
    $('.m', tg).textContent = `Armor ${target.armor}  ·  ${target.dist.toFixed(1)} m`;
    if (editing) return;
    if (idle > (target.hp <= 0 ? 1 : 3.5) || !mods.TargetHUD.en) { tg.classList.remove('show'); if (target.hp <= 0 || !mods.TargetHUD.en) target = null; }
  }

  // ---------- 模块开关 ----------
  function setEnabled(m, en) {
    if (m.en === en) return;
    m.en = en;
    toast(m.name, en ? 'enabled' : 'disabled', en);
    syncRow(m); syncCounts(); renderHud(); renderIns();
  }

  // ---------- ClickGUI ----------
  // 每个分类一栏：点模块名开关；点行尾的箭头或右键，设置面板紧贴着这一行弹出，鼠标不用挪远。
  // 搜索框旁边的按钮弹出界面自身的设置。同一时间只有一块设置面板。
  const SWATCH = ['#74DCFF', '#9AC9EF', '#B79CFF', '#FF8FB1', '#FFB86B', '#7FD6A0'];
  let picked = null, home = false, capture = null;      // home：界面设置是否打开；capture：正在录入快捷键的对象（模块，或 'gui'）
  const cols = CATS.map(([cat, names]) => {
    const el = document.createElement('div');
    el.className = 'glass cg-col'; el.dataset.glass = 'card';
    el.innerHTML = `<div class="cg-h">${CAT_ICON[cat]}<span>${cat}</span><i class="cnt num"></i></div><div class="cg-b">${names.map(n =>
      `<div class="mod" data-n="${n}"><span class="nm">${n}</span><kbd></kbd><button class="go">${ICON.chevron}</button></div>`).join('')}</div>`;
    cg.insertBefore(el, ins);
    // 下面还有内容没显示完时，底部渐隐
    const body = el.lastChild, more = () => body.classList.toggle('fade', body.scrollHeight - body.scrollTop - body.clientHeight > 2);
    body.addEventListener('scroll', more); el.more = more; el.cat = cat;
    return el;
  });
  const fades = () => cols.forEach(c => c.more());
  function syncRow(m) {
    const r = $(`.mod[data-n="${m.name}"]`, cg);
    r.classList.toggle('en', m.en); r.classList.toggle('sel', picked === m);
    $('kbd', r).textContent = m.key; $('kbd', r).classList.toggle('off', !m.key);
  }
  function syncCounts() { cols.forEach(c => { $('.cnt', c).textContent = Object.values(mods).filter(m => m.cat === c.cat && m.en).length; }); }
  function applyMaterial() { const k = MATERIAL[ui.material.v]; cols.forEach(e => { e.dataset.cover = k.cover; e.dataset.frost = k.frost; }); ins.dataset.cover = k.pop; ins.dataset.frost = k.frost; }
  const COLW = 19, GAP = 1.2, INSW = 26, TOP = 9.2;   // rem，和 ui.css 里 .cg-col、.cg-ins 的尺寸一致
  function placeCols() {
    const left = (App.W / App.rem - cols.length * COLW - (cols.length - 1) * GAP) / 2;
    cols.forEach((c, i) => { c.style.left = left + i * (COLW + GAP) + 'rem'; });
    $('.cg-search', cg).style.left = left + 'rem'; gear.style.left = left + 31.2 + 'rem';
    if (picked || home) placeIns();
  }

  // 设置控件
  const shown = (m, s) => !s.when || (m.set.find(x => x.name === s.when[0]) || {}).v === s.when[1];
  function settingHtml(s, i) {
    const id = `data-s="${i}"`;
    if (s.type === 'group') return `<div class="grp">${s.name}</div>`;
    if (s.type === 'bool') return `<div class="s-line" ${id} data-act="bool"><span>${s.name}</span><i class="sw${s.v ? ' on' : ''}"></i></div>`;
    if (s.type === 'num') {
      const f = (s.v - s.min) / (s.max - s.min) * 100;
      return `<div class="s-num"><div class="s-line"><span>${s.name}</span><b class="num">${+s.v.toFixed(2)}${s.unit}</b></div><div class="sl" ${id}><i style="width:${f}%"></i><b style="left:${f}%"></b></div></div>`;
    }
    if (s.type === 'mode') {
      // 选项少而短时并排成一条，否则用下拉
      if (s.opts.length <= 3 && s.opts.join('').length <= 24) return `<div class="s-seg"><span>${s.name}</span><div class="seg">${s.opts.map((o, k) => `<button ${id} data-act="opt" data-k="${k}"${k === s.v ? ' class="cur"' : ''}>${esc(o)}</button>`).join('')}</div></div>`;
      return `<div class="s-line" ${id} data-act="mode"><span>${s.name}</span><button class="pick${s.open ? ' open' : ''}"><span>${esc(s.opts[s.v])}</span>${ICON.chevron}</button></div>`
        + (s.open ? `<div class="opts">${s.opts.map((o, k) => `<button ${id} data-act="opt" data-k="${k}"${k === s.v ? ' class="cur"' : ''}>${esc(o)}</button>`).join('')}</div>` : '');
    }
    if (s.type === 'color') return `<div class="s-num"><div class="s-line"><span>${s.name}</span><b class="dot" style="background:${s.v}"></b></div><div class="sl hue" ${id}><b style="left:${s.h / 3.6}%"></b></div>`
      + `<div class="sws">${SWATCH.map(c => `<button ${id} data-act="color" data-c="${c}" style="background:${c}"${c === s.v ? ' class="cur"' : ''}></button>`).join('')}</div></div>`;
    return '';
  }
  const keycap = (who, key) => `<button class="keycap${capture === who ? ' wait' : ''}">${capture === who ? 'Press a key' : (key || 'None')}</button>`;
  function renderIns() {
    const m = picked;
    gear.classList.toggle('on', home);
    // 面板打开时其余分栏压暗，被点的那一栏保持原样
    cols.forEach(c => c.classList.toggle('dim', !!(m ? m.cat !== c.cat : home)));
    if (!m && !home) { ins.classList.remove('show'); cols.forEach(c => { c.style.clipPath = ''; }); return; }
    const top = ins.lastChild && ins.lastChild.scrollTop || 0;
    if (!m) ins.innerHTML = `<div class="in-h"><div class="tt"><b>Interface</b></div></div><div class="in-b">
        ${settingHtml(ui.material, 'ui')}
        <div class="s-line" data-act="guikey"><span>Open ClickGUI</span>${keycap('gui', ui.key)}</div>
        <div class="s-line" data-act="layout"><span>HUD Layout</span><button class="pick"><span>Edit</span></button></div></div>`;
    else ins.innerHTML = `<div class="in-h"><div class="tt stack"><b>${m.name}</b><span>${m.cat}</span></div><i class="sw big${m.en ? ' on' : ''}" data-act="en"></i></div><div class="in-b">
        <div class="s-line" data-act="key"><span>Keybind</span>${keycap(m, m.key)}</div>
        ${m.set.map((s, i) => shown(m, s) ? settingHtml(s, i) : '').join('')}</div>`;
    ins.lastChild.scrollTop = top;
    ins.classList.add('show');
    placeIns();
  }
  // 设置面板的位置：模块的设置贴着那一行，默认在分栏右侧，放不下时在左侧；界面设置在按钮下方。
  // 玻璃画在画布上，画布在所有文字下面，所以被面板盖住的分栏要把那一块内容挖掉，否则文字会透上来。
  function placeIns() {
    const rem = App.rem, minTop = TOP * rem, w = INSW * rem;
    let left, top = minTop;
    if (picked) {
      const row = $(`.mod[data-n="${picked.name}"]`, cg), c = row.closest('.cg-col').getBoundingClientRect(), r = row.getBoundingClientRect();
      left = c.right + 0.8 * rem;
      if (left + w > App.W - 1.5 * rem) left = c.left - 0.8 * rem - w;
      top = (r.height ? clamp(r.top, c.top, c.bottom - r.height) : c.top + 5 * rem) - 2.05 * rem;   // 面板标题和这一行对齐
    } else left = gear.getBoundingClientRect().left;
    ins.style.maxHeight = (App.H - minTop - 2 * rem) / rem + 'rem';
    top = clamp(top, minTop, Math.max(minTop, App.H - 2 * rem - ins.offsetHeight));
    ins.style.left = left / rem + 'rem'; ins.style.top = top / rem + 'rem';
    const b = ins.getBoundingClientRect();
    cols.forEach(c => {
      const r = c.getBoundingClientRect(), x1 = Math.max(b.left - r.left, 0), x2 = Math.min(b.right - r.left, r.width), y1 = Math.max(b.top - r.top, 0), y2 = Math.min(b.bottom - r.top, r.height);
      c.style.clipPath = x2 > x1 && y2 > y1 ? `polygon(evenodd, 0 0, 100% 0, 100% 100%, 0 100%, 0 0, ${x1}px ${y1}px, ${x2}px ${y1}px, ${x2}px ${y2}px, ${x1}px ${y2}px, ${x1}px ${y1}px)` : '';
    });
  }
  function pick(m) {
    const old = picked; picked = m; home = false; capture = null;
    if (old) syncRow(old);
    if (m) { syncRow(m); $(`.mod[data-n="${m.name}"]`, cg).scrollIntoView({ block: 'nearest' }); }
    renderIns(); if (m) ins.lastChild.scrollTop = 0;
  }
  cg.addEventListener('click', e => {
    const row = e.target.closest('.mod');
    if (row) { const m = mods[row.dataset.n]; if (e.target.closest('.go')) pick(picked === m ? null : m); else setEnabled(m, !m.en); return; }
    if (e.target.closest('.cg-gear')) { const v = !home; pick(null); home = v; return renderIns(); }
    const a = e.target.closest('[data-act]');
    if (!a || !ins.contains(a)) {
      // 点在空白处：收起设置面板
      if ((picked || home) && !ins.contains(e.target) && !e.target.closest('.cg-search')) pick(null);
      return;
    }
    const act = a.dataset.act, m = picked, s = a.dataset.s === 'ui' ? ui.material : m && m.set[+a.dataset.s];
    if (act === 'en') return setEnabled(m, !m.en);
    if (act === 'layout') return setEdit(true);
    if (act === 'guikey') capture = capture === 'gui' ? null : 'gui';
    else if (act === 'key') capture = capture === m ? null : m;
    else if (act === 'bool') s.v = !s.v;
    else if (act === 'mode') s.open = !s.open;
    else if (act === 'opt') { s.v = +a.dataset.k; s.open = false; }
    else if (act === 'color') { s.v = a.dataset.c; s.h = [194, 207, 256, 342, 31, 143][SWATCH.indexOf(s.v)]; }
    if (s === ui.material) applyMaterial();
    renderIns(); renderHud();
  });
  cg.addEventListener('contextmenu', e => { const row = e.target.closest('.mod'); if (row) pick(mods[row.dataset.n]); });
  // 滑块：按下即跳到该位置，按住拖动。色相条也是一个滑块
  cg.addEventListener('pointerdown', e => {
    const sl = e.target.closest('.sl'); if (!sl || !picked) return;
    const s = picked.set[+sl.dataset.s], box = sl.parentNode;
    const move = ev => {
      const r = sl.getBoundingClientRect(), f = clamp((ev.clientX - r.left) / r.width, 0, 1);
      if (s.type === 'color') {
        s.h = Math.round(f * 360); s.v = `hsl(${s.h} 100% 73%)`;
        sl.lastChild.style.left = f * 100 + '%'; $('.dot', box).style.background = s.v; $$('.sws .cur', box).forEach(b => b.classList.remove('cur'));
        return;
      }
      s.v = clamp(Math.round((s.min + f * (s.max - s.min)) / s.step) * s.step, s.min, s.max);
      const p = (s.v - s.min) / (s.max - s.min) * 100;
      sl.children[0].style.width = p + '%'; sl.children[1].style.left = p + '%'; $('.num', box).textContent = +s.v.toFixed(2) + s.unit;
      renderHud();
    };
    sl.setPointerCapture(e.pointerId); move(e);
    sl.onpointermove = move; sl.onpointerup = sl.onpointercancel = () => { sl.onpointermove = null; };
  });
  const search = $('.cg-search input', sec);
  search.addEventListener('input', () => {
    const q = search.value.trim().toLowerCase();
    cols.forEach(c => {
      let n = 0;
      $$('.mod', c).forEach(r => { const hit = !q || r.dataset.n.toLowerCase().includes(q); r.classList.toggle('hide', !hit); if (hit) n++; });
      c.classList.toggle('none', !n);
    });
    fades();
  });
  search.addEventListener('keydown', e => { if (e.key !== 'Escape') e.stopPropagation(); });
  search.parentNode.addEventListener('pointerdown', e => { if (e.target !== search) { e.preventDefault(); search.focus(); } });

  let open = false, editing = false;
  function setOpen(v) {
    open = v; cg.classList.toggle('open', v); hud.classList.toggle('away', v);
    if (v) { renderIns(); fades(); } else { if (picked || home) pick(null); capture = null; search.blur(); held.clear(); }
  }

  // ---------- HUD 布局编辑：拖动各个组件 ----------
  function setEdit(v) {
    editing = v;
    if (v) { setOpen(false); if (!target) newTarget(); idle = 0; }
    hud.classList.toggle('arrange', v); editBar.classList.toggle('show', v);
    if (!v) { tg.classList.remove('show'); setOpen(true); home = true; renderIns(); }
  }
  hud.addEventListener('pointerdown', e => {
    const w = e.target.closest('[data-w]'); if (!editing || !w) return;
    const r = w.getBoundingClientRect(), dx = e.clientX - r.left, dy = e.clientY - r.top, right = w.dataset.w === 'list' || w.dataset.w === 'score';
    w.setPointerCapture(e.pointerId);
    const move = ev => {
      const x = clamp(ev.clientX - dx, 0, App.W - r.width), y = clamp(ev.clientY - dy, 0, App.H - r.height);
      Object.assign(w.style, { transform: 'none', bottom: 'auto', top: y / App.rem + 'rem' }, right ? { left: 'auto', right: (App.W - x - r.width) / App.rem + 'rem' } : { right: 'auto', left: x / App.rem + 'rem' });
    };
    w.onpointermove = move; w.onpointerup = w.onpointercancel = () => { w.onpointermove = null; };
  });
  $('.reset', editBar).addEventListener('click', () => $$('[data-w]', hud).forEach(w => { w.style.cssText = ''; }));
  $('.done', editBar).addEventListener('click', () => setEdit(false));

  // ---------- 视角和移动（只在 HUD 界面）：WASD 走动，按住鼠标拖动转视角，单击算一次攻击 ----------
  const held = new Set();
  const pos = { x: 12.3, y: 64, z: -8.5 };
  let bps = 0, drag = null;
  addEventListener('keyup', e => held.delete(e.code));
  sec.addEventListener('pointerdown', e => {
    if (open || editing || e.button !== 0 || e.target.closest('.cg,.edit')) return;
    drag = { x: e.clientX, y: e.clientY, moved: false }; sec.setPointerCapture(e.pointerId);
  });
  sec.addEventListener('pointermove', e => {
    if (!drag) return;
    const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
    if (!drag.moved && Math.hypot(dx, dy) < 4) return;
    drag.moved = true; drag.x = e.clientX; drag.y = e.clientY;
    Scene.view.yaw -= dx * 0.0032; Scene.view.pitch = clamp(Scene.view.pitch + dy * 0.0032, -1.1, 0.9);
  });
  sec.addEventListener('pointerup', () => { if (drag && !drag.moved) attack(); drag = null; });
  sec.addEventListener('wheel', e => {
    if (open || editing) return;
    const i = hotbar.findIndex(s => s.classList.contains('sel'));
    hotbar[i].classList.remove('sel'); hotbar[(i + (e.deltaY > 0 ? 1 : 8)) % 9].classList.add('sel');
  });

  let fpsT = 0, fpsN = 0;
  App.screen('game', {
    scene: 'world',
    enter(arg) {
      // 调试参数：#gui=1 进来就打开 ClickGUI，#pick=KillAura 同时选中一个模块，#edit=1 进入 HUD 布局编辑，#v=x,z,yaw,pitch 指定机位
      const v = App.arg('v'), dbg = arg && arg.debug;
      if (v) { const p = v.split(',').map(Number); Object.assign(Scene.view, { x: p[0], z: p[1], yaw: p[2], pitch: p[3] }); }
      editing = false; hud.classList.remove('arrange'); editBar.classList.remove('show');
      picked = dbg && mods[App.arg('pick')] || null; home = false;
      placeCols(); applyMaterial(); Object.values(mods).forEach(syncRow); syncCounts(); renderHud();
      setOpen(!!(dbg && (App.arg('gui') || App.arg('pick'))));
      if (dbg && App.arg('edit')) setEdit(true);
      this.from = arg && arg.from || 'main';
    },
    leave() { held.clear(); toasts.innerHTML = ''; },
    key(e) {
      if (capture) {
        // 录入快捷键：Esc 取消，Delete 清除
        const k = e.key === 'Escape' ? null : e.key === 'Delete' ? '' : keyLabel(e);
        if (k != null) { if (capture === 'gui') { if (k) ui.key = k; } else { capture.key = k; syncRow(capture); } }
        capture = null; renderIns(); e.preventDefault(); return;
      }
      if (keyLabel(e) === ui.key && !editing) return setOpen(!open);
      if (e.key === 'Escape') return editing ? setEdit(false) : open ? (picked || home ? pick(null) : setOpen(false)) : App.go(this.from);
      if (open || editing || e.repeat) return;
      held.add(e.code);
      if (/^Digit[1-9]$/.test(e.code)) { hotbar.forEach(s => s.classList.remove('sel')); hotbar[+e.code[5] - 1].classList.add('sel'); return; }
      const m = Object.values(mods).find(x => x.key && x.key === keyLabel(e));
      if (m) setEnabled(m, !m.en);
    },
    tick(dt) {
      // 移动
      const f = (held.has('KeyW') ? 1 : 0) - (held.has('KeyS') ? 1 : 0), s = (held.has('KeyD') ? 1 : 0) - (held.has('KeyA') ? 1 : 0);
      const want = (f || s) && !open && !editing ? (mods.Speed.en ? 7.8 : mods.Sprint.en ? 5.6 : 4.3) : 0;
      bps += (want - bps) * (1 - Math.exp(-dt * 10));
      if (bps > 0.05 && (f || s)) {
        const v = Scene.view, sy = Math.sin(v.yaw), cy = Math.cos(v.yaw), l = Math.hypot(f, s);
        const mx = (sy * f + cy * s) / l * bps * dt, mz = (cy * f - sy * s) / l * bps * dt;
        v.x += mx; v.z += mz; pos.x += mx; pos.z += mz;
      }
      $('.pos', stat).innerHTML = `<i>X</i>${pos.x.toFixed(1)}&ensp;<i>Y</i>${pos.y.toFixed(1)}&ensp;<i>Z</i>${pos.z.toFixed(1)}`;
      $('.bps', stat).textContent = (bps < 0.05 ? 0 : bps).toFixed(1) + ' BPS';
      // 帧率：半秒统计一次
      fpsT += dt; fpsN++;
      if (fpsT >= 0.5) { $('.fps', brand).textContent = Math.round(fpsN / fpsT) + ' FPS'; fpsT = fpsN = 0; }
      tickTarget(dt);
    },
  });
  addEventListener('resize', () => { if (App.cur === 'game') placeCols(); });
})();
