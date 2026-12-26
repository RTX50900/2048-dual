/* ============================================================
   2048 · 双生 —— 界面与交互
   ============================================================ */
(function () {
  'use strict';

  var $ = function (s) { return document.querySelector(s); };
  var $$ = function (s) { return Array.prototype.slice.call(document.querySelectorAll(s)); };
  var app = $('#app');
  var board = $('#board');
  var grid = $('#grid');
  var tilesBox = $('#tiles');
  var overlay = $('#overlay');

  var G = window.Game;
  var nodes = new Map();      // tileId -> DOM
  var prevIds = new Set();
  var cellPx = 90;
  var clockTimer = null;
  var aiOn = false, aiTimer = null;
  var audioCtx = null;
  var lastTheme = null;

  /* ================= 小工具 ================= */
  function fmtTime(sec) {
    sec = Math.max(0, Math.floor(sec || 0));
    var m = Math.floor(sec / 60), s = sec % 60;
    return (m < 10 ? '0' + m : m) + ':' + (s < 10 ? '0' + s : s);
  }
  /* ================= 兜底弹窗 ================= */
  var askResolve = null;

  function openAsk(opts) {
    var box = $('#ask');
    $('#askText').textContent = opts.text;
    var inp = $('#askInput');
    inp.hidden = !opts.input;
    if (opts.input) { inp.value = opts.value || ''; }
    $('#askYes').textContent = opts.ok || '确定';
    box.hidden = false;
    setTimeout(function () { if (opts.input) { inp.focus(); inp.select(); } else { $('#askYes').focus(); } }, 30);
    return new Promise(function (res) { askResolve = res; });
  }

  function closeAsk(v) {
    $('#ask').hidden = true;
    if (askResolve) { var r = askResolve; askResolve = null; r(v); }
  }

  function askConfirm(text, ok) { return openAsk({ text: text, ok: ok }); }
  function askInput(text, value) { return openAsk({ text: text, input: true, value: value, ok: '使用' }); }

  function bindAsk() {
    $('#askYes').addEventListener('click', function () {
      var inp = $('#askInput');
      closeAsk(inp.hidden ? true : inp.value);
    });
    $('#askNo').addEventListener('click', function () { closeAsk(null); });
    $('#askInput').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { e.preventDefault(); closeAsk(this.value); }
      if (e.key === 'Escape') closeAsk(null);
    });
    $('#ask').addEventListener('click', function (e) { if (e.target === this) closeAsk(null); });
  }

  function toast(msg) {
    var t = $('#toast');
    t.textContent = msg;
    t.classList.add('show');
    clearTimeout(t._tm);
    t._tm = setTimeout(function () { t.classList.remove('show'); }, 1800);
  }
  function vibrate(ms) {
    if (!G.prefs.haptic) return;
    try {
      if (window.Android && Android.vibrate) Android.vibrate(ms || 8);
      else if (navigator.vibrate) navigator.vibrate(ms || 8);
    } catch (e) { }
  }
  function beep(freq, dur, type, gain) {
    if (!G.prefs.sound) return;
    try {
      if (!audioCtx) {
        var Ctx = window.AudioContext || window.webkitAudioContext;
        if (!Ctx) return;
        audioCtx = new Ctx();
      }
      if (audioCtx.state === 'suspended') audioCtx.resume();
      var o = audioCtx.createOscillator(), g = audioCtx.createGain();
      o.type = type || 'sine';
      o.frequency.value = freq;
      g.gain.value = 0.0001;
      o.connect(g); g.connect(audioCtx.destination);
      var t = audioCtx.currentTime;
      g.gain.exponentialRampToValueAtTime(gain == null ? 0.06 : gain, t + 0.012);
      g.gain.exponentialRampToValueAtTime(0.0001, t + (dur || 0.1));
      o.start(t); o.stop(t + (dur || 0.1) + 0.02);
    } catch (e) { }
  }

  /* ================= 主题 ================= */
  function mountGlass() {
    if (!window.QyinGlass) return;
    try {
      QyinGlass.configure({
        reflection: 'soft', appearance: 'persistent', quality: 'light',
        theme: 'light', frost: 0.56, thickness: 1.09, opacity: 1,
        elasticity: 1, follow: 1, release: 1
      });
      QyinGlass.button('#undo');
      QyinGlass.button('#newGame');
      QyinGlass.tabs('#sizeTabs', { keyboard: true });
      if ($('#sound')) QyinGlass.switch('#sound');
      setTimeout(function () { try { QyinGlass.refresh(); } catch (e) { } }, 80);
    } catch (e) { }
  }
  function unmountGlass() {
    if (!window.QyinGlass) return;
    try { QyinGlass.destroy(); } catch (e) { }
  }

  function chromeTools() {
    return '<div class="seg" id="sizeTabs" role="tablist" aria-label="棋盘尺寸">' +
      '<button type="button" data-size="3" role="tab" aria-selected="false">3×3</button>' +
      '<button type="button" data-size="4" role="tab" aria-selected="true">4×4</button>' +
      '<button type="button" data-size="5" role="tab" aria-selected="false">5×5</button>' +
      '</div>' +
      '<div class="tools-r"><span class="chip" id="modeChip" hidden>每日</span>' +
      '<label class="switch"><input type="checkbox" id="sound" checked><span>音效</span></label></div>';
  }
  function chromeActions() {
    return '<button type="button" class="btn" id="undo" data-act="undo">撤销<b id="undoCount">3</b></button>' +
      '<button type="button" class="btn primary" id="newGame" data-act="new">新游戏</button>';
  }

  function applyTheme(theme, opt) {
    opt = opt || {};
    document.body.dataset.theme = theme;
    unmountGlass();
    $('#tools').innerHTML = chromeTools();
    $('#actions').innerHTML = chromeActions();
    // 主题切换会重建控件，状态重新同步
    syncChrome();
    if (theme === 'glass') { mountGlass(); setTimeout(function () { setGlass(G.prefs.glass); }, 140); }
    if (!opt.silent) { G.setPrefs({ theme: theme }); }
    syncStatusBar();
    setCell();
  }

  function syncStatusBar() {
    if (!window.Android || !Android.setChrome) return;
    var dark = matchMedia('(prefers-color-scheme: dark)').matches;
    var theme = document.body.dataset.theme;
    var color = (theme === 'glass')
      ? (dark ? '#0B0D14' : '#EFF1F8')
      : (dark ? '#000000' : '#F1F3F5');
    try { Android.setChrome(color, !dark); } catch (e) { }
  }

  /* ================= 棋盘布局 ================= */
  function buildGrid() {
    var n = G.state.size;
    board.style.setProperty('--n', n);
    var html = '';
    for (var i = 0; i < n * n; i++) html += '<div class="cell"></div>';
    grid.innerHTML = html;
    board.setAttribute('aria-label', n + '乘' + n + '棋盘');
  }
  function setCell() {
    var n = G.state.size;
    var pad = parseFloat(getComputedStyle(board).getPropertyValue('--pad')) || 12;
    var gap = parseFloat(getComputedStyle(board).getPropertyValue('--gap')) || 10;
    var inner = board.clientWidth - pad * 2;
    var c = (inner - gap * (n - 1)) / n;
    if (c > 0) {
      cellPx = c;
      board.style.setProperty('--cell-size', c.toFixed(1) + 'px');
    }
  }

  /* ================= 方块渲染 ================= */
  function placeNode(node, x, y) {
    node.style.setProperty('--x', x);
    node.style.setProperty('--y', y);
  }
  function makeTile(id, v) {
    var el = document.createElement('div');
    el.className = 'tile';
    el.dataset.v = v;
    el.dataset.len = String(v).length;
    var inner = document.createElement('div');
    inner.className = 'v';
    inner.textContent = v;
    el.appendChild(inner);
    return el;
  }
  function renderTiles(animate, moveInfo) {
    var st = G.state;
    var live = new Set();
    for (var y = 0; y < st.size; y++) {
      for (var x = 0; x < st.size; x++) {
        var t = st.board[y][x];
        if (!t) continue;
        live.add(t.id);
        var node = nodes.get(t.id);
        var fresh = false;
        if (!node) {
          node = makeTile(t.id, t.v);
          nodes.set(t.id, node);
          tilesBox.appendChild(node);
          placeNode(node, x, y);
          fresh = !prevIds.has(t.id);
        } else {
          var old = node.dataset.v;
          if (Number(old) !== t.v) {
            node.dataset.v = t.v;
            node.dataset.len = String(t.v).length;
            node.firstChild.textContent = t.v;
            node.classList.add('pop');
            setTimeout(function (n) { return function () { n.classList.remove('pop'); }; }(node), 220);
          }
          node.dataset.v = t.v;
          node.dataset.len = String(t.v).length;
          placeNode(node, x, y);
        }
        if (animate && fresh) {
          node.classList.add('spawn');
          setTimeout(function (n) { return function () { n.classList.remove('spawn'); }; }(node), 220);
        }
      }
    }
    // 移除消失的
    nodes.forEach(function (node, id) {
      if (!live.has(id)) {
        node.remove();
        nodes.delete(id);
      }
    });
    // 合并的残影
    if (animate && moveInfo && moveInfo.ghosts && moveInfo.ghosts.length) {
      moveInfo.ghosts.forEach(function (g) {
        var gh = makeTile(g.id, g.v);
        gh.classList.add('ghost');
        placeNode(gh, g.from[0], g.from[1]);
        tilesBox.appendChild(gh);
        var to = g.to;
        requestAnimationFrame(function () {
          requestAnimationFrame(function () { placeNode(gh, to[0], to[1]); });
        });
        setTimeout(function () { gh.remove(); }, 240);
      });
    }
    prevIds = live;
  }

  /* ================= HUD ================= */
  function syncChrome() {
    var st = G.state;
    $$('#sizeTabs [data-size]').forEach(function (b) {
      b.setAttribute('aria-selected', Number(b.dataset.size) === st.size ? 'true' : 'false');
    });
    var sound = $('#sound');
    if (sound) sound.checked = !!G.prefs.sound;
    var chip = $('#modeChip');
    if (chip) {
      chip.hidden = st.mode !== 'daily';
      chip.textContent = st.mode === 'daily' ? '每日' : '';
    }
    var undoBtn = $('#undo');
    if (undoBtn) {
      undoBtn.disabled = !G.canUndo();
      var left = G.undoLeft();
      var cnt = $('#undoCount');
      if (cnt) cnt.textContent = (left === Infinity) ? '∞' : String(left);
    }
  }

  function renderHUD() {
    var st = G.state;
    $('#moves').textContent = st.moves;
    $('#score').textContent = st.score;
    $('#maxTile').textContent = G.maxTile() || 0;
    $('#best').textContent = Math.max(G.bestFor(), st.score);
    $('#modeLabel').textContent = st.mode === 'daily' ? '每日挑战' : (st.mode === 'free' ? '自由模式' : '经典模式');
    $('#targetLabel').textContent = st.target;
    var combo = $('#comboChip');
    if (st.startedWith && st.startedWith.combo) {
      combo.hidden = false;
      $('#comboVal').textContent = (st.mult || 1).toFixed(1);
      combo.style.opacity = st.mult > 1 ? 1 : .55;
    } else combo.hidden = true;
    syncChrome();
  }

  function renderClock() {
    $('#clock').textContent = fmtTime(G.elapsedSec());
  }

  function showGain(v) {
    try {
      var g = document.createElement('div');
      g.className = 'gain';
      g.textContent = '+' + v;
      $('#gainBox').appendChild(g);
      setTimeout(function () { g.remove(); }, 760);
    } catch (e) { }
  }

  /* ================= 弹层 ================= */
  var ovAction = null, ovSecondAction = null;
  function showOverlay(o) {
    $('#ovTitle').textContent = o.title;
    $('#ovText').textContent = o.text;
    var p = $('#ovPrimary'), s = $('#ovSecond');
    p.textContent = o.primary;
    ovAction = o.onPrimary;
    if (o.secondary) {
      s.hidden = false;
      s.textContent = o.secondary;
      ovSecondAction = o.onSecondary;
    } else {
      s.hidden = true;
      ovSecondAction = null;
    }
    overlay.hidden = false;
    overlay.classList.add('open');
    var card = overlay.querySelector('.ov-card');
    card.setAttribute('tabindex', '-1');
    card.focus({ preventScroll: true });
    G.pauseClock();
  }
  function closeOverlay() {
    overlay.classList.remove('open');
    overlay.hidden = true;
    G.resumeClock();
  }

  function gameOverDialog() {
    var st = G.state;
    showOverlay({
      title: '没有可合并的方块了',
      text: '得分 ' + st.score + ' · 步数 ' + st.moves + ' · 最大 ' + G.maxTile(),
      primary: '新游戏',
      onPrimary: function () { closeOverlay(); newGame(); },
      secondary: G.canUndo() ? '撤销一步' : null,
      onSecondary: function () { if (G.undo()) { closeOverlay(); renderAll(); } }
    });
  }
  function winDialog() {
    var st = G.state;
    showOverlay({
      title: '达成 ' + st.target,
      text: '继续拼更大的数字，或者开一局新的。',
      primary: '继续挑战',
      onPrimary: function () { closeOverlay(); },
      secondary: '新游戏',
      onSecondary: function () { closeOverlay(); newGame(); }
    });
  }

  /* ================= 面板开关 ================= */
  var sheets = ['#sheetStats', '#sheetDaily', '#sheetAI', '#sheetSettings', '#sheetHelp'];
  function openSheet(sel) {
    closeAllSheets();
    var el = $(sel);
    if (!el) return;
    el.hidden = false;
    var card = el.querySelector('.sheet-card');
    if (card) { card.setAttribute('tabindex', '-1'); card.focus({ preventScroll: true }); }
    G.pauseClock();
    if (sel === '#sheetStats') { renderStats(); setTimeout(drawChart, 60); }
    if (sel === '#sheetDaily') renderDaily();
    if (sel === '#sheetSettings') renderSettings();
  }
  function closeAllSheets() {
    sheets.forEach(function (s) { var e = $(s); if (e) e.hidden = true; });
    if (!overlay.hidden) return;
    G.resumeClock();
  }

  /* ================= 统计 ================= */
  function renderStats() {
    var st = G.state;
    $('#statNow').innerHTML =
      '<div><span>步数</span><b>' + st.moves + '</b></div>' +
      '<div><span>最大块</span><b>' + (G.maxTile() || 0) + '</b></div>' +
      '<div><span>用时</span><b>' + fmtTime(G.elapsedSec()) + '</b></div>' +
      '<div><span>分数</span><b>' + st.score + '</b></div>';

    var list = G.history.slice(0, 12);
    if (!list.length) {
      $('#historyList').innerHTML = '<p class="sheet-note">还没有打完的局。填满或到目标后会记在这里。</p>';
    } else {
      $('#historyList').innerHTML = list.map(function (h) {
        var mode = h.mode === 'daily' ? '每日' : '经典';
        var d = new Date(h.at);
        var date = (d.getMonth() + 1) + '/' + d.getDate() + ' ' + ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2);
        return '<div class="hist-row"><span>' + mode + ' · ' + h.size + '×' + h.size + ' <em>' + date + '</em></span>' +
          '<b>' + h.score + '</b><em>' + h.max + ' · ' + h.moves + '步</em></div>';
      }).join('');
    }
  }

  function drawChart() {
    var cv = $('#chart');
    if (!cv) return;
    var box = cv.parentElement.getBoundingClientRect();
    var dpr = Math.min(window.devicePixelRatio || 1, 3);
    cv.width = Math.max(1, Math.round(box.width * dpr));
    cv.height = Math.max(1, Math.round(box.height * dpr));
    var ctx = cv.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    var w = box.width, h = box.height;
    ctx.clearRect(0, 0, w, h);
    var pts = G.state.curve || [];
    $('#chartEmpty').hidden = pts.length > 1;
    if (pts.length < 2) return;

    var padL = 10, padR = 10, padT = 12, padB = 14;
    var maxM = pts[pts.length - 1].m || 1;
    var maxS = 1;
    for (var i = 0; i < pts.length; i++) if (pts[i].s > maxS) maxS = pts[i].s;

    var X = function (m) { return padL + (w - padL - padR) * (m / maxM); };
    var Y = function (s) { return h - padB - (h - padT - padB) * (s / maxS); };

    // 网格
    ctx.strokeStyle = 'rgba(120,132,165,.18)';
    ctx.lineWidth = 1;
    for (var k = 0; k <= 3; k++) {
      var yy = padT + (h - padT - padB) * k / 3;
      ctx.beginPath(); ctx.moveTo(padL, yy); ctx.lineTo(w - padR, yy); ctx.stroke();
    }
    // 面积
    var grad = ctx.createLinearGradient(0, padT, 0, h - padB);
    var brand = getComputedStyle(document.body).getPropertyValue('--brand').trim() || '#0A84FF';
    grad.addColorStop(0, hexA(brand, .34));
    grad.addColorStop(1, hexA(brand, .02));
    ctx.beginPath();
    ctx.moveTo(X(pts[0].m), Y(pts[0].s));
    for (i = 1; i < pts.length; i++) ctx.lineTo(X(pts[i].m), Y(pts[i].s));
    ctx.lineTo(X(maxM), h - padB);
    ctx.lineTo(X(pts[0].m), h - padB);
    ctx.closePath();
    ctx.fillStyle = grad;
    ctx.fill();
    // 折线
    ctx.beginPath();
    ctx.moveTo(X(pts[0].m), Y(pts[0].s));
    for (i = 1; i < pts.length; i++) ctx.lineTo(X(pts[i].m), Y(pts[i].s));
    ctx.strokeStyle = brand;
    ctx.lineWidth = 2;
    ctx.lineJoin = 'round';
    ctx.stroke();
    // 终点
    var last = pts[pts.length - 1];
    ctx.beginPath();
    ctx.arc(X(last.m), Y(last.s), 3.2, 0, Math.PI * 2);
    ctx.fillStyle = brand;
    ctx.fill();
  }
  function hexA(hex, a) {
    hex = (hex || '#0A84FF').replace('#', '');
    if (hex.length === 3) hex = hex[0] + hex[0] + hex[1] + hex[1] + hex[2] + hex[2];
    var r = parseInt(hex.slice(0, 2), 16), g = parseInt(hex.slice(2, 4), 16), b = parseInt(hex.slice(4, 6), 16);
    if (isNaN(r)) return 'rgba(10,132,255,' + a + ')';
    return 'rgba(' + r + ',' + g + ',' + b + ',' + a + ')';
  }

  /* ================= 每日 ================= */
  function renderDaily() {
    var key = G.dayKey();
    var d = G.daily[key] || { best: 0, plays: 0 };
    var parts = key.split('-');
    $('#dailyCard').innerHTML =
      '<div class="day">' + parts[0] + ' 年 ' + Number(parts[1]) + ' 月 ' + Number(parts[2]) + ' 日 · 4×4 · 目标 2048</div>' +
      '<div class="big">' + (d.best || '—') + '</div>' +
      '<div class="row"><span>今日最高</span><span>已玩 ' + (d.plays || 0) + ' 次</span><span>最大 ' + (d.max || '—') + '</span></div>' +
      '<div class="seed">种子 ' + G.hashStr(key).toString(16).toUpperCase() + '</div>';
    var btn = $('[data-act="daily-start"]');
    if (btn) btn.textContent = (d.plays ? '重开今日挑战' : '开始今日挑战');
  }

  /* ================= 设置 ================= */
  function renderSettings() {
    var p = G.prefs;
    $$('#themeTabs [data-theme-set]').forEach(function (b) {
      b.setAttribute('aria-selected', b.dataset.themeSet === document.body.dataset.theme ? 'true' : 'false');
    });
    $('#glassRange').value = p.glass;
    $('#glassVal').textContent = p.glass + '%';
    $('#glassRow').hidden = document.body.dataset.theme !== 'glass';
    var preset = [512, 1024, 2048, 4096, 8192];
    var tgt = G.state.target;
    $$('#targetChips [data-target]').forEach(function (b) {
      var v = b.dataset.target;
      b.classList.toggle('on', v === 'custom' ? preset.indexOf(tgt) < 0 : Number(v) === tgt);
    });
    $$('#undoChips [data-undo]').forEach(function (b) {
      b.classList.toggle('on', Number(b.dataset.undo) === p.undoLimit);
    });
    $('#comboSwitch').checked = !!p.combo;
    $('#soundSwitch').checked = !!p.sound;
    $('#hapticSwitch').checked = !!p.haptic;
    $('#hzVal').textContent = (window.Android && Android.refreshRate) ? (Android.refreshRate().toFixed(1) + ' Hz') : '—';
    $('#gpuVal').textContent = (window.Android ? 'Android WebView' : '浏览器');
  }

  function setGlass(v) {
    var pct = Math.max(0, Math.min(100, Math.round(v)));
    var g = 0.2 + (pct / 100) * 0.8;   // 0.20 很薄 → 1.00 很厚
    document.body.style.setProperty('--glass', g.toFixed(2));
    $('#glassVal').textContent = pct + '%';
    G.setPrefs({ glass: pct });
    // 青音组件同步：浓度越高，磨砂越强
    if (window.QyinGlass && document.body.dataset.theme === 'glass') {
      try {
        QyinGlass.configure({
          reflection: 'soft', appearance: 'persistent', quality: 'light', theme: 'light',
          frost: +(0.15 + (pct / 100) * 0.85).toFixed(2),
          thickness: 1.09, opacity: 1, elasticity: 1, follow: 1, release: 1
        });
        QyinGlass.refresh();
      } catch (e) { }
    }
  }


  /* ================= 动作 ================= */
  function doMove(dir) {
    if (aiOn) return;
    if (!G.state.over) {
      var res = G.move(dir);
      if (res.moved) {
        if (res.merges) { beep(360 + Math.min(res.merges, 4) * 80, 0.09, 'triangle', 0.05); vibrate(7); }
        else beep(300, 0.05, 'sine', 0.03);
        if (res.gained) showGain(res.gained);
        renderTiles(true, { ghosts: G.state.ghosts });
        renderHUD();
        renderClock();
        return res;
      } else {
        board.classList.add('nudge');
        setTimeout(function () { board.classList.remove('nudge'); }, 200);
        beep(180, 0.04, 'sine', 0.02);
      }
    }
    return null;
  }

  function newGame(silent) {
    stopAI();
    closeOverlay();
    var st = G.state;
    var mode = st.mode === 'daily' ? 'classic' : st.mode;
    G.start({ size: st.size, target: st.target, mode: mode === 'free' ? 'classic' : mode });
    rebuild();
    if (!silent) toast('新的一局');
  }

  function switchSize(size) {
    var st = G.state;
    if (st.size === size) return;
    if (st.moves > 0) {
      askConfirm('切换棋盘会开一局新的，继续吗？').then(function (ok) {
        if (!ok) { syncChrome(); return; }
        doSwitchSize(size);
      });
      return;
    }
    doSwitchSize(size);
  }

  function doSwitchSize(size) {
    var st = G.state;
    stopAI();
    G.start({ size: size, target: st.target, mode: 'classic' });
    rebuild();
    toast(size + '×' + size + ' 开局');
  }

  function rebuild() {
    buildGrid();
    nodes.forEach(function (n) { n.remove(); });
    nodes.clear();
    prevIds = new Set();
    tilesBox.innerHTML = '';
    setCell();
    renderTiles(false);
    renderHUD();
    renderClock();
    closeOverlay();
  }

  function renderAll() {
    renderTiles(false);
    renderHUD();
    renderClock();
  }

  /* ================= AI ================= */
  function startAI() {
    if (!G.state || G.state.over) newGame(true);
    aiOn = true;
    $('#aiBanner').hidden = false;
    $('#aiStat').textContent = '运行中…';
    closeAllSheets();
    aiTick();
  }
  function stopAI() {
    aiOn = false;
    clearTimeout(aiTimer);
    $('#aiBanner').hidden = true;
    if ($('#aiStat')) $('#aiStat').textContent = '已停止';
  }
  function aiTick() {
    if (!aiOn) return;
    var st = G.state;
    if (!st || st.over) { stopAI(); return; }
    var t0 = performance.now();
    var res = AI.search(G.grid(), 48, 4);
    var dt = performance.now() - t0;
    if (res && res.dir) {
      $('#aiDepth').textContent = res.depth || '–';
      if ($('#aiStat')) $('#aiStat').textContent = '最近一步 ' + Math.round(dt) + 'ms · 前瞻 ' + res.depth + ' 层';
      var r = G.move(res.dir);
      if (r.moved) {
        renderTiles(true, { ghosts: G.state.ghosts });
        renderHUD();
      } else { stopAI(); return; }
    } else { stopAI(); return; }
    if (st.over) { stopAI(); return; }
    aiTimer = setTimeout(aiTick, Math.max(40, G.prefs.aiSpeed));
  }

  /* ================= 输入 ================= */
  var KEYMAP = {
    arrowleft: 'left', arrowright: 'right', arrowup: 'up', arrowdown: 'down',
    a: 'left', d: 'right', w: 'up', s: 'down'
  };
  document.addEventListener('keydown', function (e) {
    if (e.target && /input|textarea/i.test(e.target.tagName)) return;
    if (e.key === 'Escape') {
      if (sheets.some(function (s) { return $(s) && !$(s).hidden; })) { closeAllSheets(); e.preventDefault(); return; }
      if (!overlay.hidden) { closeOverlay(); e.preventDefault(); return; }
      if (aiOn) { stopAI(); return; }
    }
    var dir = KEYMAP[(e.key || '').toLowerCase()];
    if (!dir) return;
    if (sheets.some(function (s) { return $(s) && !$(s).hidden; })) return;
    e.preventDefault();
    doMove(dir);
  }, false);

  (function bindSwipe() {
    var sx = 0, sy = 0, active = false, id = null;
    board.addEventListener('pointerdown', function (e) {
      if (e.button !== undefined && e.button !== 0) return;
      if (e.target && e.target.closest && e.target.closest('.overlay, .ov-card, button')) return;
      active = true; id = e.pointerId; sx = e.clientX; sy = e.clientY;
    });
    board.addEventListener('pointerup', function (e) {
      if (!active || e.pointerId !== id) return;
      active = false;
      var dx = e.clientX - sx, dy = e.clientY - sy;
      var ax = Math.abs(dx), ay = Math.abs(dy);
      if (Math.max(ax, ay) < 22) return;
      if (aiOn) return;
      doMove(ax > ay ? (dx > 0 ? 'right' : 'left') : (dy > 0 ? 'down' : 'up'));
    });
    board.addEventListener('pointercancel', function () { active = false; });
  })();

  document.addEventListener('click', function (e) {
    var t = e.target.closest ? e.target.closest('[data-act],[data-size],[data-theme-set],[data-target],[data-undo]') : null;
    if (!t) return;
    var act = t.dataset.act;
    if (act === 'undo') {
      if (aiOn) { toast('AI 演示中，先停止'); return; }
      if (!G.canUndo()) { toast('没有可撤销的步骤'); return; }
      if (G.undo()) { renderAll(); beep(420, 0.06, 'sine', 0.03); vibrate(5); }
      return;
    }
    if (act === 'new') { newGame(); return; }
    if (act === 'close') { closeAllSheets(); return; }
    if (act === 'stats') { openSheet('#sheetStats'); return; }
    if (act === 'daily') { openSheet('#sheetDaily'); return; }
    if (act === 'ai') { openSheet('#sheetAI'); return; }
    if (act === 'settings') { openSheet('#sheetSettings'); return; }
    if (act === 'ai-start') { startAI(); return; }
    if (act === 'ai-stop') { stopAI(); return; }
    if (act === 'daily-start') {
      stopAI();
      G.start({ size: 4, target: 2048, mode: 'daily', seed: G.hashStr(G.dayKey()) });
      rebuild();
      closeAllSheets();
      toast('每日挑战开始');
      return;
    }
    if (act === 'reset') {
      askConfirm('清空所有数据（最高分、历史、设置）？').then(function (ok) {
        if (!ok) return;
        G.resetAll();
        applyTheme('hos', { silent: true });
        rebuild();
        renderSettings();
        toast('已清空');
      });
      return;
    }
    if (t.dataset.size) { switchSize(Number(t.dataset.size)); return; }
    if (t.dataset.themeSet) {
      applyTheme(t.dataset.themeSet);
      renderSettings();
      return;
    }
    if (t.dataset.target) {
      if (t.dataset.target === 'custom') {
        askInput('输入目标值（256 ~ 65536）', String(G.state.target)).then(function (v) {
          if (v === null) return;
          var n = parseInt(v, 10);
          if (!n || n < 256 || n > 65536) { toast('目标值要在 256 ~ 65536 之间'); return; }
          G.setPrefs({ target: n });
          G.start({ size: G.state.size, target: n, mode: 'classic' });
          rebuild(); renderSettings();
        });
        return;
      }
      var tv = Number(t.dataset.target);
      G.setPrefs({ target: tv });
      G.start({ size: G.state.size, target: tv, mode: 'classic' });
      rebuild(); renderSettings();
      return;
    }
    if (t.dataset.undo != null) {
      G.setPrefs({ undoLimit: Number(t.dataset.undo) });
      renderSettings(); syncChrome();
      return;
    }
  });

  document.addEventListener('change', function (e) {
    var t = e.target;
    if (t.id === 'sound') { G.setPrefs({ sound: t.checked }); if (t.checked) beep(520, .08, 'sine', .05); return; }
    if (t.id === 'comboSwitch') { G.setPrefs({ combo: t.checked }); toast(t.checked ? '倍率模式已开，新局生效' : '倍率模式已关'); return; }
    if (t.id === 'soundSwitch') { G.setPrefs({ sound: t.checked }); return; }
    if (t.id === 'hapticSwitch') { G.setPrefs({ haptic: t.checked }); if (t.checked) vibrate(12); return; }
  });

  document.addEventListener('input', function (e) {
    var t = e.target;
    if (t.id === 'glassRange') { setGlass(Number(t.value)); return; }
    if (t.id === 'aiSpeed') {
      G.setPrefs({ aiSpeed: Number(t.value) });
      $('#aiSpeedVal').textContent = t.value + 'ms';
      return;
    }
  });

  overlay.addEventListener('click', function (e) {
    if (e.target === overlay) closeOverlay();
  });
  $('#ovPrimary').addEventListener('click', function () { if (ovAction) ovAction(); });
  $('#ovSecond').addEventListener('click', function () { if (ovSecondAction) ovSecondAction(); });

  /* ================= 事件 ================= */
  G.on('move', function (e) {
    if (e.won) setTimeout(winDialog, 240);
  });
  G.on('over', function () {
    var st = G.state;
    setTimeout(function () { if (!overlay.hidden) return; gameOverDialog(); }, 260);
    if (st.mode === 'daily') {
      var d = G.daily[st.dailyKey];
      setTimeout(function () { toast('今日成绩 ' + st.score + (d && d.best === st.score ? ' · 新纪录' : '')); }, 500);
    }
    renderHUD();
  });
  G.on('prefs', function () { syncChrome(); });

  /* ================= 启动 ================= */
  bindAsk();
  G.load();
  document.body.dataset.theme = G.prefs.theme || 'hos';
  setGlass(G.prefs.glass);
  applyTheme(G.prefs.theme || 'hos', { silent: true });
  buildGrid();
  setCell();
  renderTiles(false);
  renderHUD();
  renderClock();
  G.resumeClock();
  if (G.state.over) {
    G.state.over = false;
    G.finishIfNeeded();
  }
  clockTimer = setInterval(function () {
    renderClock();
    if (G.state && !G.state.over && !aiOn) G.save();
  }, 1000);

  window.addEventListener('resize', function () { setCell(); });
  window.addEventListener('orientationchange', function () { setTimeout(setCell, 120); });

  document.addEventListener('visibilitychange', function () {
    if (document.hidden) { G.pauseClock(); G.save(); }
    else { G.resumeClock(); renderClock(); }
  });

  window.__onBack = function () {
    if (!$('#ask').hidden) { closeAsk(null); return true; }
    if (sheets.some(function (s) { return $(s) && !$(s).hidden; })) { closeAllSheets(); return true; }
    if (!overlay.hidden) { closeOverlay(); return true; }
    if (aiOn) { stopAI(); return true; }
    return false;
  };

  // 调试口
  window.__app = {
    newGame: newGame, rebuild: rebuild, openSheet: openSheet,
    ai: function (on) { on ? startAI() : stopAI(); },
    theme: applyTheme
  };
})();