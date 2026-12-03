package app.kiloquest.wear;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

public final class WearActivity extends Activity implements SensorEventListener {
    private static final String READ_HEART_RATE = "android.permission.health.READ_HEART_RATE";
    private static final int REQUEST_NOTIFICATIONS = 51;
    private static final int REQUEST_PULSE = 52;
    private static final String TRAVEL_MINUTES = "travel_minutes";
    private static final String BREAK_MINUTES = "break_minutes";
    private static final String STARTED_AT = "started_at";
    private static final long EXTEND_MS = 5 * 60_000L;
    private static final long MAX_BREAK_MS = 30 * 60_000L;
    private static final int INK = 0xff0c151c;
    private static final int SURFACE = 0xff192a36;
    private static final int OUTLINE = 0xff344a5d;
    private static final int TEXT = 0xffeff8ff;
    private static final int MUTED = 0xffbecfdb;
    private static final int TEAL = 0xff76ead3;
    private static final int AMBER = 0xffffce82;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private ScrollView plannerScroll;
    private LinearLayout stack, openDurationOptions;
    private Button openDurationControl;
    private TextView timerPhase, countdown, nextInterval, pulse, status;
    private ProgressBar progress;
    private int currentProgressColor;
    private int displayedPlanLabel, displayedPlanMinutes;
    private long spokenRemaining = -1;
    private boolean spokenIsBreak;
    private Button startTravel, startBreak, extendBreak, stop, reminders;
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
        plannerScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(INK);
        scroll.setVerticalScrollBarEnabled(false);
        stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean round = getResources().getConfiguration().isScreenRound();
        stack.setPadding(dp(round ? 26 : 16), dp(round ? 27 : 12),
            dp(round ? 26 : 16), dp(round ? 30 : 14));
        scroll.addView(stack);
        setContentView(scroll);

