package com.doubao.g2048;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Looper;
import android.view.KeyEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;

/** 在 Robolectric 的 Android 运行时里真正启动 Activity，抓启动崩溃与交互异常 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class SmokeTest {

    private void tick(long ms) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private void call(Object target, String name, Object... args) throws Exception {
        for (Method m : target.getClass().getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                m.invoke(target, args);
                return;
            }
        }
        throw new NoSuchMethodException(name);
    }

    @Test
    public void launchPlayAndOpenEveryPanel() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = controller.get();
        assertNotNull(a);
        tick(300);

        int[] keys = {KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN};
        for (int i = 0; i < 160; i++) {
            a.onKeyDown(keys[i % 4], new KeyEvent(KeyEvent.ACTION_DOWN, keys[i % 4]));
            tick(140);
        }

        for (String panel : new String[]{"openStats", "openDaily", "openAi", "openSettings"}) {
            call(a, panel);
            tick(250);
        }

        // 换肤 + 调玻璃浓度 + 换背景色（含深色）
        Field tf = MainActivity.class.getDeclaredField("theme");
        tf.setAccessible(true);
        Theme theme = (Theme) tf.get(a);
        theme.skin = Theme.GLASS;
        theme.glassPct = 82;
        call(a, "rebuildTheme");
        tick(250);
        theme.glassPct = 12;
        call(a, "applyGlassLive");
        tick(120);
        theme.customBg = 0xFF14171F;
        call(a, "rebuildTheme");
        tick(250);
        a.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
        tick(200);

        // 每日挑战
        call(a, "openDaily");
        tick(200);
        theme.customBg = -1;
        theme.skin = Theme.HOS;
        call(a, "rebuildTheme");
        tick(200);

        // 撤销、新游戏
        call(a, "undo");
        tick(120);
        call(a, "newGame");
        tick(200);

        // AI 演示：点开始，跑几步后停
        call(a, "openAi");
        tick(120);
        call(a, "startAi");
        tick(1200);
        call(a, "stopAi");
        tick(200);

        assertTrue(true);
        controller.pause().stop().destroy();
    }
}
