package app.kiloquest.wear;

import android.Manifest;
import android.app.Activity;
import android.app.LocaleManager;
import android.os.LocaleList;
import android.content.ActivityNotFoundException;
import android.content.Intent;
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
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;

public final class WearActivity extends Activity implements SensorEventListener {
    private static final String READ_HEART_RATE = "android.permission.health.READ_HEART_RATE";
    private static final int REQUEST_NOTIFICATIONS = 51;
    private static final int REQUEST_PULSE = 52;
    private static final String TRAVEL_MINUTES = "travel_minutes";
    private static final String BREAK_MINUTES = "break_minutes";
    static final String STARTED_AT = "started_at";
    private static final long EXTEND_MS = 5 * 60_000L;
    private static final long MAX_BREAK_MS = 30 * 60_000L;
    private static final int INK = 0xff0c151c;
    private static final int WINDOW_BACKGROUND = 0xff000000;
    private static final int SURFACE = 0xff192a36;
    private static final int OUTLINE = 0xff344a5d;
    private static final int TEXT = 0xffeff8ff;
    private static final int MUTED = 0xffbecfdb;
    private static final int TEAL = 0xff76ead3;
    private static final int AMBER = 0xffffce82;
    private static final int TRAVEL_PHASE_SURFACE = 0xff183b3a;
    private static final int BREAK_PHASE_SURFACE = 0xff44351f;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private ScrollView plannerScroll;
    private LinearLayout stack, openDurationOptions;
    private Button openDurationControl, travelDurationControl, breakDurationControl;
    private boolean openDurationIsBreak;
    private Button appLanguageControl, breakEndEstimateControl;
    private TextView breakEndEstimateText;
    private BreakEndEstimate breakEndEstimate;
    private android.app.AlertDialog appLanguagePicker;
    private LocaleManager selectedLocaleManager;
    private Button oneOffBreakControl;
    private LinearLayout oneOffBreakOptions;
    private TextView intervalHeading, timerPhase, countdown, endTime, nextInterval, pulse, status;
    private long displayedEndTime;
    private ZoneId displayedEndZone;
    private ProgressBar progress;
    private int currentProgressColor;
    private int displayedPlanLabel, displayedPlanMinutes;
    private long spokenRemaining = -1;
    private boolean spokenIsBreak;
    private Button startTravel, startBreak, shortBreak, extendBreak, stop, reminders, reminderSettings, pauseDisplay;
    private ReminderAvailability reminderAvailability = ReminderAvailability.AVAILABLE;
    private boolean returningFromAppNotificationSettings;
    private int reminderButtonLabel, reminderStatusLabel;
    private long pauseDisplayUntilElapsed;
    private boolean foreground, pauseDisplayOn;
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
        if (saved == null && openCockpitIfRequested(getIntent())) {
            finish();
            return;
        }
        sensors = getSystemService(SensorManager.class);

