package com.doubao.g2048;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 2048 内核（纯 Java，不依赖 Android，可在 JVM 上直接单测）。
 * 负责：棋盘、移动合并、生成新块、撤销栈、连击倍率、分数曲线、每日种子。
 */
public class Engine {

    public static final int MODE_CLASSIC = 0;
    public static final int MODE_DAILY = 1;

    /** 棋盘，0 表示空，其余为 2 的幂 */
    public int[][] grid;
    public int size = 4;
    public int target = 2048;
    public int score = 0;
    public int best = 0;
    public int moves = 0;
    public boolean over = false;
    public boolean won = false;
    public int mode = MODE_CLASSIC;

    public int undoLimit = 3;
    public boolean comboOn = false;

    /** 分数曲线：每步 {moves, score} */
    public final List<int[]> curve = new ArrayList<>();

    /** 上一次移动的位移动画数据：{fromX, fromY, toX, toY, value, merged} */
    public final List<int[]> transitions = new ArrayList<>();

    public long startedAt = 0;      // System.currentTimeMillis
    public long elapsedMs = 0;      // 累计耗时
    public boolean running = false;

    /** 最近一次生成新块的坐标（-1 表示没有） */
    public int spawnX = -1, spawnY = -1;

    private final ArrayList<int[][]> undoGrid = new ArrayList<>();
    private final ArrayList<int[]> undoMeta = new ArrayList<>(); // {score, moves, combo}
    private int combo = 0;
    private double lastMultiplier = 1.0;
    private Random rnd = new Random();
    private String dailyKey = "";

    public double multiplier() {
        return lastMultiplier;
    }

    public int comboCount() {
        return combo;
    }

    public String dailyKey() {
        return dailyKey;
    }

    // ---------------- 生命周期 ----------------

    public void newGame(int size, int target, int mode) {
        this.size = Math.max(3, Math.min(6, size));
        this.target = Math.max(64, target);
        this.mode = mode;
        this.grid = new int[this.size][this.size];
        this.score = 0;
        this.moves = 0;
        this.over = false;
        this.won = false;
        this.combo = 0;
        this.lastMultiplier = 1.0;
        this.curve.clear();
        this.undoGrid.clear();
        this.undoMeta.clear();
        this.elapsedMs = 0;
        this.rnd = new Random();
        this.dailyKey = "";
        addRandom();
        addRandom();
        curve.add(new int[]{0, 0});
        resumeClock();
    }

    public void newDaily(int size, int target, String key) {
        newGame(size, target, MODE_DAILY);
        this.dailyKey = key;
        this.rnd = new Random(hash(key));
        this.grid = new int[this.size][this.size];
        this.score = 0;
        this.moves = 0;
        this.curve.clear();
        this.curve.add(new int[]{0, 0});
        addRandom();
        addRandom();
        this.undoLimit = 0;
    }

    public static long hash(String s) {
        long h = 1125899906842597L;
        for (int i = 0; i < s.length(); i++) h = 31 * h + s.charAt(i);
        return h;
    }

    public void pauseClock() {
        if (running) {
            elapsedMs += System.currentTimeMillis() - startedAt;
            running = false;
        }
    }

    public void resumeClock() {
        if (!running) {
            startedAt = System.currentTimeMillis();
            running = true;
        }
    }

    public long clockMs() {
        return elapsedMs + (running ? System.currentTimeMillis() - startedAt : 0);
    }

