package com.tocfm.bit2bit;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * Shows the bundled page and gives it three things a page can't do alone: storage that
 * lasts, Android's Save and Open windows, and the size of the system bars.
 * The app has no internet permission, so nothing it stores can leave the phone by itself.
 */
public class MainActivity extends Activity {
    private static final int SAVE = 1;
    private static final int OPEN = 2;
    private static final int NOTIFY = 3;
    private static final int AUTO = 4;
    private static final int MAX_BACKUP = 5 * 1024 * 1024;

    private WebView web;
    private boolean ready;
    private int top;
    private int bottom;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            View decor = window.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }

        final FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setTextZoom(100);
        web.getSettings().setAllowContentAccess(false);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true; // the app is one page and never goes anywhere else
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                ready = true;
                sendInsets();
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                readInsets(root, insets);
                return insets;
            }
        });
        setContentView(root);
        AutoBackup.listener = new Runnable() {
            @Override
            public void run() {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        js("__auto()");
                    }
                });
            }
        };
        AutoBackup.retry(getApplicationContext());
        web.loadUrl("file:///android_asset/index.html");
    }

    @SuppressWarnings("deprecation")
    private void readInsets(View root, WindowInsets insets) {
        int left, right, bars, keyboard;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets b = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            left = b.left;
            top = b.top;
            right = b.right;
            bars = b.bottom;
            keyboard = insets.isVisible(WindowInsets.Type.ime())
                    ? insets.getInsets(WindowInsets.Type.ime()).bottom : 0;
        } else {
            left = insets.getSystemWindowInsetLeft();
            top = insets.getSystemWindowInsetTop();
            right = insets.getSystemWindowInsetRight();
            bars = insets.getStableInsetBottom();
            int all = insets.getSystemWindowInsetBottom();
            keyboard = all > bars ? all : 0;
        }
        bottom = keyboard > 0 ? 0 : bars;
        root.setPadding(left, 0, right, keyboard);
        sendInsets();
    }

    @SuppressWarnings("deprecation")
    private void setBarIcons(boolean dark) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                int both = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(dark ? 0 : both, both);
            }
        } else {
            View decor = getWindow().getDecorView();
            int both = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            int now = decor.getSystemUiVisibility();
            decor.setSystemUiVisibility(dark ? now & ~both : now | both);
        }
    }

    private void sendInsets() {
        float d = getResources().getDisplayMetrics().density;
        js("__insets(" + Math.round(top / d) + "," + Math.round(bottom / d) + ")");
    }

    private void js(String code) {
        if (ready && web != null) {
            web.evaluateJavascript("window." + code, null);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        js("__resume()"); // refreshes "today" when the app is reopened on another day
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        AutoBackup.listener = null;
        WebView w = web;
        web = null;
        ((FrameLayout) w.getParent()).removeView(w);
        w.destroy();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.__back()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String closedSomething) {
                if (!"true".equals(closedSomething)) {
                    finish();
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        File waiting = new File(getCacheDir(), "export");
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == SAVE) {
            if (uri != null) {
                boolean ok = false;
                try (InputStream in = new FileInputStream(waiting);
                     OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(readAll(in));
                    ok = true;
                } catch (IOException | RuntimeException e) {
                    ok = false;
                }
                js("__saved(" + ok + ")");
            }
            waiting.delete();
        } else if (request == AUTO && uri != null) {
            js("__autoPicked(" + AutoBackup.start(getApplicationContext(), uri) + ")");
        } else if (request == OPEN && uri != null) {
            String text = "";
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                text = new String(readAll(in), StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException e) {
                text = "";
            }
            js("__restore(" + JSONObject.quote(text) + ")");
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        super.onRequestPermissionsResult(request, names, results);
        js("__resume()");
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BACKUP) {
                throw new IOException("too large");
            }
        }
        return out.toByteArray();
    }

    /** What the page can call as window.Native. */
    private final class Bridge {
        @JavascriptInterface
        public String load() {
            return getSharedPreferences("log", Context.MODE_PRIVATE).getString("state", null);
        }

        @JavascriptInterface
        public boolean save(String json) {
            boolean ok = getSharedPreferences("log", Context.MODE_PRIVATE)
                    .edit().putString("state", json).commit();
            AutoBackup.changed(getApplicationContext());
            return ok;
        }

        /** Lets the person pick, once, where automatic backups go. */
        @JavascriptInterface
        public void autoPick() {
            pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "bit-by-bit-auto-backup.json")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), AUTO);
        }

        @JavascriptInterface
        public void autoStop() {
            AutoBackup.stop(getApplicationContext());
        }

        @JavascriptInterface
        public String autoStatus() {
            return AutoBackup.status(getApplicationContext());
        }

        @JavascriptInterface
        public void widget(String png, String lost, int due, boolean dark) {
            BoardWidget.save(getApplicationContext(), png, lost, due, dark);
        }

        /** Shows Android's own prompt to add the widget. False if this home screen has none. */
        @JavascriptInterface
        public boolean addWidget() {
            AppWidgetManager widgets = getSystemService(AppWidgetManager.class);
            return widgets.isRequestPinAppWidgetSupported() && widgets.requestPinAppWidget(
                    new ComponentName(getApplicationContext(), BoardWidget.class), null, null);
        }

        /** Sets the weekly reminder. due is the day of the next weigh-in, counted from 1 Jan 1970. */
        @JavascriptInterface
        public void remind(boolean on, int due, int weekday, int hour, int minute) {
            Reminder.set(getApplicationContext(), on, due, weekday, hour, minute);
        }

        @JavascriptInterface
        public boolean canNotify() {
            return Reminder.allowed(getApplicationContext());
        }

        @JavascriptInterface
        public void testReminder() {
            Reminder.show(getApplicationContext());
        }

        @JavascriptInterface
        public boolean askedToNotify() {
            return getPreferences(Context.MODE_PRIVATE).getBoolean("asked", false);
        }

        /** Asks once with Android's own prompt. After that, only the settings screen can allow it. */
        @JavascriptInterface
        public void askToNotify() {
            final boolean prompt = Build.VERSION.SDK_INT >= 33 && !askedToNotify();
            getPreferences(Context.MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (prompt) {
                        requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, NOTIFY);
                    } else {
                        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    }
                }
            });
        }

        /** Picks light or dark clock and battery icons to suit the look chosen in the app. */
        @JavascriptInterface
        public void bars(final boolean dark) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    setBarIcons(dark);
                }
            });
        }

        @JavascriptInterface
        public void saveFile(String name, String type, String text) {
            try (OutputStream out = new FileOutputStream(new File(getCacheDir(), "export"))) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                tell("__saved(false)");
                return;
            }
            pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(type)
                    .putExtra(Intent.EXTRA_TITLE, name), SAVE);
        }

        @JavascriptInterface
        public void openBackup() {
            pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN);
        }

        private void pick(final Intent intent, final int code) {
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivityForResult(intent, code);
                    } catch (RuntimeException e) {
                        js("__saved(false)");
                    }
                }
            });
        }

        private void tell(final String code) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    js(code);
                }
            });
        }
    }
}
