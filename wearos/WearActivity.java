package app.kiloquest.wear;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class WearActivity extends Activity implements SensorEventListener {
    private static final String READ_HEART_RATE = "android.permission.health.READ_HEART_RATE";
    private static final int REQUEST_NOTIFICATIONS = 51;
    private static final int REQUEST_PULSE = 52;
    private static final String TRAVEL_MINUTES = "travel_minutes";
    private static final String BREAK_MINUTES = "break_minutes";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private LinearLayout stack;
    private TextView countdown, pulse, status;
    private Button startTravel, startBreak, stop, reminders;
    private SensorManager sensors;
    private boolean reading;
    private boolean visible;

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); ui.postDelayed(this, 500); }
    };

    private final Runnable pulseTimeout = () -> {
        stopPulse();
        pulse.setText(R.string.pulse_unavailable);
    };

    private final Runnable hidePulse = () -> pulse.setText(R.string.pulse_hint);

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        state = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        sensors = getSystemService(SensorManager.class);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.CENTER_HORIZONTAL);
        float density = getResources().getDisplayMetrics().density;
        int inset = Math.round(density * 23);
        int verticalInset = Math.round(density * (getResources().getConfiguration().isScreenRound() ? 32 : 16));
        stack.setPadding(inset, verticalInset, inset, verticalInset);
        stack.setBackgroundColor(Color.BLACK);
        scroll.addView(stack);
        setContentView(scroll);

        text(R.string.app_name, 18);
        countdown = text(R.string.timer_idle, 19);
        countdown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        startTravel = button(R.string.start_travel, () -> start(false));
        startBreak = button(R.string.start_break, () -> start(true));
        stop = button(R.string.stop_timer, () -> {
            state.edit().remove(PauseReminder.END).remove(PauseReminder.BREAK).apply();
            PauseReminder.schedule(this);
            refresh();
        });

        durationButton(false);
        durationButton(true);
        reminders = button(R.string.reminders_off, this::toggleReminders);
        status = text(R.string.reminder_note, 12);
        pulse = text(R.string.pulse_hint, 13);
        button(R.string.read_pulse, this::requestPulse);
        text(R.string.safe_stop, 12);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        ui.removeCallbacks(tick);
        tick.run();
    }

    @Override protected void onStop() {
        visible = false;
        ui.removeCallbacks(tick);
        ui.removeCallbacks(hidePulse);
        stopPulse();
        pulse.setText(R.string.pulse_hint);
        super.onStop();
    }

    private TextView text(int resource, int size) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(Color.WHITE);
        stack.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private Button button(int resource, Runnable action) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(resource);
        view.setOnClickListener(v -> action.run());
        stack.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private int minutes(boolean isBreak) {
        return state.getInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, isBreak ? 10 : 90);
    }

    private void durationButton(boolean isBreak) {
        var control = button(isBreak ? R.string.break_length : R.string.travel_length, () -> {});
        int label = isBreak ? R.string.break_length : R.string.travel_length;
        control.setText(getString(label, minutes(isBreak)));
        control.setOnClickListener(view -> {
            int[] values = PausePlan.options(isBreak);
            int next = 0;
            for (int i = 0; i < values.length; i++) {
                if (values[i] == minutes(isBreak)) { next = (i + 1) % values.length; break; }
            }
            state.edit().putInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, values[next]).apply();
            control.setText(getString(label, values[next]));
        });
    }

    private void start(boolean isBreak) {
        state.edit().putBoolean(PauseReminder.BREAK, isBreak)
            .putLong(PauseReminder.END, PausePlan.deadline(System.currentTimeMillis(), minutes(isBreak), isBreak))
            .apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private void refresh() {
        long end = state.getLong(PauseReminder.END, 0);
        long seconds = PausePlan.secondsRemaining(end, System.currentTimeMillis());
        boolean isBreak = state.getBoolean(PauseReminder.BREAK, false);
        if (end == 0) countdown.setText(R.string.timer_idle);
        else if (seconds == 0) countdown.setText(isBreak ? R.string.break_ended : R.string.break_due);
        else countdown.setText(getString(isBreak ? R.string.break_countdown : R.string.travel_countdown, seconds / 60, seconds % 60));
        stop.setVisibility(end == 0 ? View.GONE : View.VISIBLE);
        startTravel.setVisibility(end == 0 || (isBreak && seconds == 0) ? View.VISIBLE : View.GONE);
        startBreak.setVisibility(end == 0 || !isBreak ? View.VISIBLE : View.GONE);
        reminders.setText(state.getBoolean(PauseReminder.ALERTS, false) && PauseReminder.canNotify(this)
            ? R.string.reminders_on : R.string.reminders_off);
    }

    private void toggleReminders() {
        boolean enabled = state.getBoolean(PauseReminder.ALERTS, false);
        if (enabled && PauseReminder.canNotify(this)) setReminders(false);
        else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        else setReminders(PauseReminder.canNotify(this));
    }

    private void setReminders(boolean enabled) {
        state.edit().putBoolean(PauseReminder.ALERTS, enabled).apply();
        status.setText(enabled ? R.string.reminder_note : R.string.reminders_off);
        PauseReminder.schedule(this);
        refresh();
    }

    private String pulsePermission() {
        return Build.VERSION.SDK_INT >= 36 ? READ_HEART_RATE : Manifest.permission.BODY_SENSORS;
    }

    private void requestPulse() {
        if (checkSelfPermission(pulsePermission()) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{pulsePermission()}, REQUEST_PULSE);
        } else beginPulse();
    }

    private void beginPulse() {
        if (!visible) return;
        stopPulse();
        ui.removeCallbacks(hidePulse);
        Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        if (sensor == null) { pulse.setText(R.string.pulse_unavailable); return; }
        try {
            reading = sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL);
        } catch (SecurityException unavailable) {
            reading = false;
        }
        pulse.setText(reading ? R.string.pulse_measuring : R.string.pulse_unavailable);
        if (reading) ui.postDelayed(pulseTimeout, 20_000);
    }

    private void stopPulse() {
        if (reading) sensors.unregisterListener(this);
        reading = false;
        ui.removeCallbacks(pulseTimeout);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!visible || !reading || event.sensor.getType() != Sensor.TYPE_HEART_RATE
            || event.accuracy < SensorManager.SENSOR_STATUS_ACCURACY_LOW || event.values.length == 0) return;
        float value = event.values[0];
        if (!Float.isFinite(value) || value <= 0) return;
        stopPulse();
        pulse.setText(getString(R.string.pulse_value, Math.round(value)));
        ui.postDelayed(hidePulse, 30_000);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] result) {
        super.onRequestPermissionsResult(code, permissions, result);
        boolean granted = result.length > 0 && result[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQUEST_NOTIFICATIONS) setReminders(granted && PauseReminder.canNotify(this));
        if (code == REQUEST_PULSE) {
            if (granted) beginPulse();
            else pulse.setText(R.string.pulse_unavailable);
        }
    }
}