    public String clockText() {
        long s = clockMs() / 1000;
        return String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    // ---------------- 核心移动 ----------------

    /**
     * @return 本次移动的结果：{moved(0/1), gained, merges}
     */
    public int[] move(int dir) { // 0 左 1 上 2 右 3 下
        if (over) return new int[]{0, 0, 0};
        int[][] before = copy(grid);
        int[] gained = new int[]{0, 0};
        int merges = 0;
        transitions.clear();

        for (int i = 0; i < size; i++) {
            int[] line = readLine(dir, i);
            int[] res = slide(line, gained, dir, i);
            merges += gained[1];
            writeLine(dir, i, res);
        }

        boolean moved = !same(before, grid);
        if (!moved) {
            combo = 0;
            lastMultiplier = 1.0;
            return new int[]{0, 0, 0};
        }

        pushUndo(before);
        moves++;

        if (merges > 0 && comboOn) {
            combo++;
            lastMultiplier = Math.min(1.0 + 0.2 * combo, 2.0);
        } else if (merges > 0) {
            lastMultiplier = 1.0;
        } else {
            combo = 0;
            lastMultiplier = 1.0;
        }

        int add = (int) Math.round(gained[0] * lastMultiplier);
        score += add;
        if (score > best) best = score;

        addRandom();
        curve.add(new int[]{moves, score});

        if (!won && maxTile() >= target) won = true;
        if (!canMove()) over = true; // 注意：此处 over 只表示无路可走

        return new int[]{1, add, merges};
    }

    private int[] readLine(int dir, int i) {
        int[] line = new int[size];
        for (int j = 0; j < size; j++) {
            switch (dir) {
                case 0: line[j] = grid[i][j]; break;              // 左：行从左读
                case 2: line[j] = grid[i][size - 1 - j]; break;   // 右
                case 1: line[j] = grid[j][i]; break;              // 上：列从上读
                default: line[j] = grid[size - 1 - j][i]; break;  // 下
            }
        }
        return line;
    }

    private void writeLine(int dir, int i, int[] line) {
        for (int j = 0; j < size; j++) {
            switch (dir) {
                case 0: grid[i][j] = line[j]; break;
                case 2: grid[i][size - 1 - j] = line[j]; break;
                case 1: grid[j][i] = line[j]; break;
                default: grid[size - 1 - j][i] = line[j]; break;
            }
        }
    }

    /** 返回新行；得分累加到 out[0]，合并次数写入 out[1] */
    private int[] slide(int[] line, int[] out, int dir, int lineIndex) {
        int[] tmp = new int[size];
        int n = 0;
        for (int v : line) if (v != 0) tmp[n++] = v;
        // 记录非零块的原始下标，供位移动画使用
        int[] srcIdx = new int[n];
        int idx = 0;
        for (int j = 0; j < size; j++) if (line[j] != 0) srcIdx[idx++] = j;

        int[] res = new int[size];
        int merges = 0;
        int k = 0;
        int si = 0;
        for (int i = 0; i < n; i++) {
            if (i + 1 < n && tmp[i] == tmp[i + 1]) {
                int v = tmp[i] * 2;
                res[k] = v;
                out[0] += v;
                merges++;
                addTrans(dir, lineIndex, srcIdx[si], k, tmp[i], 0);
                addTrans(dir, lineIndex, srcIdx[si + 1], k, tmp[i], 1);
                si += 2;
                k++;
                i++;
            } else {
                res[k] = tmp[i];
                addTrans(dir, lineIndex, srcIdx[si], k, tmp[i], 0);
                si++;
                k++;
            }
        }
        out[1] = merges;
        return res;
    }

    /** 把「行内下标」换算成棋盘坐标，记录一条位移动画 */
    private void addTrans(int dir, int lineIndex, int fromJ, int toJ, int value, int merged) {
        int fx, fy, tx, ty;
        switch (dir) {
            case 0: fx = fromJ; fy = lineIndex; tx = toJ; ty = lineIndex; break;
            case 2: fx = size - 1 - fromJ; fy = lineIndex; tx = size - 1 - toJ; ty = lineIndex; break;
            case 1: fx = lineIndex; fy = fromJ; tx = lineIndex; ty = toJ; break;
            default: fx = lineIndex; fy = size - 1 - fromJ; tx = lineIndex; ty = size - 1 - toJ; break;
        }
        transitions.add(new int[]{fx, fy, tx, ty, value, merged});
    }

    public boolean canMove() {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                if (grid[y][x] == 0) return true;
                if (x + 1 < size && grid[y][x] == grid[y][x + 1]) return true;
                if (y + 1 < size && grid[y][x] == grid[y + 1][x]) return true;
            }
        return false;
    }

    public int maxTile() {
        int m = 0;
        for (int[] row : grid) for (int v : row) if (v > m) m = v;
        return m;
    }

    public int emptyCount() {
        int c = 0;
        for (int[] row : grid) for (int v : row) if (v == 0) c++;
        return c;
    }

    public void addRandom() {
        spawnX = -1;
        spawnY = -1;
        ArrayList<int[]> empty = new ArrayList<>();
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                if (grid[y][x] == 0) empty.add(new int[]{x, y});
        if (empty.isEmpty()) return;
        int[] p = empty.get(rnd.nextInt(empty.size()));
        grid[p[1]][p[0]] = rnd.nextInt(10) == 0 ? 4 : 2;
        spawnX = p[0];
        spawnY = p[1];
    }

    // ---------------- 撤销 ----------------

    public boolean canUndo() {
        if (mode == MODE_DAILY) return false;
        if (undoLimit == 0) return false;
        return !undoGrid.isEmpty();
    }

    private void pushUndo(int[][] snap) {
        if (undoLimit == 0 || mode == MODE_DAILY) return;
        undoGrid.add(snap);
        undoMeta.add(new int[]{score, moves, combo});
        int keep = undoLimit < 0 ? 64 : undoLimit;
        while (undoGrid.size() > keep) {
            undoGrid.remove(0);
            undoMeta.remove(0);
        }
    }

    public boolean undoUsed() {
        // 已用次数 = 上限 - 剩余（无限返回 -1）
        return false;
    }

    public boolean undo() {
        if (!canUndo()) return false;
        grid = undoGrid.remove(undoGrid.size() - 1);
        int[] meta = undoMeta.remove(undoMeta.size() - 1);
        score = meta[0];
        moves = meta[1];
        combo = meta[2];
        over = false;
        if (!curve.isEmpty()) curve.remove(curve.size() - 1);
        return true;
    }

    // ---------------- 工具 ----------------

    public static int[][] copy(int[][] src) {
        int[][] d = new int[src.length][];
        for (int i = 0; i < src.length; i++) d[i] = src[i].clone();
        return d;
    }

    private static boolean same(int[][] a, int[][] b) {
        for (int y = 0; y < a.length; y++)
            for (int x = 0; x < a.length; x++)
                if (a[y][x] != b[y][x]) return false;
        return true;
    }

    public void load(int[][] g, int score, int moves, int size, int target, int mode) {
        this.grid = g;
        this.score = score;
        this.moves = moves;
        this.size = size;
        this.target = target;
        this.mode = mode;
        this.over = false;
        this.won = maxTile() >= target;
        this.transitions.clear();
        this.undoGrid.clear();
        this.undoMeta.clear();
        this.curve.clear();
        this.curve.add(new int[]{0, 0});
        this.curve.add(new int[]{moves, score});
        if (mode == MODE_DAILY) this.undoLimit = 0;
        resumeClock();
    }
}