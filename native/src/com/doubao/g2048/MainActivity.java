package com.doubao.g2048;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 单 Activity，全部界面用代码搭建 */
public class MainActivity extends Activity {

    private final Theme theme = new Theme();
    private final Engine engine = new Engine();

    private FrameLayout root;
    private LinearLayout column;
    private BoardView board;

    private TextView tvMode, tvMoves, tvClock, tvScore, tvBest, tvMax, tvTarget, tvCombo;
    private LinearLayout card1, card2;
    private Widgets.SegView sizeSeg;
    private Widgets.PillSwitch soundSwitch;
    private TextView undoBtn, newBtn;
    private LinearLayout dock;

    private FrameLayout overlay;
    private View sheetView;
    private ScrollView sheetCard;
    private Widgets.Backdrop backdrop;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean aiOn = false;
    private int aiSpeed = 220;
    private long lastBack = 0;
    private boolean animating = false;
    private int classicUndoLimit = 3;
    private boolean recorded = false;
    private boolean overShown = false;

    private SharedPreferences sp;
    private android.media.ToneGenerator tone;

    // ================= 生命周期 =================

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Theme.init(this);
            sp = getSharedPreferences("g2048", Context.MODE_PRIVATE);
            loadPrefs();
            buildUi();
            restoreOrNew();
            startClock();
            hideBars();
        } catch (Throwable t) {
            showFatal(t);
        }
    }

    private void hideBars() {
        try {
            Window w = getWindow();
            w.setStatusBarColor(theme.bg());
            w.setNavigationBarColor(theme.bg());
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if (!theme.hasDarkBg()) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            w.getDecorView().setSystemUiVisibility(flags);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        engine.resumeClock();
    }

    @Override
    protected void onDestroy() {
        try {
            if (tone != null) tone.release();
        } catch (Throwable ignored) {
        }
        tone = null;
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        if (aiOn) stopAi();
        engine.pauseClock();
        saveAll();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (sheetView != null) {
            closeSheet();
            return;
        }
        if (aiOn) {
            stopAi();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastBack < 2000) {
            super.onBackPressed();
        } else {
            lastBack = now;
            toast("再按一次退出");
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (sheetView != null) return super.onKeyDown(keyCode, event);
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_A: doMove(0); return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_W: doMove(1); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_D: doMove(2); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_S: doMove(3); return true;
            case KeyEvent.KEYCODE_Z: undo(); return true;
            case KeyEvent.KEYCODE_N: newGame(); return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void showFatal(Throwable t) {
        try {
            ScrollView sv = new ScrollView(this);
            sv.setBackgroundColor(0xFF0E1116);
            TextView tv = new TextView(this);
            StringBuilder sb = new StringBuilder("启动失败（请把这一页截图发给我）\n\n");
            sb.append(t.toString()).append("\n");
            for (StackTraceElement e : t.getStackTrace()) sb.append("  at ").append(e).append("\n");
            tv.setText(sb.toString());
            tv.setTextColor(0xFFE8EDF5);
            tv.setTextSize(11);
            tv.setPadding(40, 60, 40, 60);
            tv.setTextIsSelectable(true);
            sv.addView(tv);
            setContentView(sv);
        } catch (Throwable ignored) {
        }
    }

    // ================= 偏好 =================

    private void loadPrefs() {
        theme.skin = sp.getInt("skin", Theme.HOS);
        theme.glassPct = sp.getInt("glass", 46);
        theme.customBg = sp.getInt("bg", -1);
        engine.undoLimit = sp.getInt("undoLimit", 3);
        classicUndoLimit = engine.undoLimit;
        engine.comboOn = sp.getBoolean("combo", false);
        engine.best = sp.getInt("best", 0);
        engine.target = sp.getInt("target", 2048);
        engine.size = sp.getInt("size", 4);
    }

    private void savePrefs() {
        sp.edit()
                .putInt("skin", theme.skin)
                .putInt("glass", theme.glassPct)
                .putInt("bg", theme.customBg)
                .putInt("undoLimit", engine.undoLimit)
                .putBoolean("combo", engine.comboOn)
                .putInt("best", engine.best)
                .putInt("target", engine.target)
                .putInt("size", engine.size)
                .apply();
    }

    private void saveAll() {
        if (sp == null || engine.grid == null) return;
        savePrefs();
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < engine.size; y++) {
            for (int x = 0; x < engine.size; x++) {
                if (x > 0) sb.append(',');
                sb.append(engine.grid[y][x]);
            }
            if (y < engine.size - 1) sb.append(';');
        }
        sp.edit().putString("state", sb.toString())
                .putInt("stScore", engine.score)
                .putInt("stMoves", engine.moves)
                .putInt("stSize", engine.size)
                .putInt("stTarget", engine.target)
                .putInt("stMode", engine.mode)
                .apply();
    }

    private void restoreOrNew() {
        String st = sp.getString("state", null);
        boolean ok = false;
        if (st != null) {
            try {
                String[] rows = st.split(";");
                int n = rows.length;
                int[][] g = new int[n][n];
                for (int y = 0; y < n; y++) {
                    String[] cells = rows[y].split(",");
                    for (int x = 0; x < n; x++) g[y][x] = Integer.parseInt(cells[x]);
                }
                engine.load(g, sp.getInt("stScore", 0), sp.getInt("stMoves", 0),
                        sp.getInt("stSize", n), sp.getInt("stTarget", 2048), sp.getInt("stMode", 0));
                ok = true;
            } catch (Throwable ignored) {
            }
        }
        if (!ok) engine.newGame(engine.size, engine.target, Engine.MODE_CLASSIC);
        board.bind(engine, theme, new BoardView.Listener() {
            @Override
            public void onMove(int dir) {
                doMove(dir);
            }
        });
        board.refresh();
        updateHud();
    }

    // ================= 界面 =================

    private TextView text(String s, float sp1, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp1);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int screenW() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private void buildUi() {
        sheetView = null;
        sheetCard = null;
        root = new FrameLayout(this);
        root.setBackground(theme.bgDrawable());

        backdrop = new Widgets.Backdrop(this);
        backdrop.setGlass(theme.isGlass());
        backdrop.setDark(theme.hasDarkBg());
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        column.setPadding(Theme.dp(18), Theme.dp(14), Theme.dp(18), Theme.dp(14));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- 头部 ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        tvMode = text("经典模式", 11.5f, theme.hasDarkBg() ? theme.ink2() : theme.ink3(), false);
        TextView big = text("2048", 46f, theme.ink(), true);
        big.setLetterSpacing(-0.02f);
        LinearLayout metaRow = new LinearLayout(this);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        tvMoves = text("步数 0", 12.5f, theme.ink2(), false);
        TextView dot = text("  ·  ", 12.5f, theme.ink3(), false);
        tvClock = text("00:00", 12.5f, theme.ink2(), false);
        tvCombo = text("×1.0", 11f, theme.brand(), true);
        tvCombo.setVisibility(View.GONE);
        metaRow.addView(tvMoves);
        metaRow.addView(dot);
        metaRow.addView(tvClock);
        metaRow.addView(tvCombo);
        titles.addView(tvMode);
        titles.addView(big);
        titles.addView(metaRow);

        LinearLayout scores = new LinearLayout(this);
        scores.setOrientation(LinearLayout.HORIZONTAL);
        card1 = scoreCard("分数", "0", "最高 0");
        card2 = scoreCard("最大", "0", "目标 2048");
        tvScore = (TextView) card1.getChildAt(1);
        tvBest = (TextView) card1.getChildAt(2);
        tvMax = (TextView) card2.getChildAt(1);
        tvTarget = (TextView) card2.getChildAt(2);
        LinearLayout.LayoutParams sc1 = new LinearLayout.LayoutParams(Theme.dp(92), Theme.dp(76));
        sc1.rightMargin = Theme.dp(8);
        scores.addView(card1, sc1);
        scores.addView(card2, new LinearLayout.LayoutParams(Theme.dp(92), Theme.dp(76)));

        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(scores);
        column.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- 棋盘 ----
        int bw = Math.min(screenW() - Theme.dp(36), Theme.dp(430));
        board = new BoardView(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(bw, bw);
        blp.topMargin = Theme.dp(14);
        column.addView(board, blp);
        // 按真实可用宽度再校一次，兼顾分屏 / 折叠屏 / 平板
        root.post(new Runnable() {
            @Override
            public void run() {
                try {
                    int avail = root.getWidth() - Theme.dp(36);
                    if (root.getHeight() > 0) column.setMinimumHeight(root.getHeight());
                    if (avail <= 0) return;
                    int side = Math.min(avail, Theme.dp(430));
                    ViewGroup.LayoutParams lp = board.getLayoutParams();
                    if (lp.width != side) {
                        lp.width = side;
                        lp.height = side;
                        board.setLayoutParams(lp);
                    }
                } catch (Throwable ignored) {
                }
            }
        });

        // ---- 工具行 ----
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(44));
        tlp.topMargin = Theme.dp(14);
        sizeSeg = new Widgets.SegView(this, new String[]{"3×3", "4×4", "5×5"}, theme.brand(), 22);
        sizeSeg.setBackground(theme.solid(22, theme.card()));
        int sel = engine.size == 3 ? 0 : engine.size == 5 ? 2 : 1;
        sizeSeg.setSelected(sel, false);
        sizeSeg.setOnPick(new Widgets.SegView.OnPick() {
            @Override
            public void onPick(int i) {
                int s = i == 0 ? 3 : i == 2 ? 5 : 4;
                if (s != engine.size) {
                    engine.size = s;
                    savePrefs();
                    newGame();
                }
            }
        });
        soundSwitch = new Widgets.PillSwitch(this);
        soundSwitch.setColors(theme.brand(), Theme.withAlpha(theme.ink3(), 0.35f));
        soundSwitch.setChecked(sp.getBoolean("sound", true));
        soundSwitch.onChange = new Widgets.PillSwitch.OnChange() {
            @Override
            public void onChange(boolean checked) {
                sp.edit().putBoolean("sound", checked).apply();
            }
        };
        LinearLayout soundBox = new LinearLayout(this);
        soundBox.setOrientation(LinearLayout.HORIZONTAL);
        soundBox.setGravity(Gravity.CENTER_VERTICAL);
        TextView soundLabel = text("音效", 12.5f, theme.ink2(), false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = Theme.dp(8);
        soundBox.addView(soundSwitch);
        soundBox.addView(soundLabel, slp);

        tools.addView(sizeSeg, new LinearLayout.LayoutParams(0, Theme.dp(44), 1f));
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbp.leftMargin = Theme.dp(12);
        tools.addView(soundBox, sbp);
        column.addView(tools, tlp);

        // ---- 操作行 ----
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(52));
        alp.topMargin = Theme.dp(12);
        undoBtn = pillButton("撤销 3", false);
        newBtn = pillButton("新游戏", true);
        undoBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                undo();
            }
        });
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newGame();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        b1.rightMargin = Theme.dp(6);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
        b2.leftMargin = Theme.dp(6);
        actions.addView(undoBtn, b1);
        actions.addView(newBtn, b2);
        column.addView(actions, alp);

        // ---- 底部 dock ----
        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackground(theme.cardDrawable(22, true));
        dock.setElevation(Theme.dpf(3));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(66));
        dlp.topMargin = Theme.dp(14);
        addDockItem("统计", Widgets.GlyphView.STATS, new Runnable() {
            @Override
            public void run() {
                openStats();
            }
        });
        addDockItem("每日", Widgets.GlyphView.DAILY, new Runnable() {
            @Override
            public void run() {
                openDaily();
            }
        });
        addDockItem("AI", Widgets.GlyphView.AI, new Runnable() {
            @Override
            public void run() {
                openAi();
            }
        });
        addDockItem("设置", Widgets.GlyphView.GEAR, new Runnable() {
            @Override
            public void run() {
                openSettings();
            }
        });
        column.addView(dock, dlp);

        TextView hint = text("方向键 / WASD · 手机滑动 · 每一步只合并一次", 11f, theme.ink3(), false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Theme.dp(12);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(hint, hlp);

        // 底部留白
        column.setPadding(Theme.dp(18), Theme.dp(14), Theme.dp(18), Theme.dp(24));

        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    private int getNavBarHeight() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Theme.dp(24);
    }

    private LinearLayout scoreCard(String label, String value, String sub) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Theme.dp(10), Theme.dp(8), Theme.dp(12), Theme.dp(8));
        box.setBackground(theme.cardDrawable(18, true));
        box.setElevation(Theme.dpf(2));
        TextView l = text(label, 10.5f, theme.ink3(), false);
        TextView v = text(value, 21f, theme.ink(), true);
        TextView s = text(sub, 10f, theme.ink3(), false);
        l.setGravity(Gravity.END);
        v.setGravity(Gravity.END);
        s.setGravity(Gravity.END);
        int full = ViewGroup.LayoutParams.MATCH_PARENT;
        int wrap = ViewGroup.LayoutParams.WRAP_CONTENT;
        box.addView(l, new LinearLayout.LayoutParams(full, wrap));
        box.addView(v, new LinearLayout.LayoutParams(full, wrap));
        box.addView(s, new LinearLayout.LayoutParams(full, wrap));
        return box;
    }

    private TextView pillButton(String label, boolean primary) {
        TextView tv = text(label, 15f, primary ? 0xFFFFFFFF : theme.ink(), primary);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(primary
                ? theme.solid(26, theme.brand())
                : theme.cardDrawable(26, false));
        tv.setElevation(Theme.dpf(primary ? 4 : 1));
        return tv;
    }

    private void addDockItem(String label, final int glyph, final Runnable act) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    act.run();
                } catch (Throwable t) {
                    toast("面板打开失败：" + t.getClass().getSimpleName());
                }
            }
        });
        Widgets.GlyphView g = new Widgets.GlyphView(this, glyph);
        g.setColor(theme.ink2());
        item.addView(g, new LinearLayout.LayoutParams(Theme.dp(21), Theme.dp(21)));
        TextView t = text(label, 10.5f, theme.ink2(), false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Theme.dp(4);
        item.addView(t, tlp);
        dock.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }

    // ================= 游戏动作 =================

    private void doMove(int dir) {
        try {
            doMoveInner(dir);
        } catch (Throwable t) {
            animating = false;
            toast("这一步出错了：" + t.getClass().getSimpleName());
        }
    }

    private void doMoveInner(int dir) {
        if (animating || engine.over) return;
        int[][] before = Engine.copy(engine.grid);
        int[] res = engine.move(dir);
        if (res[0] == 0) {
            board.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            return;
        }
        int spawnX = engine.spawnX, spawnY = engine.spawnY;
        animating = true;
        board.playMove(before, engine.transitions, engine.grid, spawnX, spawnY);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                animating = false;
                afterMove();
            }
        }, 120);
        updateHud();
        if (res[1] > 0) {
            addGain(res[1]);
            feedback(res[2]);
        }
        saveAll();
    }

    private void afterMove() {
        updateHud();
        if (engine.over) showGameOver();
    }

    private static int toInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Throwable t) {
            return def;
        }
    }

    /** 结算入历史；每日挑战额外记录当日最好成绩 */
    private void recordGame() {
        if (recorded || sp == null) return;
        recorded = true;
        String date = new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date());
        String line = engine.score + "|" + engine.maxTile() + "|" + engine.moves + "|" + date;
        String hist = sp.getString("history", "");
        String[] old = hist.isEmpty() ? new String[0] : hist.split("\n");
        StringBuilder sb = new StringBuilder(line);
        for (int i = 0; i < Math.min(old.length, 9); i++) sb.append('\n').append(old[i]);
        SharedPreferences.Editor e = sp.edit().putString("history", sb.toString());
        if (engine.mode == Engine.MODE_DAILY && engine.dailyKey().length() > 0) {
            String k = "daily_" + engine.dailyKey();
            String d = sp.getString(k, "0|0|0");
            String[] dp = d.split("\\|");
            int bestS = Math.max(engine.score, dp.length > 0 ? toInt(dp[0], 0) : 0);
            int plays = dp.length > 1 ? toInt(dp[1], 0) : 0;
            int maxT = Math.max(engine.maxTile(), dp.length > 2 ? toInt(dp[2], 0) : 0);
            e.putString(k, bestS + "|" + plays + "|" + maxT);
        }
        e.apply();
    }

    private void bumpDailyPlays(String key) {
        String k = "daily_" + key;
        String d = sp.getString(k, "0|0|0");
        String[] dp = d.split("\\|");
        int bestS = dp.length > 0 ? toInt(dp[0], 0) : 0;
        int plays = dp.length > 1 ? toInt(dp[1], 0) : 0;
        int maxT = dp.length > 2 ? toInt(dp[2], 0) : 0;
        sp.edit().putString(k, bestS + "|" + (plays + 1) + "|" + maxT).apply();
    }

    private void addGain(int v) {
        try {
            board.showGain(v);
        } catch (Throwable ignored) {
        }
    }

    private void newGame() {
        stopAi();
        recorded = false;
        overShown = false;
        engine.undoLimit = classicUndoLimit;
        engine.newGame(engine.size, engine.target, Engine.MODE_CLASSIC);
        board.bind(engine, theme, new BoardView.Listener() {
            @Override
            public void onMove(int dir) {
                doMove(dir);
            }
        });
        board.refresh();
        updateHud();
        toast("新的一局");
        saveAll();
    }

    private void undo() {
        if (engine.undo()) {
            recorded = false;
            overShown = false;
            board.refresh();
            updateHud();
            saveAll();
        } else {
            toast(engine.mode == Engine.MODE_DAILY ? "每日挑战不能撤销" : "没有可撤销的步骤");
        }
    }

    /** 合并时的轻微震动与提示音，跟随设置开关 */
    private void feedback(int merges) {
        if (merges <= 0) return;
        try {
            if (sp.getBoolean("haptic", true)) {
                board.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            }
            if (sp.getBoolean("sound", true)) {
                if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 32);
                tone.startTone(merges >= 2
                        ? android.media.ToneGenerator.TONE_PROP_ACK
                        : android.media.ToneGenerator.TONE_PROP_BEEP, 32);
            }
        } catch (Throwable ignored) {
        }
    }

    private void updateHud() {
        if (tvMode == null || tvScore == null || undoBtn == null) return;
        tvMode.setText(engine.mode == Engine.MODE_DAILY ? "每日挑战" : "经典模式");
        tvScore.setText(String.valueOf(engine.score));
        int digits = String.valueOf(engine.score).length();
        tvScore.setTextSize(digits >= 6 ? 15f : digits >= 5 ? 17f : 21f);
        tvBest.setText("最高 " + engine.best);
        tvMax.setText(String.valueOf(engine.maxTile()));
        tvTarget.setText("目标 " + engine.target);
        tvMoves.setText("步数 " + engine.moves);
        tvClock.setText(engine.clockText());
        int left = engine.undoLimit < 0 ? -1 : Math.max(0, engine.undoLimit);
        undoBtn.setText(engine.mode == Engine.MODE_DAILY ? "撤销" : (left < 0 ? "撤销" : "撤销 " + left));
        undoBtn.setAlpha(engine.canUndo() ? 1f : 0.45f);
        if (engine.comboOn && engine.comboCount() > 0) {
            tvCombo.setVisibility(View.VISIBLE);
            tvCombo.setText(String.format(Locale.US, "×%.1f", engine.multiplier()));
        } else {
            tvCombo.setVisibility(View.GONE);
        }
    }

    private void startClock() {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (engine != null && !engine.over && tvClock != null) tvClock.setText(engine.clockText());
                } catch (Throwable ignored) {
                }
                ui.postDelayed(this, 500);
            }
        }, 500);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ================= 结算 =================

    private void showGameOver() {
        if (overShown) return;
        overShown = true;
        recordGame();
        final FrameLayout dim = new FrameLayout(this);
        dim.setBackgroundColor(0x66000000);
        dim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                root.removeView(dim);
            }
        });
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Theme.dp(22), Theme.dp(24), Theme.dp(22), Theme.dp(18));
        card.setBackground(theme.cardDrawable(24, false));
        card.setElevation(Theme.dpf(10));
        TextView t = text(engine.maxTile() >= engine.target ? "达成目标" : "没有可合并的方块了", 18f, theme.ink(), true);
        TextView s = text("得分 " + engine.score + " · 步数 " + engine.moves + " · 用时 " + engine.clockText(), 12.5f, theme.ink2(), false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(6);
        TextView again = pillButton("再来一局", true);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                root.removeView(dim);
                newGame();
            }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(46));
        ap.topMargin = Theme.dp(16);
        card.addView(t);
        card.addView(s, sp);
        card.addView(again, ap);

        FrameLayout wrap = new FrameLayout(this);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                Math.min(screenW() - Theme.dp(60), Theme.dp(320)), ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        wrap.addView(card, clp);
        dim.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(dim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ================= 面板 =================

    private LinearLayout openSheet(String title) {
        closeSheet();
        overlay.setVisibility(View.VISIBLE);
        overlay.removeAllViews();

        View dim = new View(this);
        dim.setBackgroundColor(0x66000000);
        dim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSheet();
            }
        });
        overlay.addView(dim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout holder = new FrameLayout(this);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.BOTTOM;
        hp.leftMargin = Theme.dp(10);
        hp.rightMargin = Theme.dp(10);
        hp.bottomMargin = Theme.dp(10);
        overlay.addView(holder, hp);

        ScrollView sv = new Widgets.MaxScroll(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setBackground(sheetBackground());
        sv.setElevation(Theme.dpf(12));
        sheetCard = sv;

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Theme.dp(18), Theme.dp(16), Theme.dp(18), Theme.dp(18));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = text(title, 20f, theme.ink(), true);
        headRow.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = text("✕", 15f, theme.ink2(), false);
        close.setGravity(Gravity.CENTER);
        close.setBackground(theme.solid(18, Theme.withAlpha(theme.ink(), 0.07f)));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeSheet();
            }
        });
        headRow.addView(close, new LinearLayout.LayoutParams(Theme.dp(36), Theme.dp(36)));
        content.addView(headRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sv.addView(content);
        holder.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sheetView = overlay;
        // 弹入动画
        sv.setTranslationY(Theme.dpf(56));
        sv.animate().translationY(0).setDuration(180).start();
        return content;
    }

    private GradientDrawable sheetBackground() {
        GradientDrawable d = new GradientDrawable();
        int surface;
        if (!theme.isGlass()) {
            surface = theme.card();
        } else {
            // 没有实时模糊，弹层用接近不透明的底色，避免背后内容透上来
            int base = theme.hasDarkBg()
                    ? Theme.mix(theme.bg(), 0xFF171B24, 0.90f)
                    : Theme.mix(theme.bg(), 0xFFFFFFFF, 0.90f);
            surface = base; // 不透明：没有实时模糊时，透上来反而更脏
        }
        d.setColor(surface);
        float r = Theme.dpf(26);
        d.setCornerRadii(new float[]{r, r, r, r, r, r, r, r});
        return d;
    }

    private void closeSheet() {
        overlay.removeAllViews();
        overlay.setVisibility(View.GONE);
        sheetView = null;
    }

    private TextView section(String s) {
        TextView tv = text(s, 11.5f, theme.ink3(), false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Theme.dp(16);
        lp.bottomMargin = Theme.dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(Theme.withAlpha(theme.ink(), 0.08f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(1)));
        lp.topMargin = Theme.dp(10);
        lp.bottomMargin = Theme.dp(10);
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout statBox(String label, String value) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(0, Theme.dp(10), 0, Theme.dp(10));
        box.setBackground(theme.solid(14, Theme.withAlpha(theme.isGlass() ? 0xFFFFFFFF : theme.cell(), 0.7f)));
        TextView v = text(value, 16f, theme.ink(), true);
        TextView l = text(label, 10.5f, theme.ink3(), false);
        box.addView(v);
        box.addView(l);
        return box;
    }

    private void openStats() {
        LinearLayout c = openSheet("统计");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Theme.dp(12);
        String[][] data = {
                {"步数", String.valueOf(engine.moves)},
                {"最大块", String.valueOf(engine.maxTile())},
                {"用时", engine.clockText()},
                {"分数", String.valueOf(engine.score)},
        };
        for (int i = 0; i < data.length; i++) {
            LinearLayout box = statBox(data[i][0], data[i][1]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = i < data.length - 1 ? Theme.dp(8) : 0;
            row.addView(box, lp);
        }
        c.addView(row, rp);

        c.addView(section("本局分数曲线"));
        Widgets.ChartView chart = new Widgets.ChartView(this);
        chart.setData(engine.curve, theme.brand(), Theme.withAlpha(theme.ink(), 0.10f));
        chart.setBackground(theme.solid(16, Theme.withAlpha(theme.isGlass() ? 0xFFFFFFFF : theme.cell(), 0.55f)));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(132));
        c.addView(chart, cp);

        c.addView(section("历史对局"));
        String hist = sp.getString("history", "");
        if (hist.isEmpty()) {
            c.addView(text("还没有打完的局。填满或到目标后会记在这里。", 12.5f, theme.ink3(), false));
        } else {
            String[] lines = hist.split("\n");
            for (int i = 0; i < Math.min(lines.length, 8); i++) {
                String[] parts = lines[i].split("\\|");
                LinearLayout item = new LinearLayout(this);
                item.setOrientation(LinearLayout.HORIZONTAL);
                item.setPadding(0, Theme.dp(8), 0, Theme.dp(8));
                TextView a = text(parts.length > 3 ? parts[3] : "", 12f, theme.ink2(), false);
                TextView b = text(parts.length > 0 ? parts[0] + " 分" : "", 12f, theme.ink(), true);
                item.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                item.addView(b);
                c.addView(item);
                c.addView(divider());
            }
        }
    }

    private void openDaily() {
        final LinearLayout c = openSheet("每日挑战");
        String key = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String d = sp.getString("daily_" + key, "0|0|0");
        String[] dp = d.split("\\|");
        TextView day = text(key + " · 4×4 · 目标 2048", 12f, theme.ink3(), false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Theme.dp(10);
        c.addView(day, dlp);

        TextView big = text(dp.length > 0 && !dp[0].equals("0") ? dp[0] : "—", 40f, theme.ink(), true);
        c.addView(big, dlp);
        TextView info = text("今日最高 · 已玩 " + (dp.length > 1 ? dp[1] : "0") + " 次 · 最大 "
                + (dp.length > 2 && !dp[2].equals("0") ? dp[2] : "—"), 12f, theme.ink2(), false);
        c.addView(info, dlp);
        TextView seed = text("种子 " + Long.toHexString(Engine.hash(key)).toUpperCase(Locale.US), 11f, theme.ink3(), false);
        c.addView(seed, dlp);

        TextView start = pillButton(dp.length > 1 && !dp[1].equals("0") ? "重开今日挑战" : "开始今日挑战", true);
        start.setGravity(Gravity.CENTER);
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String key2 = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
                stopAi();
                recorded = false;
                overShown = false;
                engine.newDaily(4, 2048, key2);
                bumpDailyPlays(key2);
                board.bind(engine, theme, new BoardView.Listener() {
                    @Override
                    public void onMove(int dir) {
                        doMove(dir);
                    }
                });
                board.refresh();
                updateHud();
                sizeSeg.setSelected(1, false);
                closeSheet();
                toast("每日挑战开始");
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(48));
        sp.topMargin = Theme.dp(16);
        c.addView(start, sp);
        c.addView(text("同一天所有人拿到同一套出块序列；当日不能撤销。", 11.5f, theme.ink3(), false), dlp);
    }

    private void openAi() {
        LinearLayout c = openSheet("AI 演示");
        c.addView(text("expectimax 自动打，前瞻 2–4 层，按估算时间随时收手。", 12.5f, theme.ink2(), false));
        c.addView(section("每步间隔"));
        final TextView val = text(aiSpeed + "ms", 12.5f, theme.ink2(), false);
        SeekBar bar = new SeekBar(this);
        bar.setMax(540);
        bar.setProgress(Math.max(0, aiSpeed - 60));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                aiSpeed = 60 + p;
                val.setText(aiSpeed + "ms");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        c.addView(bar);
        c.addView(val);
        final TextView status = text(aiOn ? "演示中…" : "还没有开始", 12f, theme.ink3(), false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Theme.dp(10);
        c.addView(status, sp);
        final TextView run = pillButton(aiOn ? "停止演示" : "开始演示", true);
        run.setGravity(Gravity.CENTER);
        run.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (aiOn) {
                    stopAi();
                    run.setText("开始演示");
                    status.setText("已停止");
                } else {
                    startAi();
                    run.setText("停止演示");
                    status.setText("演示中…");
                }
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(48));
        rp.topMargin = Theme.dp(14);
        c.addView(run, rp);
    }

    // ================= 设置 =================

    private void openSettings() {
        LinearLayout c = openSheet("设置");

        c.addView(section("外观"));
        final Widgets.SegView seg = new Widgets.SegView(this, new String[]{"鸿蒙风格", "液态玻璃"}, theme.brand(), 22);
        // 弹层底色是白的，给分段控件垫一条浅色轨道，未选项才不会"飘"在白纸上
        android.graphics.drawable.GradientDrawable track = new android.graphics.drawable.GradientDrawable();
        track.setColor(theme.cell());
        track.setCornerRadius(Theme.dpf(22));
        seg.setBackground(track);
        seg.setSelected(theme.skin == Theme.GLASS ? 1 : 0, false);
        seg.setOnPick(new Widgets.SegView.OnPick() {
            @Override
            public void onPick(int i) {
                theme.skin = i == 1 ? Theme.GLASS : Theme.HOS;
                savePrefs();
                rebuildTheme();
                openSettings();
            }
        });
        c.addView(seg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(46)));

        c.addView(section("背景色"));
        c.addView(colorRow());

        c.addView(section("玻璃浓度（液态玻璃）"));
        if (!theme.isGlass()) {
            TextView tip = text("切到「液态玻璃」后这里可以实时拖动，控制卡片与棋盘的透明程度。", 11f, theme.ink3(), false);
            c.addView(tip);
        }
        final TextView gv = text(theme.glassPct + "%", 12.5f, theme.ink2(), false);
        SeekBar gb = new SeekBar(this);
        gb.setMax(100);
        gb.setProgress(theme.glassPct);
        gb.setProgressTintList(android.content.res.ColorStateList.valueOf(theme.brand()));
        gb.setThumbTintList(android.content.res.ColorStateList.valueOf(theme.brand()));
        gb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(theme.stroke()));
        gb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                theme.glassPct = p;
                gv.setText(p + "%");
                if (fromUser) applyGlassLive();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                savePrefs();
            }
        });
        c.addView(gb);
        c.addView(gv);

        c.addView(section("目标值"));
        c.addView(targetRow());

        c.addView(section("撤销次数"));
        c.addView(undoRow());

        c.addView(divider());
        c.addView(switchRow("连击倍率", "连续有合并的步数会累积倍率（最高 ×2.0），空推清零", engine.comboOn,
                new Widgets.PillSwitch.OnChange() {
                    @Override
                    public void onChange(boolean v) {
                        engine.comboOn = v;
                        savePrefs();
                        updateHud();
                    }
                }));
        c.addView(switchRow("震动", "合并与撤销时轻微震动", sp.getBoolean("haptic", true),
                new Widgets.PillSwitch.OnChange() {
                    @Override
                    public void onChange(boolean v) {
                        sp.edit().putBoolean("haptic", v).apply();
                    }
                }));

        c.addView(section("设备"));
        c.addView(kv("屏幕刷新率", refreshRate() + " Hz"));
        c.addView(kv("渲染", "原生 Canvas（硬件加速）"));

        c.addView(section("危险操作"));
        TextView reset = pillButton("清空所有数据", false);
        reset.setGravity(Gravity.CENTER);
        reset.setTextColor(0xFFE5484D);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sp.edit().clear().apply();
                theme.skin = Theme.HOS;
                theme.glassPct = 46;
                theme.customBg = -1;
                engine.undoLimit = 3;
                engine.comboOn = false;
                engine.best = 0;
                engine.target = 2048;
                engine.size = 4;
                engine.newGame(4, 2048, Engine.MODE_CLASSIC);
                rebuildTheme();
                closeSheet();
                toast("已清空");
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(46));
        rp.topMargin = Theme.dp(8);
        c.addView(reset, rp);
    }

    private String refreshRate() {
        try {
            float r = getWindowManager().getDefaultDisplay().getRefreshRate();
            if (r < 30 || r > 240) r = 60;
            return String.format(Locale.US, "%.0f", r);
        } catch (Throwable t) {
            return "60";
        }
    }

    private LinearLayout kv(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Theme.dp(8), 0, Theme.dp(8));
        TextView a = text(k, 12.5f, theme.ink2(), false);
        TextView b = text(v, 12.5f, theme.ink(), false);
        row.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(b);
        return row;
    }

    private LinearLayout switchRow(String title, String desc, boolean checked, final Widgets.PillSwitch.OnChange cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Theme.dp(10), 0, Theme.dp(10));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 13.5f, theme.ink(), false));
        TextView d = text(desc, 10.5f, theme.ink3(), false);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.topMargin = Theme.dp(2);
        texts.addView(d, dp);
        final Widgets.PillSwitch sw = new Widgets.PillSwitch(this);
        sw.setColors(theme.brand(), Theme.withAlpha(theme.ink3(), 0.35f));
        sw.setChecked(checked);
        sw.onChange = new Widgets.PillSwitch.OnChange() {
            @Override
            public void onChange(boolean v) {
                cb.onChange(v);
            }
        };
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(sw);
        return row;
    }

    private LinearLayout colorRow() {
        final int[] colors = {-1, 0xFFF1F3F5, 0xFFFFF6E9, 0xFFE8F7F1, 0xFFE9F0FF, 0xFFFBEAF2, 0xFF14171F};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Theme.dp(4), 0, Theme.dp(4));
        for (int i = 0; i < colors.length; i++) {
            final int col = colors[i];
            FrameLayout wrap = new FrameLayout(this);
            View dot = new View(this);
            // 浅色底在白弹层上几乎看不见，统一描一圈淡边
            GradientDrawable dg;
            if (col == -1) {
                dg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xFFEFF2FA, 0xFFFFD9E8});
            } else {
                dg = new GradientDrawable();
                dg.setColor(col);
            }
            dg.setCornerRadius(Theme.dpf(15));
            dg.setStroke(Theme.dp(1), Theme.withAlpha(theme.ink(), 0.14f));
            dot.setBackground(dg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Theme.dp(30), Theme.dp(30));
            dlp.gravity = Gravity.CENTER;
            wrap.addView(dot, dlp);
            if (theme.customBg == col) {
                View ring = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setColor(0x00000000);
                g.setCornerRadius(Theme.dpf(18));
                g.setStroke(Theme.dp(2), theme.brand());
                ring.setBackground(g);
                wrap.addView(ring, new FrameLayout.LayoutParams(Theme.dp(38), Theme.dp(38)));
            }
            wrap.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    theme.customBg = col;
                    savePrefs();
                    rebuildTheme();
                    openSettings();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Theme.dp(40), 1f);
            row.addView(wrap, lp);
        }
        return row;
    }

    private LinearLayout targetRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final int[] targets = {512, 1024, 2048, 4096, 8192};
        for (int i = 0; i < targets.length; i++) {
            final int t = targets[i];
            TextView chip = text(String.valueOf(t), 11.5f, engine.target == t ? 0xFFFFFFFF : theme.ink2(), false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(engine.target == t ? theme.solid(14, theme.brand())
                    : theme.solid(14, Theme.withAlpha(theme.ink(), 0.06f)));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    engine.target = t;
                    savePrefs();
                    closeSheet();
                    openSettings();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Theme.dp(36), 1f);
            lp.rightMargin = i < targets.length - 1 ? Theme.dp(6) : 0;
            row.addView(chip, lp);
        }
        return row;
    }

    private LinearLayout undoRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final int[] vals = {0, 3, 5, -1};
        final String[] names = {"禁用", "3 次", "5 次", "无限"};
        for (int i = 0; i < vals.length; i++) {
            final int v = vals[i];
            boolean sel = classicUndoLimit == v;
            TextView chip = text(names[i], 12f, sel ? 0xFFFFFFFF : theme.ink2(), false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(sel ? theme.solid(14, theme.brand())
                    : theme.solid(14, Theme.withAlpha(theme.ink(), 0.06f)));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    engine.undoLimit = v;
                    classicUndoLimit = v;
                    if (engine.mode == Engine.MODE_DAILY) engine.undoLimit = 0;
                    savePrefs();
                    updateHud();
                    closeSheet();
                    openSettings();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Theme.dp(38), 1f);
            lp.rightMargin = i < vals.length - 1 ? Theme.dp(6) : 0;
            row.addView(chip, lp);
        }
        return row;
    }

    /** 换肤/换背景后整体重建，保证所有颜色同步 */
    private void rebuildTheme() {
        stopAi();
        buildUi();
        board.bind(engine, theme, new BoardView.Listener() {
            @Override
            public void onMove(int dir) {
                doMove(dir);
            }
        });
        board.refresh();
        updateHud();
        hideBars();
        toast(theme.skin == Theme.GLASS ? "液态玻璃" : "鸿蒙风格");
    }

    /** 只调玻璃浓度时轻量刷新，不重建视图，滑块可以一直拖着看效果 */
    private void applyGlassLive() {
        if (root == null) return;
        root.setBackground(theme.bgDrawable());
        if (backdrop != null) backdrop.invalidate();
        if (board != null) board.invalidate();
        if (card1 != null) card1.setBackground(theme.cardDrawable(18, false));
        if (card2 != null) card2.setBackground(theme.cardDrawable(18, false));
        if (dock != null) dock.setBackground(theme.cardDrawable(22, true));
        if (sheetCard != null) sheetCard.setBackground(sheetBackground());
    }

    // ================= AI =================

    private final Runnable aiTick = new Runnable() {
        @Override
        public void run() {
            aiStep();
        }
    };

    private void startAi() {
        if (aiOn) return;
        aiOn = true;
        aiStep();
    }

    private void stopAi() {
        aiOn = false;
        animating = false;
        ui.removeCallbacksAndMessages(null);
        startClock();
    }

    private void aiStep() {
        if (!aiOn) return;
        if (engine.over) {
            aiOn = false;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    showGameOver();
                }
            }, 240);
            return;
        }
        if (animating) {
            ui.postDelayed(aiTick, 40);
            return;
        }
        // 搜索放到后台线程，主线程保持高刷流畅
        final int[][] snap = Engine.copy(engine.grid);
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                final int dir = Ai.best(snap, 50);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!aiOn) return;
                        doMove(dir);
                        ui.postDelayed(aiTick, aiSpeed);
                    }
                });
            }
        }, "ai-search");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }
}