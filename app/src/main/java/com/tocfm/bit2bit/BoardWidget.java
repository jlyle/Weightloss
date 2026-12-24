package com.tocfm.bit2bit;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.view.View;
import android.widget.RemoteViews;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** The home screen widget. The app draws the board and hands over the picture, so both always match. */
public class BoardWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        manager.updateAppWidget(ids, build(context));
    }

    static void save(Context context, String png, String lost, long due, boolean dark) {
        try (FileOutputStream out = new FileOutputStream(picture(context))) {
            out.write(Base64.decode(png, Base64.DEFAULT));
        } catch (IOException | IllegalArgumentException e) {
            return;
        }
        prefs(context).edit().putString("lost", lost).putLong("due", due).putBoolean("dark", dark).apply();
        refresh(context);
    }

    static void refresh(Context context) {
        AppWidgetManager.getInstance(context)
                .updateAppWidget(new ComponentName(context, BoardWidget.class), build(context));
    }

    private static RemoteViews build(Context context) {
        SharedPreferences p = prefs(context);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 1,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        boolean dark = p.getBoolean("dark", false);
        int ink = dark ? 0xFFFFFFFF : 0xFF241C55;
        views.setInt(R.id.widget, "setBackgroundResource", dark ? R.drawable.widget_dark : R.drawable.widget_light);
        views.setTextColor(R.id.widget_lost, ink);
        views.setTextColor(R.id.widget_next, ink);
        Bitmap board = p.contains("lost") ? BitmapFactory.decodeFile(picture(context).getPath()) : null;
        if (board == null) {
            views.setTextViewText(R.id.widget_lost, context.getString(R.string.widget_empty));
            views.setTextViewText(R.id.widget_next, "");
            views.setViewVisibility(R.id.widget_board, View.GONE);
            return views;
        }
        views.setViewVisibility(R.id.widget_board, View.VISIBLE);
        views.setImageViewBitmap(R.id.widget_board, board);
        views.setTextViewText(R.id.widget_lost, p.getString("lost", ""));
        views.setTextViewText(R.id.widget_next, next(LocalDate.now(), p.getLong("due", 0)));
        return views;
    }

    /** A missed weigh-in stays open for three days, as in the app. */
    static String next(LocalDate today, long dueDay) {
        LocalDate due = LocalDate.ofEpochDay(dueDay);
        while (today.toEpochDay() - due.toEpochDay() > 3) {
            due = due.plusDays(7);
        }
        if (due.equals(today)) {
            return "Weigh-in day";
        }
        return due.isBefore(today) ? "Weigh-in is open"
                : "Weigh in " + due.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US));
    }

    private static File picture(Context context) {
        return new File(context.getFilesDir(), "board.png");
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }
}
