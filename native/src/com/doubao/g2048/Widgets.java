package com.doubao.g2048;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** 小组件：分数曲线、图标、开关、分段选择 */
public class Widgets {

    // ---------------- 背景光斑（给玻璃卡片提供可透视的底色） ----------------
    public static class Backdrop extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean glass = true;
        private boolean dark = false;
        private int tintA = 0xFFFFC7D9, tintB = 0xFFBBD4FF, tintC = 0xFFB9F0DE;

        public Backdrop(Context c) {
            super(c);
            p.setStyle(Paint.Style.FILL);
        }

        public void setGlass(boolean g) {
            glass = g;
            invalidate();
        }

        public void setDark(boolean d) {
            dark = d;
            invalidate();
        }

        public void setTints(int a, int b, int c) {
            tintA = a;
            tintB = b;
            tintC = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!glass) return;
            float w = getWidth(), h = getHeight();
            // 深色底上光斑要收敛，否则粉彩混进深色会发灰发脏
            float k = dark ? 0.52f : 1f;
            drawBlob(canvas, w * 0.10f, h * 0.08f, w * 0.72f, tintA, (int) (150 * k));
            drawBlob(canvas, w * 0.94f, h * 0.24f, w * 0.66f, tintB, (int) (155 * k));
            drawBlob(canvas, w * 0.30f, h * 0.62f, w * 0.70f, tintB, (int) (70 * k));
            drawBlob(canvas, w * 0.46f, h * 0.94f, w * 0.80f, tintC, (int) (130 * k));
        }

        private void drawBlob(Canvas canvas, float cx, float cy, float r, int color, int alpha) {
            int c0 = (alpha << 24) | (color & 0x00FFFFFF);
            p.setShader(new android.graphics.RadialGradient(cx, cy, r,
                    new int[]{c0, 0x00FFFFFF & color}, new float[]{0f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, p);
            p.setShader(null);
        }
    }

    // ---------------- 限高滚动容器 ----------------
    public static class MaxScroll extends android.widget.ScrollView {
        public float maxRatio = 0.84f;

        public MaxScroll(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int max = (int) (getResources().getDisplayMetrics().heightPixels * maxRatio);
            if (getMeasuredHeight() > max) {
                setMeasuredDimension(getMeasuredWidth(), max);
            }
        }
    }

    // ---------------- 分数曲线 ----------------
    public static class ChartView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private List<int[]> data;
        private int color = 0xFF0A59F7;
        private int gridColor = 0x14000000;

        public ChartView(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Theme.dpf(2.4f));
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(Theme.dpf(1));
        }

        public void setData(List<int[]> d, int c, int grid) {
            this.data = d;
            this.color = c;
            this.gridColor = grid;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float l = Theme.dpf(10), t = Theme.dpf(10), r = w - Theme.dpf(10), b = h - Theme.dpf(10);
            p.setColor(gridColor);
            for (int i = 0; i <= 3; i++) {
                float y = t + (b - t) * i / 3f;
                canvas.drawLine(l, y, r, y, p);
            }
            if (data == null || data.size() < 2) return;
            int maxY = 1, maxX = 1;
            for (int[] d : data) {
                if (d[1] > maxY) maxY = d[1];
                if (d[0] > maxX) maxX = d[0];
            }
            Path path = new Path();
            for (int i = 0; i < data.size(); i++) {
                float x = l + (r - l) * (data.get(i)[0] / (float) maxX);
                float y = b - (b - t) * (data.get(i)[1] / (float) maxY);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            line.setColor(color);
            canvas.drawPath(path, line);
            // 末端点
            int[] last = data.get(data.size() - 1);
            float lx = l + (r - l) * (last[0] / (float) maxX);
            float ly = b - (b - t) * (last[1] / (float) maxY);
            p.setColor(color);
            canvas.drawCircle(lx, ly, Theme.dpf(3.2f), p);
        }
    }

    // ---------------- 图标 ----------------
    public static class GlyphView extends View {
        public static final int STATS = 0, DAILY = 1, AI = 2, GEAR = 3;
        private int type;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GlyphView(Context c, int type) {
            super(c);
            this.type = type;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Theme.dpf(1.6f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        public void setColor(int c) {
            p.setColor(c);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            float o = (getWidth() - s) / 2f, oy = (getHeight() - s) / 2f;
            float u = s / 24f;
            canvas.save();
            canvas.translate(o, oy);
            switch (type) {
                case STATS: {
                    float[] hs = {10, 15, 8, 12};
                    for (int i = 0; i < 4; i++) {
                        float x = 4 * u + i * 4.6f * u;
                        canvas.drawLine(x, 19 * u, x, (19 - hs[i]) * u, p);
                    }
                    canvas.drawLine(3 * u, 20 * u, 21 * u, 20 * u, p);
                    break;
                }
                case DAILY: {
                    RectF rf = new RectF(4 * u, 6 * u, 20 * u, 20 * u);
                    canvas.drawRoundRect(rf, 3 * u, 3 * u, p);
                    canvas.drawLine(4 * u, 10 * u, 20 * u, 10 * u, p);
                    canvas.drawLine(8 * u, 3.5f * u, 8 * u, 7 * u, p);
                    canvas.drawLine(16 * u, 3.5f * u, 16 * u, 7 * u, p);
                    break;
                }
                case AI: {
                    Path star = new Path();
                    float cx = 12 * u, cy = 12 * u, R = 8 * u, r2 = 3.4f * u;
                    for (int i = 0; i < 10; i++) {
                        double ang = -Math.PI / 2 + i * Math.PI / 5;
                        float rad = (i % 2 == 0) ? R : r2;
                        float x = cx + (float) Math.cos(ang) * rad;
                        float y = cy + (float) Math.sin(ang) * rad;
                        if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
                    }
                    star.close();
                    canvas.drawPath(star, p);
                    break;
                }
                default: {
                    canvas.drawCircle(12 * u, 12 * u, 3.2f * u, p);
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        float x1 = 12 * u + (float) Math.cos(ang) * 5.4f * u;
                        float y1 = 12 * u + (float) Math.sin(ang) * 5.4f * u;
                        float x2 = 12 * u + (float) Math.cos(ang) * 7.4f * u;
                        float y2 = 12 * u + (float) Math.sin(ang) * 7.4f * u;
                        canvas.drawLine(x1, y1, x2, y2, p);
                    }
                    break;
                }
            }
            canvas.restore();
        }
    }

    // ---------------- 胶囊开关 ----------------
    public static class PillSwitch extends View {
        public interface OnChange {
            void onChange(boolean checked);
        }

        private boolean checked = true;
        private int onColor = 0xFF0A59F7;
        private int offColor = 0x33788AA5;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        public OnChange onChange;

        public PillSwitch(Context c) {
            super(c);
        }

        public void setColors(int on, int off) {
            this.onColor = on;
            this.offColor = off;
            invalidate();
        }

        public boolean isChecked() {
            return checked;
        }

        public void setChecked(boolean v) {
            checked = v;
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(Theme.dp(46), Theme.dp(28));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float h = getHeight(), w = getWidth();
            p.setColor(checked ? onColor : offColor);
            RectF r = new RectF(0, 0, w, h);
            canvas.drawRoundRect(r, h / 2, h / 2, p);
            float knob = h - Theme.dpf(6);
            float x = checked ? w - knob - Theme.dpf(3) : Theme.dpf(3);
            p.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(new RectF(x, Theme.dpf(3), x + knob, h - Theme.dpf(3)), knob / 2, knob / 2, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                checked = !checked;
                invalidate();
                if (onChange != null) onChange.onChange(checked);
                performClick();
            }
            return true;
        }
    }

    // ---------------- 分段选择 ----------------
    public static class SegView extends LinearLayout {
        public interface OnPick {
            void onPick(int index);
        }

        private int selected = 1;
        private int count = 3;
        private float radius = 22;
        private int brand = 0xFF0A59F7;
        private OnPick pick;
        private String[] labels;

        public SegView(Context c, String[] labels, int brand, float radiusDp) {
            super(c);
            this.labels = labels;
            this.count = labels.length;
            this.brand = brand;
            this.radius = radiusDp;
            setOrientation(HORIZONTAL);
            setBackground(round(0xFFFFFFFF, radiusDp));
            rebuild();
        }

        private android.graphics.drawable.Drawable round(int color, float r) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(Theme.dpf(r));
            return d;
        }

        public void setSelected(int i, boolean notify) {
            selected = i;
            rebuild();
            if (notify && pick != null) pick.onPick(i);
        }

        public void setOnPick(OnPick p) {
            pick = p;
        }

        public void setColors(int brand, int text) {
            this.brand = brand;
            rebuild();
        }

        private void rebuild() {
            removeAllViews();
            for (int i = 0; i < count; i++) {
                TextView tv = new TextView(getContext());
                tv.setText(labels[i]);
                tv.setTextSize(13);
                tv.setGravity(android.view.Gravity.CENTER);
                final int idx = i;
                tv.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        setSelected(idx, true);
                    }
                });
                boolean sel = i == selected;
                tv.setTextColor(sel ? 0xFFFFFFFF : 0xFF5A6472);
                tv.setBackground(round(sel ? brand : 0x00000000, radius - 4));
                LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
                lp.setMargins(Theme.dp(3), Theme.dp(3), Theme.dp(3), Theme.dp(3));
                addView(tv, lp);
            }
        }
    }
}