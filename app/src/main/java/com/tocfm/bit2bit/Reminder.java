package com.tocfm.bit2bit;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.time.ZonedDateTime;

/**
 * Shows the weekly weigh-in reminder. One alarm is set at a time: when it goes off, it sets the
 * next one. Android forgets alarms on restart and update, so those set it again too.
 */
public class Reminder extends BroadcastReceiver {
    private static final String FIRE = "com.tocfm.bit2bit.WEIGH_IN";
    private static final String CHANNEL = "weigh_in";
    private static final int ID = 1;

    @Override
    public void onReceive(Context context, Intent intent) {
        SharedPreferences p = prefs(context);
        if (FIRE.equals(intent.getAction()) && p.getBoolean("on", false)
                && LocalDate.now().toEpochDay() >= p.getLong("due", 0)) {
            show(context);
        }
        schedule(context);
        BoardWidget.refresh(context);
    }

    /** Called by the app whenever the plan changes or a weigh-in is saved. */
    static void set(Context context, boolean on, long due, int weekday, int hour, int minute) {
        prefs(context).edit().putBoolean("on", on).putLong("due", due).putInt("weekday", weekday)
                .putInt("hour", hour).putInt("minute", minute).apply();
        if (!on || due > LocalDate.now().toEpochDay()) {
            context.getSystemService(NotificationManager.class).cancel(ID); // already weighed in
        }
        schedule(context);
    }

    /** False if notifications are off for the whole app, or for this kind of reminder. */
    static boolean allowed(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    private static void schedule(Context context) {
        SharedPreferences p = prefs(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        PendingIntent fire = PendingIntent.getBroadcast(context, 0,
                new Intent(context, Reminder.class).setAction(FIRE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (!p.getBoolean("on", false)) {
            alarms.cancel(fire);
            return;
        }
        ZonedDateTime at = ReminderTime.next(ZonedDateTime.now(), p.getLong("due", 0),
                p.getInt("weekday", 0), p.getInt("hour", 7), p.getInt("minute", 0));
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), fire);
    }

    /** Also used by the test button in the app's settings. */
    static void show(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // Shown instead on a lock screen that hides private notifications.
        Notification discreet = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(context.getString(R.string.reminder_discreet)).build();
        manager.notify(ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(0xFFFF7657)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(context.getString(R.string.reminder_text))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(discreet)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("reminder", Context.MODE_PRIVATE);
    }
}
