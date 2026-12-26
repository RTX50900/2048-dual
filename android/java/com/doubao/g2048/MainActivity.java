package com.doubao.g2048;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String TAG = "g2048";
    private static final String HOME = "file:///android_asset/www/index.html";

    private FrameLayout root;
    private WebView web;
    private View splash;
    private long lastBackAt = 0L;
    private boolean pageReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            build();
        } catch (Throwable t) {
            Log.e(TAG, "onCreate failed", t);
            showFatal("启动失败", Log.getStackTraceString(t));
        }
    }

    private void build() {
        Window w = getWindow();
        w.setBackgroundDrawableResource(R.color.window_bg);
        hideBars();

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF1F3F5);

        web = new WebView(this);
        web.setBackgroundColor(0xFFF1F3F5);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return true;
            }
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadsImagesAutomatically(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                hideSplash();
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                showFatal("页面加载失败", errorCode + " " + description + "\n" + failingUrl);
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(this), "Android");

        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 原生启动页：盖在 WebView 上，页面绘制完成后移除
        splash = buildSplash();
        root.addView(splash, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        web.loadUrl(HOME);

        // 页面 6 秒还没好也要收掉启动页，避免一直挡着
        root.postDelayed(new Runnable() {
            @Override
            public void run() {
                hideSplash();
            }
        }, 6000);
    }

    private View buildSplash() {
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xFFF1F3F5);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.splash_logo);
        int size = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 96, getResources().getDisplayMetrics());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.gravity = Gravity.CENTER;
        box.addView(logo, lp);
        return box;
    }

    private void hideSplash() {
        try {
            if (splash != null && splash.getParent() != null) {
                root.removeView(splash);
            }
            splash = null;
        } catch (Throwable ignored) {
        }
    }

    private void hideBars() {
        try {
            Window w = getWindow();
            View dv = w.getDecorView();
            dv.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_FULLSCREEN);
        } catch (Throwable ignored) {
        }
    }

    private void showFatal(String title, String detail) {
        try {
            hideSplash();
            ScrollView sv = new ScrollView(this);
            sv.setBackgroundColor(0xFF0E1116);
            TextView tv = new TextView(this);
            tv.setText(title + "\n\n" + detail);
            tv.setTextColor(0xFFE8EDF5);
            tv.setTextSize(12f);
            tv.setPadding(40, 60, 40, 60);
            tv.setTextIsSelectable(true);
            sv.addView(tv);
            setContentView(sv);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
            web.evaluateJavascript("window.__onResume&&window.__onResume()", null);
        }
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.evaluateJavascript("window.__onPause&&window.__onPause()", null);
            web.onPause();
        }
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        try {
            web.evaluateJavascript(
                    "(function(){try{return !!(window.__onBack&&window.__onBack())}catch(e){return false}})()",
                    new ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            if (!"true".equals(value)) {
                                long now = System.currentTimeMillis();
                                if (now - lastBackAt < 2000) {
                                    finish();
                                } else {
                                    lastBackAt = now;
                                    Toast.makeText(MainActivity.this, "再按一次退出", Toast.LENGTH_SHORT).show();
                                }
                            }
                        }
                    });
        } catch (Throwable t) {
            super.onBackPressed();
        }
    }

    private void buzz(int ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            int d = Math.max(4, Math.min(ms, 60));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(d, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(d);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 与网页通信；必须是 public static，避免反射访问内部类失败 */
    public static class Bridge {
        private final MainActivity act;

        Bridge(MainActivity a) {
            this.act = a;
        }

        @JavascriptInterface
        public void vibrate(int ms) {
            act.buzz(ms);
        }

        @JavascriptInterface
        public double refreshRate() {
            try {
                Display d = act.getWindowManager().getDefaultDisplay();
                double r = d.getRefreshRate();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Display.Mode m = d.getMode();
                    if (m != null) r = Math.max(r, m.getRefreshRate());
                }
                return r;
            } catch (Throwable t) {
                return 60.0;
            }
        }

        @JavascriptInterface
        public int sdk() {
            return Build.VERSION.SDK_INT;
        }

        @JavascriptInterface
        public String platform() {
            return "android";
        }

        @JavascriptInterface
        public String version() {
            return "1.0.1";
        }

        @JavascriptInterface
        public void setChrome(final String color, final boolean lightBg) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        int c = Color.parseColor(color);
                        Window w = act.getWindow();
                        w.setNavigationBarColor(c);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void toast(final String msg) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void keepAwake(final boolean on) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (on) act.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        else act.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void fatal(final String title, final String detail) {
            act.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    act.showFatal(title, detail);
                }
            });
        }
    }
}