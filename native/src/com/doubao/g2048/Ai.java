package com.doubao.g2048;

import java.util.ArrayList;
import java.util.Random;

/** expectimax 自动打：迭代加深 + 概率采样，返回 0 左 1 上 2 右 3 下 */
public class Ai {

    private static final double[] WEIGHT = {3.0, 0.12, 0.55, 0.9, 0.4};
    private static long deadline;
    private static final Random RND = new Random(2048);

    public static int best(int[][] grid, long budgetMs) {
        deadline = System.currentTimeMillis() + Math.max(16, budgetMs);
        int bestDir = -1;
        double bestVal = -1e18;
        // 简单迭代加深：2 → 3 → 4 层
        for (int depth = 2; depth <= 4; depth++) {
            int localDir = -1;
            double localVal = -1e18;
            for (int d = 0; d < 4; d++) {
                int[][] next = move(grid, d);
                if (next == null) continue;
                double v = 0.9 * chance(next, depth - 1);
                if (v > localVal) { localVal = v; localDir = d; }
                if (System.currentTimeMillis() > deadline) break;
            }
            if (localDir >= 0) { bestDir = localDir; bestVal = localVal; }
            if (System.currentTimeMillis() > deadline) break;
        }
        if (bestDir < 0) {
            for (int d = 0; d < 4; d++) if (move(grid, d) != null) return d;
            return 0;
        }
        return bestDir;
    }

    private static double chance(int[][] g, int depth) {
        if (depth <= 0 || System.currentTimeMillis() > deadline) return eval(g);
        ArrayList<int[]> empty = new ArrayList<>();
        for (int y = 0; y < g.length; y++)
            for (int x = 0; x < g.length; x++)
                if (g[y][x] == 0) empty.add(new int[]{x, y});
        if (empty.isEmpty()) return eval(g);

        // 空格多时抽样，控制分支
        int sample = Math.min(empty.size(), 4);
        double sum = 0;
        int count = 0;
        for (int i = 0; i < sample; i++) {
            int[] p = empty.get(sample == empty.size() ? i : RND.nextInt(empty.size()));
            int[][] a = copyWith(g, p[0], p[1], 2);
            int[][] b = copyWith(g, p[0], p[1], 4);
            sum += 0.9 * bestValue(a, depth) + 0.1 * bestValue(b, depth);
            count++;
            if (System.currentTimeMillis() > deadline) break;
        }
        return count == 0 ? eval(g) : sum / count;
    }

    private static double bestValue(int[][] g, int depth) {
        double best = -1e18;
        for (int d = 0; d < 4; d++) {
            int[][] next = move(g, d);
            if (next == null) continue;
            double v = chance(next, depth - 1);
            if (v > best) best = v;
        }
        return best == -1e18 ? eval(g) : best;
    }

    // ---------------- 棋盘操作 ----------------

    /** 返回移动后的新棋盘；无法移动返回 null */
    public static int[][] move(int[][] g, int dir) {
        int n = g.length;
        int[][] out = new int[n][n];
        for (int i = 0; i < n; i++) {
            int[] line = new int[n];
            for (int j = 0; j < n; j++) {
                switch (dir) {
                    case 0: line[j] = g[i][j]; break;
                    case 2: line[j] = g[i][n - 1 - j]; break;
                    case 1: line[j] = g[j][i]; break;
                    default: line[j] = g[n - 1 - j][i]; break;
                }
            }
            int[] res = slide(line);
            for (int j = 0; j < n; j++) {
                switch (dir) {
                    case 0: out[i][j] = res[j]; break;
                    case 2: out[i][n - 1 - j] = res[j]; break;
                    case 1: out[j][i] = res[j]; break;
                    default: out[n - 1 - j][i] = res[j]; break;
                }
            }
        }
        return same(g, out) ? null : out;
    }

    private static int[] slide(int[] line) {
        int n = line.length;
        int[] tmp = new int[n];
        int k = 0;
        for (int v : line) if (v != 0) tmp[k++] = v;
        int[] res = new int[n];
        int m = 0;
        for (int i = 0; i < k; i++) {
            if (i + 1 < k && tmp[i] == tmp[i + 1]) {
                res[m++] = tmp[i] * 2;
                i++;
            } else {
                res[m++] = tmp[i];
            }
        }
        return res;
    }

    private static boolean same(int[][] a, int[][] b) {
        for (int y = 0; y < a.length; y++)
            for (int x = 0; x < a.length; x++)
                if (a[y][x] != b[y][x]) return false;
        return true;
    }

    private static int[][] copyWith(int[][] g, int x, int y, int v) {
        int[][] d = new int[g.length][];
        for (int i = 0; i < g.length; i++) d[i] = g[i].clone();
        d[y][x] = v;
        return d;
    }

    // ---------------- 评估 ----------------

    public static double eval(int[][] g) {
        int n = g.length;
        int empty = 0, maxV = 0;
        double smooth = 0, mono = 0, adj = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int v = g[y][x];
                if (v == 0) { empty++; continue; }
                if (v > maxV) maxV = v;
                int lv = (int) (Math.log(v) / Math.log(2));
                if (x + 1 < n && g[y][x + 1] != 0) {
                    int rv = (int) (Math.log(g[y][x + 1]) / Math.log(2));
                    smooth -= Math.abs(lv - rv);
                    if (g[y][x + 1] == v) adj += 1;
                }
                if (y + 1 < n && g[y + 1][x] != 0) {
                    int dv = (int) (Math.log(g[y + 1][x]) / Math.log(2));
                    smooth -= Math.abs(lv - dv);
                    if (g[y + 1][x] == v) adj += 1;
                }
            }
        }
        // 单调性：四个方向的单调递减程度
        double bestMono = 0;
        for (int d = 0; d < 4; d++) {
            double total = 0;
            for (int i = 0; i < n; i++) {
                int prev = 0;
                for (int j = 0; j < n; j++) {
                    int v;
                    if (d == 0) v = g[i][j];
                    else if (d == 1) v = g[i][n - 1 - j];
                    else if (d == 2) v = g[j][i];
                    else v = g[n - 1 - j][i];
                    if (v == 0) continue;
                    int lv = (int) (Math.log(v) / Math.log(2));
                    if (prev != 0 && lv > prev) total -= (lv - prev);
                    prev = lv;
                }
            }
            if (total < bestMono) bestMono = total;
        }
        mono = bestMono;

        double maxLog = maxV > 0 ? Math.log(maxV) / Math.log(2) : 0;
        return WEIGHT[0] * empty + WEIGHT[1] * smooth + WEIGHT[2] * mono
                + WEIGHT[3] * adj + WEIGHT[4] * maxLog;
    }
}