        TextView title = label(stack, R.string.app_name, 14, TEAL);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.06f);
        title.setAccessibilityHeading(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(9), dp(10), dp(9), dp(13));
        card.setBackground(shape(SURFACE, OUTLINE, 22));
        stack.addView(card, row(5));
        timerPhase = label(card, R.string.timer_idle, 14, MUTED);
        timerPhase.setAccessibilityHeading(true);
        timerPhase.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        countdown = label(card, R.string.timer_dash, 31, TEXT);
        countdown.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        countdown.setFontFeatureSettings("tnum");
        countdown.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        countdown.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(OUTLINE));
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams progressRow = new LinearLayout.LayoutParams(-1, dp(7));
        progressRow.setMargins(dp(14), dp(2), dp(14), 0);
        card.addView(progress, progressRow);
        nextInterval = label(card, R.string.plan_next_break, 12, MUTED);
        nextInterval.setLayoutParams(row(4));
        nextInterval.setVisibility(View.GONE);

        startTravel = button(R.string.start_travel, true, () -> start(false));
        startBreak = button(R.string.start_break, false, () -> start(true));
        extendBreak = button(R.string.extend_break, true, this::extend);
        stop = button(R.string.stop_timer, false, () -> {
            state.edit().remove(PauseReminder.END).remove(PauseReminder.BREAK).remove(STARTED_AT).apply();
            PauseReminder.schedule(this);
            refresh();
        });

        section(R.string.plan_heading);
        durationButton(false);
        durationButton(true);
        reminders = button(R.string.reminders_off, false, this::toggleReminders);
        status = label(stack, R.string.reminder_note, 12, MUTED);
        section(R.string.pulse_heading);
        pulse = label(stack, R.string.pulse_hint, 13, MUTED);
        pulse.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(R.string.read_pulse, false, this::requestPulse);
        TextView safety = label(stack, R.string.safe_stop, 12, MUTED);
        safety.setLayoutParams(row(12));
        refresh();
    }

    @Override public boolean onGenericMotionEvent(MotionEvent event) {
        // The window and focused child get first refusal. Let the platform scroll view
        // handle an otherwise unconsumed crown event without moving input focus.
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL
            && event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
            && plannerScroll != null && plannerScroll.isShown() && !plannerScroll.isFocused()
            && plannerScroll.onGenericMotionEvent(event)) {
            return true;
        }
        return super.onGenericMotionEvent(event);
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams row(int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(marginTop);
        return params;
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private TextView label(LinearLayout parent, int resource, int size, int color) {
        TextView view = new TextView(this);
        view.setText(resource);
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(color);
        parent.addView(view, row(0));
        return view;
    }

    private void section(int resource) {
        TextView view = label(stack, resource, 15, TEAL);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        view.setLayoutParams(row(16));
    }

    private Button button(int resource, boolean primary, Runnable action) {
        Button view = button(stack, getText(resource), primary);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private Button button(LinearLayout parent, CharSequence label, boolean primary) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(label);
        view.setTextSize(14);
        view.setTextColor(primary ? INK : TEXT);
        view.setMinHeight(dp(48));
        view.setPadding(dp(10), dp(6), dp(10), dp(6));
        view.setBackgroundTintList(null);
        view.setStateListAnimator(null);
        view.setBackground(new RippleDrawable(
            ColorStateList.valueOf(primary ? 0x440c151c : 0x4076ead3),
            shape(primary ? TEAL : SURFACE, primary ? Color.TRANSPARENT : OUTLINE, 25), null));
        parent.addView(view, row(5));
        return view;
    }

    private int minutes(boolean isBreak) {
        return PausePlan.validMinutes(state.getInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, 0), isBreak);
    }

    private void durationButton(boolean isBreak) {
        int label = isBreak ? R.string.break_length : R.string.travel_length;
        Button control = button(stack, getString(label, minutes(isBreak)), false);
        control.setStateDescription(getText(R.string.duration_collapsed));
        control.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setBackground(shape(INK, OUTLINE, 20));
        options.setPadding(dp(6), 0, dp(6), dp(6));
        options.setVisibility(View.GONE);
        stack.addView(options, row(4));

        control.setOnClickListener(view -> {
            boolean wasOpen = openDurationOptions == options;
            closeDurationOptions();
            if (wasOpen) return;

            openDurationControl = control;
            openDurationOptions = options;
            control.setStateDescription(getText(R.string.duration_expanded));
            int current = minutes(isBreak);
            for (int duration : PausePlan.options(isBreak)) {
                boolean selected = duration == current;
                Button choice = button(options, getString(label, duration), selected);
                if (selected) choice.setStateDescription(getText(R.string.duration_current));
                choice.setOnClickListener(v -> {
                    state.edit().putInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, duration).apply();
                    control.setText(getString(label, duration));
                    refresh();
                    closeDurationOptions();
                    control.requestFocus();
                });
            }
            options.setVisibility(View.VISIBLE);
        });
    }

    private void closeDurationOptions() {
        if (openDurationOptions == null) return;
        openDurationOptions.setVisibility(View.GONE);
        openDurationOptions.removeAllViews();
        openDurationControl.setStateDescription(getText(R.string.duration_collapsed));
        openDurationControl = null;
        openDurationOptions = null;
    }

    private void start(boolean isBreak) {
        long now = System.currentTimeMillis();
        state.edit().putBoolean(PauseReminder.BREAK, isBreak)
            .putLong(STARTED_AT, now)
            .putLong(PauseReminder.END, PausePlan.deadline(now, minutes(isBreak), isBreak))
            .apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private static boolean canExtend(long end, long startedAt, long now, boolean isBreak) {
        return isBreak && startedAt > 0 && end > now
            && end - startedAt <= MAX_BREAK_MS - EXTEND_MS;
    }

    private void extend() {
        long now = System.currentTimeMillis();
        long end = state.getLong(PauseReminder.END, 0);
        long startedAt = state.getLong(STARTED_AT, 0);
        if (!canExtend(end, startedAt, now, state.getBoolean(PauseReminder.BREAK, false))) return;
        state.edit().putLong(PauseReminder.END, end + EXTEND_MS).apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        long end = state.getLong(PauseReminder.END, 0);
        long seconds = PausePlan.secondsRemaining(end, now);
        boolean isBreak = state.getBoolean(PauseReminder.BREAK, false);
        long startedAt = state.getLong(STARTED_AT, 0);
        int phase;
        if (end == 0) phase = R.string.timer_idle;
        else if (seconds == 0) phase = isBreak ? R.string.break_ended : R.string.break_due;
        else phase = isBreak ? R.string.break_phase : R.string.travel_phase;
        timerPhase.setText(phase);
        if (end == 0) countdown.setText(R.string.timer_dash);
        else countdown.setText(getString(R.string.clock_value, seconds / 60, seconds % 60));
        if (spokenRemaining != seconds || spokenIsBreak != isBreak) {
            timerPhase.setContentDescription(seconds > 0 ? spokenCountdown(isBreak, seconds) : null);
            spokenRemaining = seconds;
            spokenIsBreak = isBreak;
        }

        int color = end > 0 && (isBreak || seconds == 0) ? AMBER : TEAL;
        timerPhase.setTextColor(color);
        if (currentProgressColor != color) {
            progress.setProgressTintList(ColorStateList.valueOf(color));
            currentProgressColor = color;
        }
        progress.setVisibility(startedAt > 0 && end > startedAt ? View.VISIBLE : View.GONE);
        if (startedAt > 0 && end > startedAt) {
            double elapsed = (double) (now - startedAt) / (end - startedAt);
            progress.setProgress((int) Math.round(100 * Math.max(0, Math.min(1, elapsed))));
        }
        stop.setVisibility(end == 0 ? View.GONE : View.VISIBLE);
        startTravel.setVisibility(end == 0 || (isBreak && seconds == 0) ? View.VISIBLE : View.GONE);
        startBreak.setVisibility(end == 0 || !isBreak ? View.VISIBLE : View.GONE);
        refreshPlannedInterval(end, isBreak);
        extendBreak.setVisibility(canExtend(end, startedAt, now, isBreak) ? View.VISIBLE : View.GONE);
        reminders.setText(state.getBoolean(PauseReminder.ALERTS, false) && PauseReminder.canNotify(this)
            ? R.string.reminders_on : R.string.reminders_off);
    }

    private String spokenCountdown(boolean isBreak, long remainingSeconds) {
        int wholeMinutes = (int) (remainingSeconds / 60);
        int remainderSeconds = (int) (remainingSeconds % 60);
        String seconds = getResources().getQuantityString(
            R.plurals.timer_spoken_seconds, remainderSeconds, remainderSeconds);
        String duration = seconds;
        if (wholeMinutes > 0) {
            String minutes = getResources().getQuantityString(
                R.plurals.timer_spoken_minutes, wholeMinutes, wholeMinutes);
            duration = remainderSeconds == 0 ? minutes : getString(R.string.timer_spoken_join, minutes, seconds);
        }
        return getString(isBreak ? R.string.break_countdown : R.string.travel_countdown, duration);
    }

    private void refreshPlannedInterval(long end, boolean isBreak) {
        if (end == 0) {
            nextInterval.setVisibility(View.GONE);
            return;
        }
        // Display a plan only. The next interval must still be started manually.
        int label = isBreak ? R.string.plan_next_travel : R.string.plan_next_break;
        int duration = PausePlan.nextIntervalMinutes(isBreak,
            state.getInt(TRAVEL_MINUTES, 0), state.getInt(BREAK_MINUTES, 0));
        if (displayedPlanLabel != label || displayedPlanMinutes != duration) {
            nextInterval.setText(getString(label, duration));
            displayedPlanLabel = label;
            displayedPlanMinutes = duration;
        }
        nextInterval.setVisibility(View.VISIBLE);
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
