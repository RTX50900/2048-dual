package com.doubao.g2048;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowSystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** 用 Robolectric 的原生图形后端把真实 View 树画成 PNG，作为交付截图 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 33, manifest = Config.NONE, qualifiers = "w411dp-h891dp-xxhdpi")
public class ScreenshotTest {

    private int W = 1080, H = 2280;

    private void shot(View root, String name) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        root.draw(c);
        File dir = new File("../shots2");
        dir.mkdirs();
        FileOutputStream out = new FileOutputStream(new File(dir, name));
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        out.close();
        bmp.recycle();
        System.out.println("saved " + name);
    }

    private void call(Object target, String name) throws Exception {
        for (Method m : target.getClass().getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == 0) {
                m.setAccessible(true);
                m.invoke(target);
                return;
            }
        }
        throw new NoSuchMethodException(name);
    }

    private View sheet;

    private void dump(View v, int depth) {
        if (v instanceof android.widget.ScrollView) {
            sheet = v;
            android.graphics.drawable.Drawable bg = v.getBackground();
            System.out.println("SHEET alpha=" + v.getAlpha() + " bg=" + bg
                    + " bgAlpha=" + (bg == null ? -1 : bg.getAlpha())
                    + " elev=" + v.getElevation() + " ty=" + v.getTranslationY());
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), depth + 1);
        }
    }

    @Test
    public void renderBothSkins() throws Exception {
        ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = controller.get();
        Thread.sleep(400);

        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        W = dm.widthPixels;
        H = (int) (dm.heightPixels * 0.94f);
        View root = a.getWindow().getDecorView().findViewById(android.R.id.content);
        // 摆几个方块，让截图更像真局
        for (int i = 0; i < 24; i++) {
            a.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
            a.onKeyDown(KeyEvent.KEYCODE_DPAD_UP, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
        }
        Thread.sleep(300);
        shot(root, "app-hos.png");

        Field tf = MainActivity.class.getDeclaredField("theme");
        tf.setAccessible(true);
        Theme theme = (Theme) tf.get(a);
        theme.skin = Theme.GLASS;
        theme.glassPct = 62;
        call(a, "rebuildTheme");
        Thread.sleep(300);
        shot(a.getWindow().getDecorView().findViewById(android.R.id.content), "app-glass.png");

        theme.skin = Theme.HOS;
        theme.customBg = -1;
        call(a, "rebuildTheme");
        Thread.sleep(200);
        call(a, "openSettings");
        ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(400));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        Thread.sleep(200);
        shot(a.getWindow().getDecorView().findViewById(android.R.id.content), "app-settings.png");

        call(a, "closeSheet");
        call(a, "openStats");
        ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(400));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        shot(a.getWindow().getDecorView().findViewById(android.R.id.content), "app-stats.png");

        // 深色背景 + 玻璃：验证背景色可调、深底自动换浅色字
        call(a, "closeSheet");
        theme.skin = Theme.GLASS;
        theme.customBg = 0xFF14171F;
        theme.glassPct = 55;
        call(a, "rebuildTheme");
        Thread.sleep(300);
        shot(a.getWindow().getDecorView().findViewById(android.R.id.content), "app-glass-dark.png");

        // 5×5 变体
        theme.skin = Theme.GLASS;
        theme.customBg = -1;
        theme.glassPct = 62;
        call(a, "rebuildTheme");
        Thread.sleep(200);
        Field ef = MainActivity.class.getDeclaredField("engine");
        ef.setAccessible(true);
        Engine eng = (Engine) ef.get(a);
        eng.size = 5;
        Field sf = MainActivity.class.getDeclaredField("sizeSeg");
        sf.setAccessible(true);
        ((Widgets.SegView) sf.get(a)).setSelected(2, false);
        call(a, "newGame");
        Thread.sleep(300);
        KeyEvent kd = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT);
        for (int i = 0; i < 6; i++) {
            a.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, kd);
            a.onKeyDown(KeyEvent.KEYCODE_DPAD_UP, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
        }
        Thread.sleep(300);
        shot(a.getWindow().getDecorView().findViewById(android.R.id.content), "app-5x5.png");

        controller.pause().stop().destroy();
    }
}