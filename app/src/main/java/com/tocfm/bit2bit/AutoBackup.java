package com.tocfm.bit2bit;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Rewrites one backup file, in a place the person picked, whenever the data changes. The place can
 * be a cloud app such as Google Drive, which then does the uploading: this app stays offline.
 * If a write fails, it is tried again at the next change or the next time the app opens.
 */
final class AutoBackup {
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor();
    private static final int GRANT =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static ScheduledFuture<?> waiting;
    /** Told after each write, so the settings screen can show the result. */
    static volatile Runnable listener;

    private AutoBackup() {}

    /** Starts backing up to a file the person just created. False if that place won't allow it. */
    static boolean start(Context context, Uri uri) {
        try {
            context.getContentResolver().takePersistableUriPermission(uri, GRANT);
        } catch (SecurityException e) {
            return false;
        }
        String old = prefs(context).getString("uri", null);
        if (old != null && !old.equals(uri.toString())) {
            release(context, old);
        }
        prefs(context).edit().clear().putString("uri", uri.toString()).putString("name", name(context, uri))
                .putBoolean("dirty", true).apply();
        run(context, 0);
        return true;
    }

    static void stop(Context context) {
        String old = prefs(context).getString("uri", null);
        prefs(context).edit().clear().apply();
        if (old != null) {
            release(context, old);
        }
    }

    static void changed(Context context) {
        if (prefs(context).contains("uri")) {
            prefs(context).edit().putBoolean("dirty", true).apply();
            run(context, 1500); // several quick changes become one write
        }
    }

    static void retry(Context context) {
        if (prefs(context).contains("uri") && prefs(context).getBoolean("dirty", false)) {
            run(context, 0);
        }
    }

    static String status(Context context) {
        SharedPreferences p = prefs(context);
        try {
            return new JSONObject().put("on", p.contains("uri")).put("name", p.getString("name", ""))
                    .put("at", p.getLong("at", 0)).put("failed", p.getBoolean("failed", false)).toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    private static synchronized void run(final Context context, long delay) {
        if (waiting != null) {
            waiting.cancel(false);
        }
        waiting = WORKER.schedule(new Runnable() {
            @Override
            public void run() {
                write(context);
            }
        }, delay, TimeUnit.MILLISECONDS);
    }

    private static void write(Context context) {
        SharedPreferences p = prefs(context);
        String uri = p.getString("uri", null);
        String state = context.getSharedPreferences("log", Context.MODE_PRIVATE).getString("state", null);
        if (uri == null || state == null || state.isEmpty()) {
            return; // never replace a good backup with nothing
        }
        p.edit().putBoolean("dirty", false).apply();
        boolean ok = false;
        try (OutputStream out = context.getContentResolver().openOutputStream(Uri.parse(uri), "wt")) {
            if (out != null) {
                out.write(state.getBytes(StandardCharsets.UTF_8));
                out.flush();
                ok = true;
            }
        } catch (IOException | RuntimeException e) {
            ok = false;
        }
        if (uri.equals(p.getString("uri", null))) {
            SharedPreferences.Editor e = p.edit().putBoolean("failed", !ok);
            if (ok) {
                e.putLong("at", System.currentTimeMillis());
            } else {
                e.putBoolean("dirty", true);
            }
            e.apply();
        }
        Runnable told = listener;
        if (told != null) {
            told.run();
        }
    }

    private static void release(Context context, String uri) {
        try {
            context.getContentResolver().releasePersistableUriPermission(Uri.parse(uri), GRANT);
        } catch (SecurityException e) {
            // It was already gone.
        }
    }

    private static String name(Context context, Uri uri) {
        try (Cursor c = context.getContentResolver().query(uri,
                new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) {
                return c.getString(0);
            }
        } catch (RuntimeException e) {
            // Some places don't give a name.
        }
        return "";
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("autobackup", Context.MODE_PRIVATE);
    }
}
