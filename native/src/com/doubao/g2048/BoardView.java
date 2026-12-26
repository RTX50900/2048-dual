package com.doubao.g2048;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** 棋盘：格子、方块、滑动动画、手势 */
public class BoardView extends View {

    public interface Listener {
        void onMove(int dir);
    }

    private Engine engine;
    private Theme theme;
    private Listener listener;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float pad, gap, cell;
    private int n = 4;

    private List<int[]> moving = null;
    private int[][] animBoard = null;
    private long animStart = 0;
    private static final long ANIM_MS = 110;
    private long spawnAt = 0;
    private float spawnX = -1, spawnY = -1;

    // 加分飘字：画在棋盘内部，不越界压到头部卡片
    private int gain = 0;
    private long gainAt = 0;
    private static final long GAIN_MS = 650;

    private float downX, downY;
    private boolean tracking = false;

    public BoardView(Context c) {
        super(c);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
    }

    public void bind(Engine e, Theme t, Listener l) {
        this.engine = e;
        this.theme = t;
        this.listener = l;
        this.n = e.size;
        invalidate();
    }

    public void refresh() {
        if (engine != null) n = engine.size;
        moving = null;
        animBoard = null;
        invalidate();
    }

    /** 播放一次移动动画 */
    public void playMove(int[][] from, List<int[]> transitions, int[][] to, int spawnX0, int spawnY0) {
        this.moving = new ArrayList<>(transitions);
        this.animBoard = to;
        this.animStart = SystemClock.uptimeMillis();
        this.spawnX = spawnX0;
        this.spawnY = spawnY0;
        this.spawnAt = animStart + ANIM_MS - 30;
        invalidate();
    }

