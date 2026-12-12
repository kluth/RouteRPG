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
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Map;
import java.util.UUID;

public final class PauseReminder extends BroadcastReceiver {
    static final String STORE = "local_pause";
    static final String END = "end";
    static final String BREAK = "break";
    static final String ALERTS = "alerts"; // Legacy shared preference; read-only fallback.
    private static final String TRAVEL_ALERTS = "travel_alerts";
    private static final String BREAK_ALERTS = "break_alerts";
    static final String OWNER = "reminder_owner";
    private static final String DUE = "app.kiloquest.wear.REMINDER_DUE";
    static final String CHANNEL = "travel_break";
    private static final int NOTIFICATION_ID = 101;

    static String preferenceKey(boolean isBreak) {
        return isBreak ? BREAK_ALERTS : TRAVEL_ALERTS;
    }

    static boolean enabled(Map<String, ?> state, boolean isBreak) {
        Object choice = state.get(preferenceKey(isBreak));
        return choice instanceof Boolean selected ? selected : Boolean.TRUE.equals(state.get(ALERTS));
    }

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

    static String newOwner() {
        return UUID.randomUUID().toString();
    }

    private static PendingIntent alarm(Context ctx, long end, String owner, int flags) {
        Intent due = new Intent(ctx, PauseReminder.class).setAction(DUE).putExtra(END, end);
        if (owner != null) due.putExtra(OWNER, owner);
        return PendingIntent.getBroadcast(ctx, 1, due, PendingIntent.FLAG_IMMUTABLE | flags);
    }

    private static void cancelAlarm(Context ctx) {
        var existing = alarm(ctx, 0, null, PendingIntent.FLAG_NO_CREATE);
        if (existing != null) {
            ctx.getSystemService(AlarmManager.class).cancel(existing);
            existing.cancel();
        }
    }

    static void schedule(Context ctx) {
        cancelAlarm(ctx);
        ctx.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        armFuture(ctx, false);
    }

    /** Re-arm a still-future user-enabled reminder without clearing an existing notification. */
    static void armFuture(Context ctx) {
        armFuture(ctx, true);
    }

    private static void armFuture(Context ctx, boolean replaceExisting) {
        var state = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE).getAll();
        long end = deadline(state);
        Object owner = state.get(OWNER);
        if (enabled(state, Boolean.TRUE.equals(state.get(BREAK))) && canNotify(ctx) && end > System.currentTimeMillis()
                && (!state.containsKey(OWNER) || owner instanceof String token && !token.isEmpty())) {
            // Do not update the payload of a handle that a previous schedule may still hold.
            if (replaceExisting) cancelAlarm(ctx);
            // Inexact by design: no exact-alarm permission or background health access.
            ctx.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end,
                alarm(ctx, end, (String) owner, PendingIntent.FLAG_CANCEL_CURRENT));
        }
    }

    private static long deadline(Map<String, ?> state) {
        return state.get(END) instanceof Long end ? end : 0L;
    }

    private static boolean owns(Map<String, ?> state, Intent intent) {
        // An existing pre-ownership timer continues on the legacy route until Start/Extend/Stop.
        if (!state.containsKey(OWNER)) return !intent.hasExtra(OWNER);
        return state.get(OWNER) instanceof String token && !token.isEmpty()
            && token.equals(intent.getStringExtra(OWNER));
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(ctx);
            return;
        }
        if (!DUE.equals(intent.getAction()) || !canNotify(ctx)) return;
        var state = ctx.getSharedPreferences(STORE, Context.MODE_PRIVATE).getAll();
        boolean isBreak = Boolean.TRUE.equals(state.get(BREAK));
        if (!enabled(state, isBreak) || !owns(state, intent) || !PausePlan.reminderDue(
                deadline(state), intent.getLongExtra(END, 0), System.currentTimeMillis())) return;
        var nm = ctx.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, ctx.getString(R.string.reminders), NotificationManager.IMPORTANCE_DEFAULT));
        var open = PendingIntent.getActivity(ctx, 0,
            new Intent(ctx, WearActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE);
        var msg = new Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_watch)
            .setContentTitle(ctx.getString(isBreak ? R.string.reminder_break_ended : R.string.reminder_break_due))
            .setContentText(ctx.getString(isBreak ? R.string.no_clearance : R.string.safe_stop))
            .setContentIntent(open).setAutoCancel(true).build();
        nm.notify(NOTIFICATION_ID, msg);
    }
}
