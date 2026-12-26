/* ============================================================
   2048 · 内核
   棋盘模型 / 移动合并 / 撤销 / 计分 / 存档 / 每日挑战 / 曲线
   ============================================================ */
(function (global) {
  'use strict';

  var NS = 'g2048.app.';
  var now = function () { return Date.now(); };

  function mulberry32(a) {
    return function () {
      a |= 0; a = (a + 0x6D2B79F5) | 0;
      var t = Math.imul(a ^ (a >>> 15), 1 | a);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }
  function hashStr(str) {
    var h = 2166136261;
    for (var i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); }
    return h >>> 0;
  }
  function pad2(n) { return n < 10 ? '0' + n : '' + n; }
  function dayKey(d) {
    d = d || new Date();
    return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
  }

  var DIRS = { left: 1, right: 1, up: 1, down: 1 };

  var S = null;
  var prefs = {
    theme: 'hos', glass: 46, sound: true, haptic: true,
    undoLimit: 3, combo: false, aiSpeed: 220, size: 4, target: 2048
  };
  var bests = {}, history = [], daily = {};
  var listeners = {}, seq = 1;

  function on(evt, fn) { (listeners[evt] || (listeners[evt] = [])).push(fn); }
  function emit(evt, data) {
    var arr = listeners[evt];
    if (arr) for (var i = 0; i < arr.length; i++) { try { arr[i](data); } catch (e) { } }
  }

  function read(k, dflt) {
    try { var raw = localStorage.getItem(NS + k); return raw == null ? dflt : JSON.parse(raw); }
    catch (e) { return dflt; }
  }
  function write(k, v) {
    try { localStorage.setItem(NS + k, JSON.stringify(v)); } catch (e) { }
  }
  function savePrefs() { write('prefs', prefs); }
  function save() {
    if (!S) return;
    S.savedAt = now();
    write('state', S);
  }

  function emptyBoard(size) {
    var b = [];
    for (var y = 0; y < size; y++) b.push(new Array(size).fill(null));
    return b;
  }
  function fresh(size, target, mode, seed) {
    return {
      size: size || 4, target: target || 2048, mode: mode || 'classic',
      dailyKey: mode === 'daily' ? dayKey() : null,
      seed: seed == null ? null : seed,
      board: emptyBoard(size || 4), score: 0, moves: 0,
      elapsed: 0, startAt: 0, combo: 0, mult: 1,
      won: false, over: false, finished: false,
      curve: [], undo: [], undoUsed: 0, ghosts: [],
      startedWith: { undoLimit: prefs.undoLimit, combo: prefs.combo },
      savedAt: now(), playId: now() + '-' + (seq++)
    };
  }

  function rngFor(st) {
    if (st.mode === 'daily') {
      var seed = st.seed == null ? hashStr(st.dailyKey || dayKey()) : st.seed;
      return mulberry32((seed ^ 0x9E3779B9) + st.moves * 7919);
    }
    return Math.random;
  }
  function freeCells(st) {
    var out = [];
    for (var y = 0; y < st.size; y++) for (var x = 0; x < st.size; x++) if (!st.board[y][x]) out.push([x, y]);
    return out;
  }
  function addRandom(st) {
    var free = freeCells(st);
    if (!free.length) return;
    var r = rngFor(st);
    var pick = free[Math.floor(r() * free.length)];
    st.board[pick[1]][pick[0]] = { id: 't' + (seq++), v: r() < 0.9 ? 2 : 4 };
  }

  function start(opts) {
    opts = opts || {};
    var size = opts.size || prefs.size || 4;
    var target = opts.target || prefs.target || 2048;
    var mode = opts.mode || 'classic';
    var seed = opts.seed != null ? opts.seed : (mode === 'daily' ? hashStr(dayKey()) : null);
    S = fresh(size, target, mode, seed);
    if (mode === 'daily') S.startedWith = { undoLimit: 0, combo: false };
    addRandom(S); addRandom(S);
    S.startAt = now();
    save(); emit('start', S); emit('change', S);
    return S;
  }

  /* ---------------- 移动 ---------------- */
  function lineCells(size, dir, i) {
    var arr = [], k;
    if (dir === 'left') for (k = 0; k < size; k++) arr.push([k, i]);
    else if (dir === 'right') for (k = size - 1; k >= 0; k--) arr.push([k, i]);
    else if (dir === 'up') for (k = 0; k < size; k++) arr.push([i, k]);
    else for (k = size - 1; k >= 0; k--) arr.push([i, k]);
    return arr;
  }

  function maxTile(board) {
    var m = 0;
    for (var y = 0; y < board.length; y++) for (var x = 0; x < board.length; x++) if (board[y][x] && board[y][x].v > m) m = board[y][x].v;
    return m;
  }
  function canPlay(board, size) {
    for (var y = 0; y < size; y++) for (var x = 0; x < size; x++) {
      if (!board[y][x]) return true;
      var v = board[y][x].v;
      if (x + 1 < size && board[y][x + 1] && board[y][x + 1].v === v) return true;
      if (y + 1 < size && board[y + 1][x] && board[y + 1][x].v === v) return true;
    }
    return false;
  }

  function snapOf(st) {
    return {
      vals: st.board.map(function (row) { return row.map(function (t) { return t ? t.v : 0; }); }),
      score: st.score, moves: st.moves, combo: st.combo, mult: st.mult,
      curveLen: st.curve.length, won: st.won, undoUsed: st.undoUsed || 0
    };
  }
  function limitOf(st) {
    if (st.mode === 'daily') return 0;
    var w = st.startedWith || {};
    return w.undoLimit == null ? prefs.undoLimit : w.undoLimit;
  }
  function pushUndo(st) {
    var lim = limitOf(st);
    if (lim === 0) return;
    st.undo.push(snapOf(st));
    var cap = lim > 0 ? lim : 30;
    while (st.undo.length > cap) st.undo.shift();
  }

  function move(dir) {
    if (!S || S.over || !DIRS[dir]) return { moved: false };
    var size = S.size, moved = false, gained = 0, merges = 0, ghosts = [];

    // 先在副本上算出结果，确认有位移再落地
    var next = [], plan = [];
    for (var i = 0; i < size; i++) {
      var idx = lineCells(size, dir, i);
      var tiles = [];
      for (var t = 0; t < idx.length; t++) {
        var p = idx[t], cell = S.board[p[1]][p[0]];
        if (cell) tiles.push({ id: cell.id, v: cell.v, at: p });
      }
      var out = [], lastMerged = false;
      for (var j = 0; j < tiles.length; j++) {
        var cur = tiles[j];
        var prev = out.length ? out[out.length - 1] : null;
        if (prev && !lastMerged && prev.v === cur.v) {
          ghosts.push({ id: cur.id, v: cur.v, from: cur.at, to: idx[out.length - 1] });
          prev.v = prev.v * 2;
          prev.merged = true;
          prev.from2 = prev.from2 || [];
          prev.from2.push(cur.at);
          lastMerged = true;
          merges++;
          gained += prev.v;
        } else {
          out.push({ id: cur.id, v: cur.v, at: cur.at, from: cur.at, merged: false });
          lastMerged = false;
        }
      }
      for (var k = 0; k < out.length; k++) {
        var item = out[k], pos = idx[k];
        if (item.at[0] !== pos[0] || item.at[1] !== pos[1]) moved = true;
        if (item.merged) moved = true;
        plan.push({ pos: pos, v: item.v, merged: item.merged, id: item.id });
      }
      next.push(plan); plan = [];
    }
    // next 是逐行 push 的，需要按行归位
    if (!moved) { S.ghosts = []; return { moved: false }; }

    pushUndo(S);

    var board = emptyBoard(size);
    for (var row = 0; row < next.length; row++) {
      var items = next[row];
      for (var q = 0; q < items.length; q++) {
        var it = items[q];
        board[it.pos[1]][it.pos[0]] = { id: it.merged ? 't' + (seq++) : it.id, v: it.v };
      }
    }
    S.board = board;

    var mult = 1;
    if (S.startedWith && S.startedWith.combo) {
      S.combo = merges > 0 ? Math.min(S.combo + 1, 9) : 0;
      mult = Math.round((1 + 0.2 * Math.min(S.combo, 5)) * 10) / 10;
    } else { S.combo = 0; mult = 1; }
    S.mult = mult;
    var add = Math.round(gained * mult);
    S.score += add;
    S.moves++;
    S.ghosts = ghosts;
    S.curve.push({ m: S.moves, s: S.score });
    if (S.curve.length > 4000) S.curve.splice(0, 500);

    addRandom(S);

    if (maxTile(S.board) >= S.target) {
      if (!S.won) { S.won = true; emit('win', S); }
    }
    if (!canPlay(S.board, size)) { S.over = true; finish(); }

    save();
    emit('move', { dir: dir, gained: add, merges: merges, mult: mult, ghosts: ghosts, over: S.over, won: S.won });
    emit('change', S);
    return { moved: true, gained: add, merges: merges, mult: mult, over: S.over, won: S.won };
  }

  /* ---------------- 撤销 ---------------- */
  function canUndo() {
    if (!S || S.over || !S.undo.length) return false;
    var lim = limitOf(S);
    if (lim === 0) return false;
    if (lim > 0 && (S.undoUsed || 0) >= lim) return false;
    return true;
  }
  function undoLeft() {
    if (!S) return 0;
    var lim = limitOf(S);
    if (lim === -1) return Infinity;
    return Math.max(0, lim - (S.undoUsed || 0));
  }
  function undo() {
    if (!canUndo()) return false;
    var snap = S.undo.pop();
    S.board = snap.vals.map(function (row) {
      return row.map(function (v) { return v ? { id: 't' + (seq++), v: v } : null; });
    });
    S.score = snap.score; S.moves = snap.moves; S.combo = snap.combo; S.mult = snap.mult;
    S.curve = S.curve.slice(0, snap.curveLen);
    S.won = snap.won; S.over = false;
    S.undoUsed = (snap.undoUsed || 0) + 1;
    S.ghosts = [];
    save(); emit('change', S); emit('undo', S);
    return true;
  }

  /* ---------------- 收尾 ---------------- */
  function elapsedSec() {
    if (!S) return 0;
    var add = S.startAt ? (now() - S.startAt) / 1000 : 0;
    return Math.floor(S.elapsed + add);
  }
  function bestKey(st) { return st.mode + '-' + st.size + '-' + st.target; }
  function bestFor(st) { return bests[bestKey(st)] || 0; }

  function finish() {
    if (!S || S.finished) return;
    S.finished = true;
    var rec = {
      at: now(), date: dayKey(), mode: S.mode, size: S.size, target: S.target,
      score: S.score, max: maxTile(S.board), moves: S.moves, time: elapsedSec(),
      daily: S.dailyKey || null
    };
    if (S.moves > 0) {
      history.unshift(rec);
      if (history.length > 60) history.length = 60;
      write('history', history);
    }
    var key = bestKey(S);
    if (!bests[key] || S.score > bests[key]) { bests[key] = S.score; write('best', bests); }
    if (S.mode === 'daily' && S.dailyKey) {
      var d = daily[S.dailyKey] || { best: 0, plays: 0 };
      d.plays = (d.plays || 0) + 1;
      if (S.score > d.best) d.best = S.score;
      d.max = Math.max(d.max || 0, rec.max);
      daily[S.dailyKey] = d; write('daily', daily);
    }
    emit('over', rec);
  }

  function pauseClock() {
    if (!S || !S.startAt) return;
    S.elapsed = elapsedSec(); S.startAt = 0; save();
  }
  function resumeClock() {
    if (!S) return;
    S.startAt = now(); save();
  }

  /* ---------------- 载入 ---------------- */
  function loadAll() {
    var p = read('prefs', null);
    if (p) for (var k in p) if (p.hasOwnProperty(k)) prefs[k] = p[k];
    bests = read('best', {}) || {};
    history = read('history', []) || [];
    daily = read('daily', {}) || {};
    var st = read('state', null);
    if (st && st.board && st.size && st.board.length === st.size) {
      if (!st.curve) st.curve = [];
      if (!st.undo) st.undo = [];
      if (!st.startedWith) st.startedWith = { undoLimit: prefs.undoLimit, combo: prefs.combo };
      st.startAt = 0; st.elapsed = st.elapsed || 0;
      S = st;
    } else {
      S = fresh(prefs.size || 4, prefs.target || 2048, 'classic');
      addRandom(S); addRandom(S);
    }
    // 读档后重新计时
    S.startAt = now();
  }

  var Game = {
    get state() { return S; },
    get prefs() { return prefs; },
    get history() { return history; },
    get bests() { return bests; },
    get daily() { return daily; },
    on: on, emit: emit,
    start: start, move: move, undo: undo, canUndo: canUndo, undoLeft: undoLeft,
    limitOf: limitOf,
    elapsedSec: elapsedSec, pauseClock: pauseClock, resumeClock: resumeClock,
    save: save, load: loadAll,
    maxTile: function () { return S ? maxTile(S.board) : 0; },
    bestFor: function () { return S ? bestFor(S) : 0; },
    bestKey: bestKey,
    setPrefs: function (patch) {
      for (var k in patch) if (patch.hasOwnProperty(k)) prefs[k] = patch[k];
      savePrefs(); emit('prefs', prefs);
    },
    dayKey: dayKey, hashStr: hashStr,
    resetAll: function () {
      try {
        Object.keys(localStorage).forEach(function (k) { if (k.indexOf(NS) === 0) localStorage.removeItem(k); });
      } catch (e) { }
      prefs = { theme: 'hos', glass: 46, sound: true, haptic: true, undoLimit: 3, combo: false, aiSpeed: 220, size: 4, target: 2048 };
      bests = {}; history = []; daily = {};
      S = fresh(4, 2048, 'classic'); addRandom(S); addRandom(S);
      savePrefs(); save(); emit('change', S);
    },
    finishIfNeeded: function () {
      if (S && !canPlay(S.board, S.size) && !S.over) { S.over = true; finish(); }
    },
    grid: function (st) {
      st = st || S;
      return st.board.map(function (row) { return row.map(function (t) { return t ? t.v : 0; }); });
    }
  };

  global.Game = Game;
})(window);