        ScrollView scroll = new ScrollView(this);
        plannerScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(WINDOW_BACKGROUND);
        boolean round = getResources().getConfiguration().isScreenRound();
        if (round) {
            scroll.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            scroll.setScrollbarFadingEnabled(false);
        }
        scroll.setVerticalScrollBarEnabled(round);
        stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.CENTER_HORIZONTAL);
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
        timerPhase.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        timerPhase.setPadding(dp(3), dp(2), dp(3), dp(2));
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
        endTime = label(card, R.string.interval_ends_at, 12, TEXT);
        endTime.setLayoutParams(row(6));
        endTime.setVisibility(View.GONE);
        nextInterval = label(card, R.string.plan_next_break, 12, MUTED);
        nextInterval.setLayoutParams(row(7));
        nextInterval.setBackground(shape(INK, Color.TRANSPARENT, 10));
        nextInterval.setPadding(dp(3), dp(3), dp(3), dp(3));
        nextInterval.setVisibility(View.GONE);

        startTravel = button(R.string.start_travel, true, () -> start(false));
        startBreak = button(R.string.start_break, false, () -> start(true));
        shortBreak = button(R.string.start_short_break, false, this::startShortBreak);
        oneOffBreakControl = button(R.string.one_off_break, false, this::toggleOneOffBreakChoices);
        oneOffBreakControl.setStateDescription(getText(R.string.duration_collapsed));
        oneOffBreakOptions = new LinearLayout(this);
        oneOffBreakOptions.setOrientation(LinearLayout.VERTICAL);
        oneOffBreakOptions.setVisibility(View.GONE);
        stack.addView(oneOffBreakOptions, row(0));
        extendBreak = button(R.string.extend_break, true, this::extend);
        stop = button(R.string.stop_timer, false, () -> {
            state.edit().remove(PauseReminder.END).remove(PauseReminder.BREAK).remove(STARTED_AT).apply();
            PauseReminder.schedule(this);
            refresh();
        });

        breakEndEstimateControl = button(R.string.break_estimate_action, false, this::showBreakEndEstimate);
        breakEndEstimateControl.setSoundEffectsEnabled(false);
        breakEndEstimateControl.setHapticFeedbackEnabled(false);
        breakEndEstimateText = label(stack, R.string.break_estimate_action, 13, TEXT);
        breakEndEstimateText.setVisibility(View.GONE);
        breakEndEstimateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        pauseDisplay = button(R.string.pause_display_keep, false, this::togglePauseDisplay);

        intervalHeading = section(R.string.plan_heading);
        travelDurationControl = durationButton(false);
        breakDurationControl = durationButton(true);
        appLanguageControl = button(R.string.app_language_setting, false, this::chooseAppLanguage);
        appLanguageControl.setSoundEffectsEnabled(false);
        appLanguageControl.setHapticFeedbackEnabled(false);
        button(R.string.reset_intervals, false, this::resetIntervals);
        reminders = button(R.string.reminders_off, false, this::toggleReminders);
        status = label(stack, R.string.reminder_note, 12, MUTED);
        reminderSettings = button(R.string.reminder_settings, false, this::openReminderSettings);
        reminderAvailability = PauseReminder.availability(this);
        section(R.string.pulse_heading);
        pulse = label(stack, R.string.pulse_hint, 13, MUTED);
        pulse.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(R.string.read_pulse, false, this::requestPulse);
        TextView safety = label(stack, R.string.safe_stop, 12, MUTED);
        safety.setLayoutParams(row(12));
        refresh();
        if (saved == null) revealIntervalsIfRequested(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!openCockpitIfRequested(intent)) revealIntervalsIfRequested(intent);
    }

    private boolean openCockpitIfRequested(Intent intent) {
        if (intent == null || intent.getBooleanExtra(PausePlannerTile.EXTRA_SHOW_INTERVALS, false)
            || !intent.getBooleanExtra(PausePlannerTile.EXTRA_SHOW_COCKPIT, false)) return false;
        intent.removeExtra(PausePlannerTile.EXTRA_SHOW_COCKPIT);
        if (!PauseCockpitState.active(state.getBoolean(PauseReminder.BREAK, false),
                state.getLong(PauseReminder.END, 0), System.currentTimeMillis())) return false;
        startActivity(new Intent(this, PauseCockpitActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
        return true;
    }

    private void revealIntervalsIfRequested(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(PausePlannerTile.EXTRA_SHOW_INTERVALS, false)) return;
        // The extra can only reveal an existing section; it never sets a duration or timer state.
        intent.removeExtra(PausePlannerTile.EXTRA_SHOW_INTERVALS);
        if (plannerScroll.isLaidOut()) {
            revealIntervals();
        } else {
            plannerScroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override public void onGlobalLayout() {
                    plannerScroll.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                    revealIntervals();
                }
            });
        }
    }

    private void revealIntervals() {
        plannerScroll.scrollTo(0, Math.max(0, stack.getTop() + intervalHeading.getTop() - dp(7)));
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
        if (plannerScroll == null) return;
        visible = true;
        // Re-read the clock format on return from system settings.
        displayedEndTime = 0;
        ui.removeCallbacks(tick);
        tick.run();
    }

    @Override protected void onResume() {
        super.onResume();
        if (plannerScroll == null) return;
        foreground = true;
        selectedLocaleManager = appLocaleManager();
        reminderAvailability = PauseReminder.availability(this);
        boolean returned = returningFromAppNotificationSettings;
        returningFromAppNotificationSettings = false;
        long end = state.getLong(PauseReminder.END, 0);
        if (ReminderAvailability.shouldRearmAfterAppSettings(returned,
                state.getBoolean(PauseReminder.ALERTS, false), reminderAvailability, end, System.currentTimeMillis())) {
            PauseReminder.armFuture(this);
        }
        refresh();
    }

    @Override protected void onPause() {
        if (plannerScroll == null) {
            super.onPause();
            return;
        }
        foreground = false;
        if (appLanguagePicker != null) appLanguagePicker.dismiss();
        appLanguagePicker = null;
        selectedLocaleManager = null;
        breakEndEstimate = null;
        breakEndEstimateControl.setVisibility(View.GONE);
        breakEndEstimateText.setVisibility(View.GONE);
        closeOneOffBreakChoices();
        pauseDisplayUntilElapsed = 0;
        applyPauseDisplayFlag(false);
        super.onPause();
    }

    @Override protected void onStop() {
        if (plannerScroll == null) {
            super.onStop();
            return;
        }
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

    private TextView section(int resource) {
        TextView view = label(stack, resource, 15, TEAL);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        view.setLayoutParams(row(16));
        return view;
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

    private Button durationButton(boolean isBreak) {
        int label = isBreak ? R.string.break_length : R.string.travel_length;
        Button control = button(stack, getString(label, minutes(isBreak)), false);
        renderDurationControl(control, isBreak, false);
        control.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setBackground(shape(INK, OUTLINE, 20));
        options.setPadding(dp(6), 0, dp(6), dp(6));
        options.setVisibility(View.GONE);
        stack.addView(options, row(4));

        control.setOnClickListener(view -> {
            closeOneOffBreakChoices();
            boolean wasOpen = openDurationOptions == options;
            closeDurationOptions();
            if (wasOpen) return;

            openDurationControl = control;
            openDurationOptions = options;
            openDurationIsBreak = isBreak;
            renderDurationControl(control, isBreak, true);
            int current = minutes(isBreak);
            for (int duration : PausePlan.options(isBreak)) {
                boolean selected = duration == current;
                Button choice = button(options, getString(selected
                    ? R.string.duration_preset_selected : R.string.duration_preset_value, duration), selected);
                choice.setContentDescription(getString(label, duration));
                if (selected) choice.setStateDescription(getText(R.string.duration_current));
                choice.setOnClickListener(v -> {
                    if (isBreak) breakEndEstimate = null;
                    state.edit().putInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, duration).apply();
                    refresh();
                    closeDurationOptions();
                    control.requestFocus();
                });
            }
            options.setVisibility(View.VISIBLE);
        });
        return control;
    }

    /** Exact canonical timer keeps these three fields; no QA ownership schema is imported. */
    private static boolean idleForNewSettings(java.util.Map<String, ?> values) {
        Object end = values.get(PauseReminder.END);
        return (end == null && !values.containsKey(PauseReminder.END) || Long.valueOf(0L).equals(end))
            && !values.containsKey(PauseReminder.BREAK) && !values.containsKey(STARTED_AT);
    }

    private LocaleManager appLocaleManager() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ? getSystemService(LocaleManager.class) : null;
    }

    private void chooseAppLanguage() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !foreground
                || !idleForNewSettings(state.getAll())
                || appLanguagePicker != null && appLanguagePicker.isShowing()) return;
        var manager = selectedLocaleManager;
        if (manager == null) return;
        var original = manager.getApplicationLocales();
        var values = new LocaleList[]{LocaleList.getEmptyLocaleList(), LocaleList.forLanguageTags("de"),
            LocaleList.forLanguageTags("en")};
        var labels = new CharSequence[]{getText(R.string.app_language_system), "Deutsch", "English"};
        int selected = original.isEmpty() ? 0
            : "de".equals(original.get(0).getLanguage()) ? 1
            : "en".equals(original.get(0).getLanguage()) ? 2 : -1;
        appLanguagePicker = new android.app.AlertDialog.Builder(this).setTitle(R.string.app_language_setting)
            .setSingleChoiceItems(labels, selected, (dialog, item) -> {
                if (appLanguagePicker != dialog || !foreground || !idleForNewSettings(state.getAll())
                        || !original.equals(manager.getApplicationLocales())) { dialog.dismiss(); return; }
                dialog.dismiss();
                appLanguagePicker = null;
                if (!values[item].equals(original)) manager.setApplicationLocales(values[item]);
            }).setNegativeButton(R.string.app_language_cancel, null).show();
    }

    private void showBreakEndEstimate() {
        if (!foreground) return;
        var values = state.getAll();
        if (!idleForNewSettings(values)) return;
        Object raw = values.get(BREAK_MINUTES);
        if (raw != null && !(raw instanceof Integer)) return;
        long now = System.currentTimeMillis();
        breakEndEstimate = new BreakEndEstimate((Integer) raw, now, SystemClock.elapsedRealtime(), ZoneId.systemDefault());
        renderBreakEndEstimate(true, now);
    }

    private void renderBreakEndEstimate(boolean available, long now) {
        breakEndEstimateControl.setVisibility(available ? View.VISIBLE : View.GONE);
        Object raw = available && breakEndEstimate != null ? state.getAll().get(BREAK_MINUTES) : null;
        if (!available || breakEndEstimate != null && ((raw != null && !(raw instanceof Integer))
                || !breakEndEstimate.stillCurrent((Integer) raw, now, SystemClock.elapsedRealtime(), ZoneId.systemDefault())))
            breakEndEstimate = null;
        if (breakEndEstimate == null) {
            breakEndEstimateText.setVisibility(View.GONE);
            return;
        }
        long end = breakEndEstimate.plannedEnd();
        String time = DateFormat.getTimeFormat(this).format(new Date(end));
        if (!Instant.ofEpochMilli(now).atZone(breakEndEstimate.zone()).toLocalDate()
                .equals(Instant.ofEpochMilli(end).atZone(breakEndEstimate.zone()).toLocalDate())) {
            time = getString(R.string.break_estimate_date_and_time,
                DateFormat.getMediumDateFormat(this).format(new Date(end)), time);
        }
        String text = getString(R.string.break_estimate_value, breakEndEstimate.minutes(), time);
        if (!text.contentEquals(breakEndEstimateText.getText())) breakEndEstimateText.setText(text);
        breakEndEstimateText.setVisibility(View.VISIBLE);
    }

    private void resetIntervals() {
        breakEndEstimate = null;
        // Reset only the next interval settings, never the active timer or its reminder.
        state.edit().remove(TRAVEL_MINUTES).remove(BREAK_MINUTES).apply();
        closeDurationOptions();
        renderDurationControl(travelDurationControl, false, false);
        renderDurationControl(breakDurationControl, true, false);
        refresh();
        Toast.makeText(this, getString(R.string.intervals_reset,
            PausePlan.defaultMinutes(false), PausePlan.defaultMinutes(true)),
            Toast.LENGTH_SHORT).show();
    }

    private void renderDurationControl(Button control, boolean isBreak, boolean expanded) {
        int label = isBreak ? R.string.break_length : R.string.travel_length;
        String description = getString(label, minutes(isBreak));
        control.setText(getString(expanded ? R.string.duration_disclosure_open
            : R.string.duration_disclosure_closed, description));
        control.setContentDescription(description);
        control.setStateDescription(getText(expanded ? R.string.duration_expanded : R.string.duration_collapsed));
    }

    private void closeDurationOptions() {
        if (openDurationOptions == null) return;
        openDurationOptions.setVisibility(View.GONE);
        openDurationOptions.removeAllViews();
        renderDurationControl(openDurationControl, openDurationIsBreak, false);
        openDurationControl = null;
        openDurationOptions = null;
    }

    private void toggleOneOffBreakChoices() {
        if (oneOffBreakOptions.getVisibility() == View.VISIBLE) {
            closeOneOffBreakChoices();
            return;
        }
        if (!foreground || state.getLong(PauseReminder.END, 0) != 0) return;
        closeDurationOptions();
        int plannedBreak = minutes(true);
        for (int duration : PausePlan.oneOffBreakOptions()) {
            if (duration == plannedBreak) continue;
            Button choice = button(oneOffBreakOptions, getString(R.string.one_off_break_start, duration), false);
            choice.setOnClickListener(v -> {
                if (oneOffBreakOptions.getVisibility() != View.VISIBLE || v.getParent() != oneOffBreakOptions) return;
                long now = System.currentTimeMillis();
                long deadline = PausePlan.oneOffBreakDeadline(foreground, state.getLong(PauseReminder.END, 0),
                    minutes(true), duration, now);
                if (deadline != 0) {
                    startWithDeadline(true, now, deadline);
                }
            });
        }
        oneOffBreakOptions.setVisibility(View.VISIBLE);
        oneOffBreakControl.setStateDescription(getText(R.string.duration_expanded));
    }

    private void closeOneOffBreakChoices() {
        if (oneOffBreakOptions.getVisibility() != View.VISIBLE) return;
        oneOffBreakOptions.setVisibility(View.GONE);
        oneOffBreakOptions.removeAllViews();
        oneOffBreakControl.setStateDescription(getText(R.string.duration_collapsed));
    }

    private void startShortBreak() {
        if (canStartShortBreak(state.getLong(PauseReminder.END, 0))) {
            start(true, PausePlan.SHORT_BREAK_MINUTES, System.currentTimeMillis());
        }
    }

    private boolean canStartShortBreak(long end) {
        return PausePlan.canStartShortBreak(foreground, end, minutes(true));
    }

    private void start(boolean isBreak) {
        start(isBreak, minutes(isBreak), System.currentTimeMillis());
    }

    private void start(boolean isBreak, int duration, long now) {
        startWithDeadline(isBreak, now, PausePlan.deadline(now, duration, isBreak));
    }

    private void startWithDeadline(boolean isBreak, long now, long deadline) {
        // Keeping the display on is opt-in for this break only, never persisted.
        pauseDisplayUntilElapsed = 0;
        state.edit().putBoolean(PauseReminder.BREAK, isBreak)
            .putLong(STARTED_AT, now)
            .putLong(PauseReminder.END, deadline)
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

    private void togglePauseDisplay() {
        long end = state.getLong(PauseReminder.END, 0);
        boolean isBreak = state.getBoolean(PauseReminder.BREAK, false);
        long now = System.currentTimeMillis();
        if (!PausePlan.canOfferPauseDisplay(foreground, isBreak, end, now)) return;
        long elapsed = SystemClock.elapsedRealtime();
        pauseDisplayUntilElapsed = PausePlan.keepPauseDisplayOn(
                foreground, isBreak, end, now, pauseDisplayUntilElapsed, elapsed)
            ? 0 : elapsed + PausePlan.PAUSE_DISPLAY_LIMIT_MS;
        refresh();
    }

    private void applyPauseDisplayFlag(boolean enabled) {
        if (enabled == pauseDisplayOn) return;
        if (enabled) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pauseDisplayOn = enabled;
        pauseDisplay.setText(enabled ? R.string.pause_display_release : R.string.pause_display_keep);
    }

    private void refreshPauseDisplay(boolean isBreak, long end, long now) {
        boolean enabled = PausePlan.keepPauseDisplayOn(
            foreground, isBreak, end, now, pauseDisplayUntilElapsed, SystemClock.elapsedRealtime());
        if (!enabled) pauseDisplayUntilElapsed = 0;
        applyPauseDisplayFlag(enabled);
        pauseDisplay.setVisibility(PausePlan.canOfferPauseDisplay(foreground, isBreak, end, now)
            ? View.VISIBLE : View.GONE);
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

        int color = end == 0 ? MUTED : (isBreak || seconds == 0 ? AMBER : TEAL);
        if (currentProgressColor != color) {
            int phaseSurface = color == AMBER ? BREAK_PHASE_SURFACE
                : color == TEAL ? TRAVEL_PHASE_SURFACE : INK;
            timerPhase.setBackground(shape(phaseSurface, Color.TRANSPARENT, 10));
            timerPhase.setTextColor(color);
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
        shortBreak.setVisibility(canStartShortBreak(end) ? View.VISIBLE : View.GONE);
        boolean oneOffAvailable = foreground && end == 0;
        oneOffBreakControl.setVisibility(oneOffAvailable ? View.VISIBLE : View.GONE);
        if (!oneOffAvailable) closeOneOffBreakChoices();
        refreshPauseDisplay(isBreak, end, now);
        refreshEndTime(end, seconds > 0);
        boolean idleSettings = foreground && idleForNewSettings(state.getAll());
        appLanguageControl.setVisibility(idleSettings && selectedLocaleManager != null ? View.VISIBLE : View.GONE);
        renderBreakEndEstimate(idleSettings, now);
        refreshPlannedInterval(end, isBreak);
        extendBreak.setVisibility(canExtend(end, startedAt, now, isBreak) ? View.VISIBLE : View.GONE);
        refreshReminders(end, isBreak);
    }

    private void refreshReminders(long end, boolean isBreak) {
        boolean enabled = state.getBoolean(PauseReminder.ALERTS, false);
        int buttonText = enabled ? R.string.reminders_on : R.string.reminders_off;
        if (buttonText != reminderButtonLabel) {
            reminders.setText(buttonText);
            reminderButtonLabel = buttonText;
        }
        boolean canOpen = foreground && ReminderAvailability.canOpenSettings(end, isBreak);
        final int statusText;
        if (reminderAvailability == ReminderAvailability.APP_BLOCKED) {
            statusText = R.string.reminder_app_blocked;
        } else if (reminderAvailability == ReminderAvailability.CHANNEL_BLOCKED) {
            statusText = R.string.reminder_channel_blocked;
        } else {
            statusText = enabled ? R.string.reminder_note : 0;
        }
        status.setVisibility(canOpen && statusText != 0 ? View.VISIBLE : View.GONE);
        if (statusText != 0 && statusText != reminderStatusLabel) {
            status.setText(statusText);
            reminderStatusLabel = statusText;
        }
        reminderSettings.setVisibility(canOpen && reminderAvailability != ReminderAvailability.AVAILABLE
            ? View.VISIBLE : View.GONE);
    }

    private void refreshEndTime(long deadline, boolean running) {
        if (!running) {
            endTime.setVisibility(View.GONE);
            return;
        }
        ZoneId zone = ZoneId.systemDefault();
        if (deadline != displayedEndTime || !zone.equals(displayedEndZone)) {
            java.text.DateFormat clock = DateFormat.getTimeFormat(this);
            endTime.setText(getString(R.string.interval_ends_at, clock.format(new Date(deadline))));
            displayedEndTime = deadline;
            displayedEndZone = zone;
        }
        endTime.setVisibility(View.VISIBLE);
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
        reminderAvailability = PauseReminder.availability(this);
        if (enabled) {
            setReminders(false);
        } else if (!PauseReminder.hasRuntimePermission(this)) {
            if (canOpenReminderSettings()) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
            }
        } else if (reminderAvailability == ReminderAvailability.AVAILABLE || canOpenReminderSettings()) {
            // Keep the user's local choice separate from Android's notification controls.
            setReminders(true);
        }
        refresh();
    }

    private boolean canOpenReminderSettings() {
        return foreground && ReminderAvailability.canOpenSettings(
            state.getLong(PauseReminder.END, 0), state.getBoolean(PauseReminder.BREAK, false));
    }

    private void openReminderSettings() {
        if (!canOpenReminderSettings()) return;
        reminderAvailability = PauseReminder.availability(this);
        refresh();
        if (reminderAvailability == ReminderAvailability.AVAILABLE) return;
        boolean channel = reminderAvailability == ReminderAvailability.CHANNEL_BLOCKED;
        if (channel) {
            Intent channelSettings = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, PauseReminder.CHANNEL);
            if (launchReminderSettings(channelSettings)) return;
        }
        Intent appSettings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        if (launchReminderSettings(appSettings)) {
            returningFromAppNotificationSettings = !channel;
        } else {
            Toast.makeText(this, R.string.reminder_settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private boolean launchReminderSettings(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void setReminders(boolean enabled) {
        state.edit().putBoolean(PauseReminder.ALERTS, enabled).apply();
        reminderAvailability = PauseReminder.availability(this);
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
        if (code == REQUEST_NOTIFICATIONS) setReminders(granted && PauseReminder.hasRuntimePermission(this));
        if (code == REQUEST_PULSE) {
            if (granted) beginPulse();
            else pulse.setText(R.string.pulse_unavailable);
        }
    }
}