    /** 播一次「+分」飘字，坐标限定在棋盘内 */
    public void showGain(int v) {
        gain = v;
        gainAt = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, w);
    }

    private void computeMetrics() {
        n = engine == null ? 4 : engine.size;
        pad = Theme.dpf(12);
        gap = Theme.dpf(n >= 5 ? 8 : 10);
        float inner = getWidth() - pad * 2;
        cell = (inner - gap * (n - 1)) / n;
    }

    private float cx(int col) {
        return pad + col * (cell + gap);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        try {
            drawBoard(canvas);
        } catch (Throwable ignored) {
        }
    }

    private void drawBoard(Canvas canvas) {
        if (engine == null || theme == null) return;
        computeMetrics();

        // 棋盘底板
        float br = Theme.dpf(theme.radiusBoard());
        if (theme.isGlass()) {
            int base = theme.card();
            int top = Theme.withAlpha(Theme.mix(base | 0xFF000000, 0xFFFFFFFF, 0.12f),
                    Math.min(1f, theme.cardAlpha() + 0.06f));
            int bottom = Theme.withAlpha(base, Math.max(0.05f, theme.cardAlpha() - 0.05f));
            paint.setShader(new android.graphics.LinearGradient(0, 0, getWidth() * 0.6f, getHeight(),
                    new int[]{top, bottom}, null, android.graphics.Shader.TileMode.CLAMP));
        } else {
            paint.setShader(null);
        }
        paint.setColor(theme.card());
        rect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(rect, br, br, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Theme.dp(1));
        paint.setColor(theme.stroke());
        rect.inset(Theme.dp(0.5f), Theme.dp(0.5f));
        canvas.drawRoundRect(rect, br, br, paint);
        paint.setStyle(Paint.Style.FILL);
        rect.set(0, 0, getWidth(), getHeight());

        // 空格
        paint.setColor(theme.cell());
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float l = cx(x), t = cx(y);
                rect.set(l, t, l + cell, t + cell);
                canvas.drawRoundRect(rect, Theme.dpf(theme.radiusTile()), Theme.dpf(theme.radiusTile()), paint);
            }
        }

        long now = SystemClock.uptimeMillis();
        if (moving != null) {
            float k = Math.min(1f, (now - animStart) / (float) ANIM_MS);
            float e = easeOut(k);
            for (int[] tr : moving) {
                int fx = tr[0], fy = tr[1], tx = tr[2], ty = tr[3], v = tr[4];
                boolean merged = tr[5] == 1;
                float x = cx(fx) + (cx(tx) - cx(fx)) * e;
                float y = cx(fy) + (cx(ty) - cx(fy)) * e;
                // 合并时第二块淡出
                int alpha = merged ? (int) (255 * (1 - e * 0.55f)) : 255;
                drawTile(canvas, x, y, v, 1f, alpha);
            }
            if (k >= 1f) {
                moving = null;
                invalidate();
            } else {
                postInvalidateOnAnimation();
            }
            return;
        }

        // 静态方块 + 新块弹入
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int v = engine.grid[y][x];
                if (v == 0) continue;
                float scale = 1f;
                if (spawnX == x && spawnY == y) {
                    float k = Math.min(1f, (now - spawnAt) / 130f);
                    scale = 0.55f + 0.45f * easeOut(Math.max(0, k));
                    if (k < 1f) postInvalidateOnAnimation();
                }
                drawTile(canvas, cx(x), cx(y), v, scale, 255);
            }
        }

        // 加分飘字：裁剪在棋盘内，从右上角往上淡出
        if (gain > 0) {
            long g = now - gainAt;
            if (g < GAIN_MS) {
                float k = g / (float) GAIN_MS;
                int a = (int) (255 * (1f - k * 0.92f));
                textPaint.setTextSize(Theme.dpf(15));
                textPaint.setTextAlign(Paint.Align.RIGHT);
                textPaint.setColor((theme.brand() & 0x00FFFFFF) | (a << 24));
                float y = pad + Theme.dpf(24) - Theme.dpf(18) * k;
                canvas.save();
                canvas.clipRect(0, 0, getWidth(), getHeight());
                canvas.drawText("+" + gain, getWidth() - pad - Theme.dpf(6), y, textPaint);
                canvas.restore();
                textPaint.setTextAlign(Paint.Align.CENTER);
                postInvalidateOnAnimation();
            } else {
                gain = 0;
            }
        }
    }

    private static float easeOut(float k) {
        return 1f - (1f - k) * (1f - k);
    }

    private void drawTile(Canvas canvas, float left, float top, int v, float scale, int alpha) {
        float inset = (1f - scale) * cell / 2f;
        rect.set(left + inset, top + inset, left + cell - inset, top + cell - inset);
        int bg = theme.tileBg(v);
        paint.setColor(Theme.withAlpha(bg, alpha / 255f));
        canvas.drawRoundRect(rect, Theme.dpf(theme.radiusTile()), Theme.dpf(theme.radiusTile()), paint);

        String s = String.valueOf(v);
        float fs = cell * (s.length() <= 2 ? 0.46f : s.length() == 3 ? 0.38f : 0.31f);
        textPaint.setTextSize(fs * scale);
        textPaint.setColor(Theme.withAlpha(theme.tileInk(v), alpha / 255f));
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(s, rect.centerX(), baseline, textPaint);
    }

    // ---------------- 手势 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                tracking = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                float th = Theme.dpf(22);
                if (Math.abs(dx) > th || Math.abs(dy) > th) {
                    if (Math.abs(dx) > Math.abs(dy)) listener.onMove(dx > 0 ? 2 : 0);
                    else listener.onMove(dy > 0 ? 3 : 1);
                    tracking = false;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (tracking) {
                    float dx2 = ev.getX() - downX, dy2 = ev.getY() - downY;
                    float th2 = Theme.dpf(16);
                    if (Math.abs(dx2) > th2 || Math.abs(dy2) > th2) {
                        if (Math.abs(dx2) > Math.abs(dy2)) listener.onMove(dx2 > 0 ? 2 : 0);
                        else listener.onMove(dy2 > 0 ? 3 : 1);
                    }
                }
                tracking = false;
                return true;
        }
        return super.onTouchEvent(ev);
    }
}