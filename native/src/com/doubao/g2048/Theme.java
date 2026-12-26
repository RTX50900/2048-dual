package com.doubao.g2048;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/** 两套皮肤的配色与常用 Drawable */
public class Theme {

    public static final int HOS = 0;
    public static final int GLASS = 1;

    public int skin = HOS;
    public int glassPct = 46;
    /** -1 表示跟随主题 */
    public int customBg = -1;

    private static float density = 2f;

    public static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
    }

    public static int dp(float v) {
        return Math.round(v * density);
    }

    public static float dpf(float v) {
        return v * density;
    }

    public boolean isGlass() {
        return skin == GLASS;
    }

    // ---------------- 颜色 ----------------

    public int bg() {
        if (customBg != -1) return customBg;
        return isGlass() ? 0xFFEFF2FA : 0xFFF1F3F5;
    }

    public int ink() {
        if (isGlass()) return hasDarkBg() ? 0xFFFFFFFF : 0xFF1D2433;
        return hasDarkBg() ? 0xFFEDEFF3 : 0xFF0B1220;
    }

    public int ink2() {
        if (isGlass()) return hasDarkBg() ? 0xFFC9D2E3 : 0xFF5A6472;
        return hasDarkBg() ? 0xFFAAB3C0 : 0xFF5A6472;
    }

    public int ink3() {
        if (isGlass()) return hasDarkBg() ? 0xFFB4BED2 : 0xFF8A94A3;
        return hasDarkBg() ? 0xFF99A4B4 : 0xFF8A94A3;
    }

    public int brand() {
        return isGlass() ? 0xFF0A84FF : 0xFF0A59F7;
    }

    public int brandInk() {
        return 0xFFFFFFFF;
    }

    public int cell() {
        if (isGlass()) return withAlpha(hasDarkBg() ? 0xFFFFFFFF : 0xFF556080, hasDarkBg() ? 0.10f : 0.10f);
        return hasDarkBg() ? 0xFF232327 : 0xFFE9EEF6;
    }

    /** 玻璃卡片的不透明度：0% → 0.30，100% → 0.90 */
    public float cardAlpha() {
        if (!isGlass()) return 1f;
        return 0.30f + Math.max(0, Math.min(100, glassPct)) / 100f * 0.60f;
    }

    public int card() {
        if (isGlass()) {
            return withAlpha(hasDarkBg() ? 0xFF1B2030 : 0xFFFFFFFF, cardAlpha());
        }
        return hasDarkBg() ? 0xFF17171A : 0xFFFFFFFF;
    }

    public int stroke() {
        if (isGlass()) return withAlpha(hasDarkBg() ? 0xFF9FB0D0 : 0xFFFFFFFF, 0.55f);
        return hasDarkBg() ? 0x14FFFFFF : 0xFFEDF0F5;
    }

    public boolean hasDarkBg() {
        int c = bg();
        double lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c);
        return lum < 110;
    }

    public static int withAlpha(int color, float a) {
        int al = Math.max(0, Math.min(255, Math.round(a * 255)));
        return (al << 24) | (color & 0x00FFFFFF);
    }

    // 方块配色
    public int tileBg(int v) {
        int base = tileBgRaw(v);
        // 深色背景上纯白方块太刺眼，往底色里收一点
        if (hasDarkBg()) return mix(base, isGlass() ? 0xFF1B2030 : 0xFF14171F, isGlass() ? 0.24f : 0.18f);
        return base;
    }

    private int tileBgRaw(int v) {
        if (isGlass()) {
            switch (v) {
                case 2: return 0xFFF8FBFF;
                case 4: return 0xFFFFF1D8;
                case 8: return 0xFFFFDCA8;
                case 16: return 0xFFFFC08A;
                case 32: return 0xFFFFA98F;
                case 64: return 0xFFFF8C7A;
                case 128: return 0xFF9BE3C9;
                case 256: return 0xFF73D6C0;
                case 512: return 0xFF4FC6D8;
                case 1024: return 0xFF7FB2FF;
                case 2048: return 0xFF6D8BFF;
                default: return 0xFF4A5A86;
            }
        }
        switch (v) {
            case 2: return 0xFFE3EBFC;
            case 4: return 0xFFC9DCFA;
            case 8: return 0xFF9FC0F7;
            case 16: return 0xFF6D9DF2;
            case 32: return 0xFF3F7BEA;
            case 64: return 0xFF0A59F7;
            case 128: return 0xFF0B49CC;
            case 256: return 0xFF0A3BA8;
            case 512: return 0xFF092E85;
            case 1024: return 0xFF072363;
            case 2048: return 0xFF051A4A;
            default: return 0xFF04122F;
        }
    }

    public int tileInk(int v) {
        if (isGlass()) {
            if (v <= 4) return 0xFF243044;
            if (v <= 64) return 0xFF5A3A12;
            return 0xFF123243;
        }
        if (v <= 4) return 0xFF12325F;
        if (v == 8) return 0xFF0C2B55;
        return 0xFFFFFFFF;
    }

    // ---------------- Drawable ----------------

    /** 与网页版一致的圆角口径 */
    public float radiusCard() {
        return isGlass() ? 26f : 22f;
    }

    public float radiusBoard() {
        return isGlass() ? 34f : 30f;
    }

    public float radiusTile() {
        return isGlass() ? 20f : 18f;
    }

    public Drawable cardDrawable(float radiusDp, boolean withStroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(card());
        d.setCornerRadius(dpf(radiusDp));
        if (withStroke) d.setStroke(Math.max(1, dp(1)), stroke());
        return d;
    }

    public Drawable solid(float radiusDp, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dpf(radiusDp));
        return d;
    }

    public Drawable bgDrawable() {
        GradientDrawable d = new GradientDrawable();
        if (isGlass()) {
            int base = bg();
            d.setOrientation(GradientDrawable.Orientation.TL_BR);
            d.setColors(new int[]{mix(base, 0xFFFFFFFF, 0.25f), base, mix(base, 0xFFFFD9E8, 0.22f)});
        } else {
            d.setColor(bg());
        }
        return d;
    }

    public static int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) * (1 - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1 - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    public int shadowColor() {
        return isGlass() ? 0x1A1B2A4A : 0x140B1220;
    }
}