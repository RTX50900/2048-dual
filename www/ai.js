/* ============================================================
   2048 · AI（expectimax）
   纯函数：给定数值棋盘，返回建议方向
   ============================================================ */
(function (global) {
  'use strict';

  function slideLeft(row) {
    var vals = [], i;
    for (i = 0; i < row.length; i++) if (row[i]) vals.push(row[i]);
    var out = [], gained = 0, moved = false;
    for (i = 0; i < vals.length; i++) {
      if (i + 1 < vals.length && vals[i] === vals[i + 1]) {
        var m = vals[i] * 2;
        out.push(m); gained += m; i++; moved = true;
      } else out.push(vals[i]);
    }
    while (out.length < row.length) out.push(0);
    if (!moved) {
      for (i = 0; i < row.length; i++) if (row[i] !== out[i]) { moved = true; break; }
    }
    return { row: out, gained: gained, moved: moved };
  }
  function reverse(row) { return row.slice().reverse(); }
  function transpose(g) {
    var n = g.length, out = [], y, x;
    for (y = 0; y < n; y++) { out.push([]); for (x = 0; x < n; x++) out[y].push(g[x][y]); }
    return out;
  }
  function rotate(g, dir) {
    var t, i, n = g.length, out = [];
    if (dir === 'left') return g.map(function (r) { return r.slice(); });
    if (dir === 'right') return g.map(reverse);
    t = transpose(g);
    if (dir === 'up') return t;
    return t.map(reverse); // down
  }
  function unrotate(g, dir) {
    var i, n = g.length, out = [];
    if (dir === 'left') return g;
    if (dir === 'right') return g.map(reverse);
    if (dir === 'up') return transpose(g);
    return transpose(g.map(reverse));
  }

  function move(grid, dir) {
    var work = rotate(grid, dir), gained = 0, moved = false;
    var rows = work.map(function (row) {
      var r = slideLeft(row);
      gained += r.gained; if (r.moved) moved = true;
      return r.row;
    });
    return { grid: unrotate(rows, dir), gained: gained, moved: moved };
  }

  function empties(grid) {
    var out = [], n = grid.length, y, x;
    for (y = 0; y < n; y++) for (x = 0; x < n; x++) if (!grid[y][x]) out.push([x, y]);
    return out;
  }
  function log2(v) { return Math.log(v) / Math.LN2; }

  function evalBoard(grid) {
    var n = grid.length, empty = 0, smooth = 0, mono = 0, maxV = 0, pairs = 0;
    var x, y;
    for (y = 0; y < n; y++) {
      for (x = 0; x < n; x++) {
        var v = grid[y][x];
        if (!v) { empty++; continue; }
        if (v > maxV) maxV = v;
        if (x + 1 < n) {
          var r = grid[y][x + 1];
          if (r) { smooth -= Math.abs(log2(v) - log2(r)); if (r === v) pairs += 1; }
        }
        if (y + 1 < n) {
          var d = grid[y + 1][x];
          if (d) { smooth -= Math.abs(log2(v) - log2(d)); if (d === v) pairs += 1; }
        }
      }
    }
    // 单调性：四个方向各自计算，取较大者
    for (y = 0; y < n; y++) {
      var inc = 0, dec = 0;
      for (x = 1; x < n; x++) {
        var a = grid[y][x - 1], b = grid[y][x];
        if (a && b) { if (a > b) dec += log2(a) - log2(b); else inc += log2(b) - log2(a); }
      }
      mono += Math.max(inc, dec) * -1;
    }
    for (x = 0; x < n; x++) {
      var up = 0, down = 0;
      for (y = 1; y < n; y++) {
        var c = grid[y - 1][x], e = grid[y][x];
        if (c && e) { if (c > e) down += log2(c) - log2(e); else up += log2(e) - log2(c); }
      }
      mono += Math.max(up, down) * -1;
    }
    return empty * 3.0 + smooth * 0.12 + mono * 0.55 + pairs * 0.9 + log2(maxV || 1) * 0.4;
  }

  var DIRS = ['left', 'up', 'right', 'down'];

  function search(startGrid, budgetMs, maxDepth) {
    var deadline = Date.now() + (budgetMs || 45);
    var n = startGrid.length;
    var bestDir = null, bestVal = -Infinity, depthReached = 0;

    function over() { return Date.now() > deadline; }

    function chance(grid, depth) {
      if (depth <= 0 || over()) return evalBoard(grid);
      var free = empties(grid);
      if (!free.length) return evalBoard(grid);
      var list = free, i;
      if (free.length > 4) {
        list = [];
        var step = free.length / 4;
        for (i = 0; i < 4; i++) list.push(free[Math.floor(i * step)]);
      }
      var total = 0, wsum = 0;
      for (i = 0; i < list.length; i++) {
        var p = list[i], g2, g4;
        g2 = grid.map(function (r) { return r.slice(); }); g2[p[1]][p[0]] = 2;
        g4 = grid.map(function (r) { return r.slice(); }); g4[p[1]][p[0]] = 4;
        var w = 0.9 / list.length, w2 = 0.1 / list.length;
        total += (maxNode(g2, depth - 1) * w + maxNode(g4, depth - 1) * w2);
        wsum += w + w2;
      }
      return wsum ? total / wsum : evalBoard(grid);
    }

    function maxNode(grid, depth) {
      if (depth <= 0 || over()) return evalBoard(grid);
      var best = -Infinity, any = false;
      for (var i = 0; i < DIRS.length; i++) {
        var res = move(grid, DIRS[i]);
        if (!res.moved) continue;
        any = true;
        var v = chance(res.grid, depth - 1) + res.gained * 0.02;
        if (v > best) best = v;
      }
      return any ? best : evalBoard(grid);
    }

    for (var d = 2; d <= (maxDepth || 4); d++) {
      var localBest = -Infinity, localDir = null;
      for (var i = 0; i < DIRS.length; i++) {
        var res = move(startGrid, DIRS[i]);
        if (!res.moved) continue;
        var v = chance(res.grid, d - 1);
        if (v > localBest) { localBest = v; localDir = DIRS[i]; }
      }
      if (localDir) { bestDir = localDir; bestVal = localBest; depthReached = d; }
      if (over()) break;
    }
    return { dir: bestDir, value: bestVal, depth: depthReached };
  }

  global.AI = {
    search: search,
    move: move,
    evalBoard: evalBoard,
    slideLeft: slideLeft
  };
})(window);