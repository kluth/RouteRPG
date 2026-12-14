package app.kiloquest.wear;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

public final class PauseReminder extends BroadcastReceiver {
    static final String STORE = "local_pause";
    static final String END = "end";
    static final String BREAK = "break";
    static final String ALERTS = "alerts";
    private static final String DUE = "app.kiloquest.wear.REMINDER_DUE";
    static final String CHANNEL = "travel_break";
    private static final int NOTIFICATION_ID = 101;

    static boolean hasRuntimePermission(Context ctx) {
        return Build.VERSION.SDK_INT < 33
            || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    static ReminderAvailability availability(Context ctx) {
        NotificationManager manager = ctx.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return ReminderAvailability.resolve(hasRuntimePermission(ctx) && manager.areNotificationsEnabled(),
            channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static boolean canNotify(Context ctx) {
        return availability(ctx) == ReminderAvailability.AVAILABLE;
    }

    private static PendingIntent alarm(Context ctx, long end, int flags) {
        return PendingIntent.getBroadcast(ctx, 1, new Intent(ctx, PauseReminder.class).setAction(DUE)
            .putExtra(END, end), PendingIntent.FLAG_IMMUTABLE | flags);
    }

    static void schedule(Context ctx) {
        var alarms = ctx.getSystemService(AlarmManager.class);
        var existing = alarm(ctx, 0, PendingIntent.FLAG_NO_CREATE);
        if (existing != null) {
            alarms.cancel(existing);
            existing.cancel();
        }
        ctx.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        armFuture(ctx);
    }

    /** Re-arm a still-future user-enabled reminder without clearing an existing notification. */
    static void armFuture(Context ctx) {
        var state = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        long end = state.getLong(END, 0);
        if (state.getBoolean(ALERTS, false) && canNotify(ctx) && end > System.currentTimeMillis()) {
            // Inexact by design: no exact-alarm permission or background health access.
            ctx.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end,
                alarm(ctx, end, PendingIntent.FLAG_UPDATE_CURRENT));
        }
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(ctx);
            return;
        }
        if (!DUE.equals(intent.getAction()) || !canNotify(ctx)) return;
        SharedPreferences state = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        if (!state.getBoolean(ALERTS, false) || !PausePlan.reminderDue(
                state.getLong(END, 0), intent.getLongExtra(END, 0), System.currentTimeMillis())) return;
        boolean isBreak = state.getBoolean(BREAK, false);
        var nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, ctx.getString(R.string.reminders), NotificationManager.IMPORTANCE_DEFAULT));
        var open = PendingIntent.getActivity(ctx, 0,
            new Intent(ctx, WearActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE);
        var msg = new Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_watch)
            .setContentTitle(ctx.getString(isBreak ? R.string.kilo_notice_break_ended : R.string.kilo_notice_break_due))
            .setContentText(ctx.getString(isBreak ? R.string.no_clearance : R.string.safe_stop))
            .setContentIntent(open).setAutoCancel(true).build();
        nm.notify(NOTIFICATION_ID, msg);
    }
}
