// 主菜单、单人游戏、多人游戏。背景是实时渲染的夜湖和烟花。
(function () {
  'use strict';
  const { $, $$, ICON, rnd } = App;
  const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

  // ---------- 主菜单 ----------
  (function () {
    const sec = $('[data-screen="main"]'), nav = $('.nav', sec);
    const ITEMS = [['Singleplayer', ICON.person, 'sp'], ['Multiplayer', ICON.globe, 'mp'], ['Options', ICON.sliders], ['Quit', ICON.power]];
    nav.innerHTML = ITEMS.map(([t, ic]) => `<button class="glass it soft" data-glass="lens">${ic}<span>${t}</span></button>`).join('');
    const items = [...nav.children];
    items.forEach((b, i) => b.addEventListener('click', () => { if (ITEMS[i][2]) App.go(ITEMS[i][2]); }));
    // 方向键选择，回车确认；鼠标一动就交还给悬停
    let focus = -1;
    const setFocus = i => { focus = i; items.forEach((b, k) => b.classList.toggle('on', k === i)); };
    nav.addEventListener('pointermove', () => { if (focus >= 0) setFocus(-1); });
    App.screen('main', {
      enter() { const f = App.arg('f'); setFocus(f != null ? +f : -1); },
      key(e) {
        if (e.key === 'ArrowDown') setFocus((focus + 1) % items.length);
        else if (e.key === 'ArrowUp') setFocus((focus + items.length - 1) % items.length);
        else if (e.key === 'Enter' && focus >= 0) items[focus].click();
      },
    });
  })();

  // ---------- 列表页 ----------
  // 单人游戏和多人游戏共用：选中一行、行内改名、删除前确认、方向键选择、回车进入、Esc 返回。
  function listPage(name, o) {
    const sec = $(`[data-screen="${name}"]`), list = $('.list', sec), play = $('.play', sec);
    const items = o.items;
    let sel = 0, editing = -1, asking = -1;
    function render() {
      list.innerHTML = items.map((it, i) => {
        const title = i === editing ? `<input value="${esc(it.name)}" maxlength="24" spellcheck="false">` : `<div class="n">${esc(it.name)}</div>`;
        const ops = i === asking
          ? `<div class="ops"><button class="tx" data-act="cancel">Cancel</button><button class="tx danger" data-act="remove">Delete</button></div>`
          : `<div class="ops"><button class="ic" data-act="edit">${ICON.pencil}</button><button class="ic" data-act="ask">${ICON.trash}</button></div>`;
        return `<div class="row${i === sel ? ' sel' : ''}" data-i="${i}">${o.lead ? o.lead(it) : ''}<div class="t">${title}<div class="m">${esc(o.meta(it))}</div></div>${ops}${o.tail ? o.tail(it) : ''}</div>`;
      }).join('');
      play.disabled = !items.length;
      const inp = $('input', list);
      if (inp) {
        inp.focus(); inp.select();
        const commit = ok => { if (editing < 0) return; const v = inp.value.trim(); if (ok && v) items[editing].name = v; editing = -1; render(); };
        inp.addEventListener('keydown', e => { e.stopPropagation(); if (e.key === 'Enter') commit(true); else if (e.key === 'Escape') commit(false); });
        inp.addEventListener('blur', () => commit(true));
      }
      const row = $('.row.sel', list);
      if (row) row.scrollIntoView({ block: 'nearest' });
    }
    const select = i => { if (i === sel && asking < 0) return; sel = i; asking = -1; render(); };
    list.addEventListener('click', e => {
      const row = e.target.closest('.row'); if (!row || e.target.tagName === 'INPUT') return;
      const i = +row.dataset.i, act = (e.target.closest('[data-act]') || {}).dataset;
      if (!act) return select(i);
      if (act.act === 'edit') { sel = i; asking = -1; editing = i; }
      else if (act.act === 'ask') { sel = i; asking = i; }
      else if (act.act === 'cancel') asking = -1;
      else if (act.act === 'remove') { items.splice(i, 1); asking = -1; sel = Math.min(sel, items.length - 1); }
      render();
    });
    list.addEventListener('dblclick', e => { const row = e.target.closest('.row'); if (row && !e.target.closest('[data-act]') && e.target.tagName !== 'INPUT') enter(); });
    const enter = () => { if (items[sel]) App.go('game', { from: name, title: items[sel].name }); };
    play.addEventListener('click', enter);
    $('.back', sec).innerHTML = ICON.back;
    $('.back', sec).addEventListener('click', () => App.go('main'));
    App.screen(name, {
      enter() { editing = asking = -1; render(); if (o.enter) o.enter(); },
      key(e) {
        if (e.target.tagName === 'INPUT') return;
        if (e.key === 'ArrowDown') select(Math.min(sel + 1, items.length - 1));
        else if (e.key === 'ArrowUp') select(Math.max(sel - 1, 0));
        else if (e.key === 'Enter') enter();
        else if (e.key === 'Escape') { if (asking >= 0) { asking = -1; render(); } else App.go('main'); }
      },
    });
    return { sec, render, add(it, edit) { items.unshift(it); sel = 0; asking = -1; editing = edit ? 0 : -1; render(); }, items };
  }

  // ---------- 单人游戏 ----------
  (function () {
    const worlds = [
      { name: 'New World', mode: 'Survival', date: 'Today 21:40' },
      { name: 'PvP Practice', mode: 'Creative', date: 'Yesterday 23:12' },
      { name: 'Redstone Lab', mode: 'Creative', date: 'Dec 2' },
      { name: 'Skyblock', mode: 'Survival', date: 'Nov 27' },
      { name: 'Hardcore #3', mode: 'Hardcore', date: 'Nov 9' },
      { name: 'Builds', mode: 'Creative', date: 'Oct 30' },
      { name: 'Parkour Map', mode: 'Adventure', date: 'Oct 18' },
    ];
    const page = listPage('sp', { items: worlds, meta: w => `${w.mode} · ${w.date}` });
    $('.add', page.sec).addEventListener('click', () => page.add({ name: 'New World', mode: 'Survival', date: 'Just now' }, true));
  })();

  // ---------- 多人游戏 ----------
  (function () {
    const servers = [
      { name: 'Hanabi Test', addr: 'test.hanabi.local', motd: '1.8.9 · Bed Wars / SkyWars', on: 128, max: 500, ping: 23, hue: 205 },
      { name: 'Practice', addr: 'practice.example', motd: 'NoDebuff · Sumo · Boxing', on: 46, max: 200, ping: 41, hue: 265 },
      { name: 'Survival', addr: 'survival.example', motd: 'Vanilla survival, weekly backups', on: 12, max: 60, ping: 87, hue: 140 },
      { name: 'Minigames', addr: 'play.example', motd: 'Kit PvP · Murder Mystery · Hide and Seek', on: 1893, max: 5000, ping: 164, hue: 28 },
      { name: 'Local Server', addr: 'localhost:25565', motd: 'A Minecraft Server', on: 0, max: 20, ping: 1, hue: 0, grey: true },
      { name: 'Friends', addr: '192.168.1.20', motd: '', on: 0, max: 0, ping: -1, hue: 330 },
    ];
    const pingHtml = s => s.wait ? `<div class="ping wait"><i></i>…</div>`
      : s.ping < 0 ? `<div class="ping bad"><i></i>Offline</div>`
      : `<div class="ping${s.ping > 150 ? ' bad' : s.ping > 80 ? ' mid' : ''}"><i></i>${s.ping} ms</div>`;
    const page = listPage('mp', {
      items: servers,
      meta: s => s.motd || s.addr,
      lead: s => `<div class="tile" style="background:${s.grey ? 'rgba(255,255,255,.14)' : `hsl(${s.hue} 46% 46%)`}">${esc([...s.name][0].toUpperCase())}</div>`,
      tail: s => `<div class="stat">${s.wait || s.ping < 0 ? '&nbsp;' : `${s.on} / ${s.max}`}${pingHtml(s)}</div>`,
      enter() { closeField(); },
    });
    // 重新测延迟：每个服务器先显示等待，再陆续出结果
    function refresh(only) {
      (only || servers).forEach(s => {
        s.wait = true;
        setTimeout(() => { s.wait = false; if (s.ping >= 0 || only) s.ping = s.unreachable ? -1 : Math.max(1, Math.round((s.ping > 0 ? s.ping : 60) * rnd(0.8, 1.25))); page.render(); }, rnd(300, 1100));
      });
      page.render();
    }
    const refreshBtn = $('.refresh', page.sec);
    refreshBtn.innerHTML = ICON.refresh;
    refreshBtn.addEventListener('click', () => refresh());

    // 直接连接和添加共用一个地址输入框：回车确认，Esc 或失去焦点取消
    const acts = $('.acts', page.sec), field = $('.field input', page.sec);
    let fieldMode = null;
    function openField(mode) { fieldMode = mode; acts.classList.add('typing'); field.value = ''; field.focus(); }
    function closeField() { fieldMode = null; acts.classList.remove('typing'); field.blur(); }
    $('.direct', page.sec).addEventListener('click', () => openField('direct'));
    $('.add', page.sec).addEventListener('click', () => openField('add'));
    field.addEventListener('keydown', e => {
      e.stopPropagation();
      const v = field.value.trim();
      if (e.key === 'Escape') closeField();
      else if (e.key === 'Enter' && v) {
        const mode = fieldMode; closeField();
        if (mode === 'direct') App.go('game', { from: 'mp', title: v });
        else { const s = { name: v, addr: v, motd: '', on: Math.round(rnd(3, 90)), max: 100, ping: Math.round(rnd(20, 120)), hue: Math.round(rnd(0, 360)) }; page.add(s); refresh([s]); }
      }
    });
    field.addEventListener('blur', () => { if (fieldMode) closeField(); });
    field.parentNode.addEventListener('pointerdown', e => { if (e.target !== field) e.preventDefault(); });
  })();
})();
