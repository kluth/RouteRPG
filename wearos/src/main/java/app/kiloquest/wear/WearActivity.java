package app.kiloquest.wear;

import android.Manifest;
import android.app.Activity;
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
    private static final int REQUEST_TRAVEL_NOTIFICATIONS = 51;
    private static final int REQUEST_BREAK_NOTIFICATIONS = 53;
    private static final String PENDING_REMINDER_PERMISSION = "pending_reminder_permission";
    private static final int REQUEST_PULSE = 52;
    private static final int REQUEST_TEMPLATE = 54;
    private static final String TRAVEL_MINUTES = IntervalPair.TRAVEL;
    private static final String BREAK_MINUTES = IntervalPair.BREAK;
    private static final String TIMER_ONLY = "planner_timer_only";
    private static final String NORMAL_DISPLAY_TIMEOUT = "normal_display_timeout";
    private static final String PULSE_PERMISSION_PENDING = "pulse_permission_pending";
    static final String STARTED_AT = "started_at";
    private static final long EXTEND_MS = 5 * 60_000L;
    private static final long MAX_BREAK_MS = 30 * 60_000L;
    private static final int INK = 0xff0c151c;
    private static final int WINDOW_BACKGROUND = 0xff000000;
    private static final int SURFACE = 0xff192a36;
    private static final int OUTLINE = 0xff344a5d;
    private static final int PAUSE_ACTION_OUTLINE = 0xff718b9c;
    private static final int TEXT = 0xffeff8ff;
    private static final int MUTED = 0xffbecfdb;
    private static final int TEAL = 0xff76ead3;
    private static final int AMBER = 0xffffce82;
    private static final int TRAVEL_PHASE_SURFACE = 0xff183b3a;
    private static final int BREAK_PHASE_SURFACE = 0xff44351f;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private ScrollView plannerScroll;
    private SharedPreferences breakTemplates;
    private Button editTemplates, confirmTemplate, clearTemplate;
    private TextView templatePreviewText;
    private boolean templatePickerPending;
    private record TemplatePreview(int slot, String encoded) {}
    private TemplatePreview templatePreview;
    private final SharedPreferences.OnSharedPreferenceChangeListener templateSessionGuard = (p,key) -> {
        if ((templatePickerPending || templatePreview != null) && !DeparturePlanActivity.idleTimer(p.getAll())) {
            templatePickerPending = false;
            templatePreview = null;
        }
    };
    private SharedPreferences plannedDeparture;
    private TextView departureSummary;
    private Button editDeparture;
    private Object lastDepartureRecord;
    private boolean lastDeparturePast;
    private LinearLayout stack, openDurationOptions, timerCard;
    private Button openDurationControl, travelDurationControl, breakDurationControl;
    private boolean openDurationIsBreak;
    private Button oneOffBreakControl, tileSetupHelp, pulseSectionToggle, plannerHelp, reviewIntervals, intervalProfiles;
    private Button referenceZoneControl;
    private android.app.AlertDialog referenceZonePicker;
    private LinearLayout pulseSection;
    private LinearLayout oneOffBreakOptions;
    private TextView intervalHeading, timerPhase, countdown, endTime, nextInterval, pulse, status;
    private TextView preBreakNotice;
    private TextView activeReminderStatus, activeReminderRestriction;
    private int activeReminderStatusLabel, activeReminderRestrictionLabel;
    private LinearLayout batterySnapshotGroup;
    private TextView batteryLevel, batteryLow, systemPowerSaver;
    private BatterySnapshot batterySnapshot;
    private PowerSaverSnapshot powerSaverSnapshot;
    private int preBreakNoticeText;
    private long displayedEndTime;
    private ZoneId displayedEndZone;
    private ProgressBar progress;
    private int currentProgressColor;
    private int displayedPlanLabel, displayedPlanMinutes;
    private long spokenRemaining = -1;
    private boolean spokenIsBreak;
    private Button startTravel, startBreak, shortBreak, extendBreak, stop, travelReminders, breakReminders, reminderSettings, pauseDisplay;
    private ReminderAvailability reminderAvailability = ReminderAvailability.AVAILABLE;
    private record ReminderSettingsTarget(long startedAt, long end, boolean isBreak, String owner) {}
    private ReminderSettingsTarget returningFromReminderSettings;
    private int reminderStatusLabel, pendingReminderPermission;
    private Button normalDisplayTimeout;
    private long pauseDisplayUntilElapsed;
    private Button timerContrast;
    private boolean foreground, pauseDisplayOn, highContrastShown;
    private Button breakReadoutToggle;
    private boolean coarseBreakShown, spokenCoarse;
    private int displayedCoarseBucket;
    private SensorManager sensors;
    private boolean reading, pulsePermissionPending;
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
        plannedDeparture = getSharedPreferences(PlannedDeparture.STORE, MODE_PRIVATE);
        breakTemplates = getSharedPreferences(BreakTemplate.STORE, MODE_PRIVATE);
        if (saved == null && openCockpitIfRequested(getIntent())) {
            finish();
            return;
        }
        sensors = getSystemService(SensorManager.class);
        pulsePermissionPending = saved != null && saved.getBoolean(PULSE_PERMISSION_PENDING);
        pendingReminderPermission = saved == null ? 0 : saved.getInt(PENDING_REMINDER_PERMISSION);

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
        timerCard = card;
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

        breakReadoutToggle = button(R.string.break_readout_coarse, false, this::toggleBreakReadout);
        breakReadoutToggle.setSoundEffectsEnabled(false);
        breakReadoutToggle.setHapticFeedbackEnabled(false);
        breakReadoutToggle.setVisibility(View.GONE);
        departureSummary = label(stack, R.string.departure_unknown, 13, TEXT);
        editDeparture = button(R.string.departure_edit, false, this::openDeparturePlan);
        editDeparture.setSoundEffectsEnabled(false);
        editDeparture.setHapticFeedbackEnabled(false);
        startTravel = button(R.string.start_travel, true, () -> start(false));
        preBreakNotice = label(stack, R.string.pre_break_app_blocked, 13, AMBER);
        preBreakNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        preBreakNotice.setVisibility(View.GONE);
        startBreak = button(R.string.start_break, false, () -> {
            if (templatePreview == null) start(true);
        }, PAUSE_ACTION_OUTLINE);
        templatePreviewText = label(stack, R.string.template_title, 13, TEXT);
        confirmTemplate = button(R.string.start_break, false, this::startTemplate, PAUSE_ACTION_OUTLINE);
        confirmTemplate.setSoundEffectsEnabled(false);
        confirmTemplate.setHapticFeedbackEnabled(false);
        clearTemplate = button(R.string.template_clear_preview, false, () -> { templatePreview = null; refresh(); });
        clearTemplate.setSoundEffectsEnabled(false);
        clearTemplate.setHapticFeedbackEnabled(false);
        shortBreak = button(R.string.start_short_break, false, this::startShortBreak, PAUSE_ACTION_OUTLINE);
        oneOffBreakControl = button(R.string.one_off_break, false, this::toggleOneOffBreakChoices);
        oneOffBreakControl.setStateDescription(getText(R.string.duration_collapsed));
        oneOffBreakOptions = new LinearLayout(this);
        oneOffBreakOptions.setOrientation(LinearLayout.VERTICAL);
        oneOffBreakOptions.setVisibility(View.GONE);
        stack.addView(oneOffBreakOptions, row(0));
        extendBreak = button(R.string.extend_break, true, this::extend);
        stop = button(R.string.stop_timer, false, () -> {
            state.edit().remove(PauseReminder.END).remove(PauseReminder.BREAK).remove(STARTED_AT)
                .remove(PauseReminder.OWNER).apply();
            PauseReminder.schedule(this);
            refresh();
        });

        activeReminderStatus = label(stack, R.string.active_reminder_unknown, 13, MUTED);
        activeReminderRestriction = label(stack, R.string.active_reminder_app_blocked, 13, AMBER);
        for (TextView text : new TextView[]{activeReminderStatus, activeReminderRestriction}) {
            text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
            text.setVisibility(View.GONE);
        }

        pauseDisplay = button(R.string.pause_display_keep, false, this::togglePauseDisplay);
        normalDisplayTimeout = button(R.string.pause_display_normal, false, this::toggleNormalDisplayTimeout);
        normalDisplayTimeout.setSoundEffectsEnabled(false);
        normalDisplayTimeout.setHapticFeedbackEnabled(false);

        batterySnapshotGroup = new LinearLayout(this);
        batterySnapshotGroup.setOrientation(LinearLayout.VERTICAL);
        batterySnapshotGroup.setVisibility(View.GONE);
        stack.addView(batterySnapshotGroup, row(4));
        batteryLevel = label(batterySnapshotGroup, R.string.battery_level_unknown, 13, MUTED);
        batteryLow = label(batterySnapshotGroup, R.string.battery_low_suggestion, 13, AMBER);
        systemPowerSaver = label(batterySnapshotGroup, R.string.power_saver_unknown, 13, MUTED);
        systemPowerSaver.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);

        intervalHeading = section(R.string.plan_heading);
        editTemplates = button(R.string.template_title, false, this::openTemplates);
        editTemplates.setSoundEffectsEnabled(false);
        editTemplates.setHapticFeedbackEnabled(false);
        state.registerOnSharedPreferenceChangeListener(templateSessionGuard);
        timerContrast = button(R.string.timer_contrast_off, false, this::toggleTimerContrast);
        timerContrast.setSoundEffectsEnabled(false);
        timerContrast.setHapticFeedbackEnabled(false);
        travelDurationControl = durationButton(false);
        breakDurationControl = durationButton(true);
        reviewIntervals = button(R.string.interval_pair_title, false, this::openIntervalPair);
        reviewIntervals.setSoundEffectsEnabled(false);
        reviewIntervals.setHapticFeedbackEnabled(false);
        intervalProfiles = button(R.string.profiles_title, false, this::openIntervalProfiles);
        intervalProfiles.setSoundEffectsEnabled(false);
        intervalProfiles.setHapticFeedbackEnabled(false);
        referenceZoneControl = button(R.string.break_zone_setting, false, this::chooseBreakReferenceZone);
        referenceZoneControl.setSoundEffectsEnabled(false);
        referenceZoneControl.setHapticFeedbackEnabled(false);
        button(R.string.reset_intervals, false, this::resetIntervals);
        travelReminders = button(R.string.reminder_option_travel, false, () -> toggleReminders(false));
        breakReminders = button(R.string.reminder_option_break, false, () -> toggleReminders(true));
        travelReminders.setSoundEffectsEnabled(false);
        breakReminders.setSoundEffectsEnabled(false);
        travelReminders.setHapticFeedbackEnabled(false);
        breakReminders.setHapticFeedbackEnabled(false);
        status = label(stack, R.string.reminder_note, 12, MUTED);
        reminderSettings = button(R.string.reminder_settings, false, this::openReminderSettings);
        reminderAvailability = PauseReminder.availability(this);
        pulseSectionToggle = button(R.string.pulse_hide_section, false, this::togglePulseSection);
        pulseSectionToggle.setSoundEffectsEnabled(false);
        pulseSectionToggle.setHapticFeedbackEnabled(false);
        pulseSection = new LinearLayout(this);
        pulseSection.setOrientation(LinearLayout.VERTICAL);
        stack.addView(pulseSection, row(0));
        section(pulseSection, R.string.pulse_heading);
        pulse = label(pulseSection, R.string.pulse_hint, 13, MUTED);
        pulse.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button measure = button(pulseSection, getText(R.string.read_pulse), false);
        measure.setOnClickListener(v -> {
            // An action captured before hiding the section cannot start a measurement.
            if (pulseSection.getVisibility() == View.VISIBLE) requestPulse();
        });
        TextView safety = label(stack, R.string.safe_stop, 12, MUTED);
        safety.setLayoutParams(row(12));
        plannerHelp = button(R.string.planner_help_title, false, this::openPlannerHelp);
        plannerHelp.setSoundEffectsEnabled(false);
        plannerHelp.setHapticFeedbackEnabled(false);
        tileSetupHelp = button(R.string.tile_setup_help, false, this::openTileSetupHelp);
        tileSetupHelp.setSoundEffectsEnabled(false);
        tileSetupHelp.setHapticFeedbackEnabled(false);
        refresh();
        if (saved == null) revealIntervalsIfRequested(getIntent());
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(PENDING_REMINDER_PERMISSION, pendingReminderPermission);
        outState.putBoolean(PULSE_PERMISSION_PENDING, pulsePermissionPending);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!openCockpitIfRequested(intent)) revealIntervalsIfRequested(intent);
    }

    @Override protected void onDestroy() {
        state.unregisterOnSharedPreferenceChangeListener(templateSessionGuard);
        super.onDestroy();
    }

    private void openTemplates() {
        if (!foreground || templatePickerPending || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        templatePickerPending = true;
        startActivityForResult(new Intent(this, BreakTemplateActivity.class), REQUEST_TEMPLATE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_TEMPLATE || !templatePickerPending) return;
        templatePickerPending = false;
        if (resultCode != RESULT_OK || data == null || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        int slot = data.getIntExtra(BreakTemplate.EXTRA_SLOT, -1);
        String encoded = data.getStringExtra(BreakTemplate.EXTRA_VALUE);
        if (BreakTemplate.validSlot(slot) && encoded != null
                && encoded.equals(breakTemplates.getAll().get(BreakTemplate.key(slot)))
                && BreakTemplate.decode(encoded) != null) templatePreview = new TemplatePreview(slot, encoded);
        refresh();
    }

    private BreakTemplate currentTemplatePreview() {
        if (templatePreview == null) return null;
        var current = breakTemplates.getAll().get(BreakTemplate.key(templatePreview.slot()));
        return templatePreview.encoded().equals(current) ? BreakTemplate.decode(current) : null;
    }

    private boolean refreshTemplatePreview(long end) {
        boolean idle = end == 0 && DeparturePlanActivity.idleTimer(state.getAll());
        var preview = idle ? currentTemplatePreview() : null;
        if (preview == null) templatePreview = null;
        boolean show = foreground && preview != null;
        editTemplates.setVisibility(foreground && idle ? View.VISIBLE : View.GONE);
        templatePreviewText.setVisibility(show ? View.VISIBLE : View.GONE);
        confirmTemplate.setVisibility(show ? View.VISIBLE : View.GONE);
        clearTemplate.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            String label = getString(R.string.template_preview_value, preview.name(), preview.minutes());
            if (!label.contentEquals(templatePreviewText.getText())) templatePreviewText.setText(label);
        }
        return show;
    }

    private void startTemplate() {
        if (!foreground || confirmTemplate.getVisibility() != View.VISIBLE
                || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        var value = currentTemplatePreview();
        templatePreview = null;
        if (value == null) { refresh(); return; } // Never fall back to a normal start on a stale template tap.
        start(true, value.minutes(), System.currentTimeMillis());
    }

    private void openDeparturePlan() {
        if (!foreground || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        startActivity(new Intent(this, DeparturePlanActivity.class));
    }

    private void refreshDeparturePlan(long end, long nowMillis) {
        boolean accessible = foreground && end == 0 && DeparturePlanActivity.idleTimer(state.getAll());
        editDeparture.setVisibility(accessible ? View.VISIBLE : View.GONE);
        Object raw = accessible ? plannedDeparture.getAll().get(PlannedDeparture.VALUE) : null;
        departureSummary.setVisibility(raw != null ? View.VISIBLE : View.GONE);
        if (raw == null) {
            lastDepartureRecord = null;
            return;
        }
        var now = Instant.ofEpochMilli(nowMillis);
        var value = PlannedDeparture.decode(raw);
        boolean past = value != null && value.pastAt(now);
        if (!raw.equals(lastDepartureRecord) || lastDeparturePast != past) {
            departureSummary.setText(DeparturePlanActivity.summary(this, raw, now));
            lastDepartureRecord = raw;
            lastDeparturePast = past;
        }
    }

    private void openPlannerHelp() {
        if (!foreground || state.getLong(PauseReminder.END, 0) != 0) return;
        startActivity(new Intent(this, TileSetupHelpActivity.class)
            .putExtra(TileSetupHelpActivity.EXTRA_PLANNER_HELP, true));
    }

    private void openTileSetupHelp() {
        // Recheck at tap time: a previously visible control must not open over a running timer.
        if (!foreground || state.getLong(PauseReminder.END, 0) != 0) return;
        startActivity(new Intent(this, TileSetupHelpActivity.class));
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
        boolean idle = DeparturePlanActivity.idleTimer(state.getAll());
        batterySnapshot = idle ? BatterySnapshot.read(this) : null;
        powerSaverSnapshot = idle ? PowerSaverSnapshot.read(this) : null;
        if (openDurationOptions == null) {
            renderDurationControl(travelDurationControl, false, false);
            renderDurationControl(breakDurationControl, true, false);
        }
        reminderAvailability = PauseReminder.availability(this);
        ReminderSettingsTarget requested = returningFromReminderSettings;
        returningFromReminderSettings = null;
        ReminderSettingsTarget current = reminderSettingsTarget();
        boolean returned = requested != null && requested.equals(current);
        long end = current.end();
        if (ReminderAvailability.shouldRearmAfterAppSettings(returned,
                PauseReminder.enabled(state.getAll(), current.isBreak()), reminderAvailability, end, System.currentTimeMillis())) {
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
        batterySnapshot = null;
        powerSaverSnapshot = null;
        batterySnapshotGroup.setVisibility(View.GONE);
        activeReminderStatus.setVisibility(View.GONE);
        activeReminderRestriction.setVisibility(View.GONE);
        if (referenceZonePicker != null) referenceZonePicker.dismiss();
        referenceZonePicker = null;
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
        return section(stack, resource);
    }

    private TextView section(LinearLayout parent, int resource) {
        TextView view = label(parent, resource, 15, TEAL);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setAccessibilityHeading(true);
        view.setLayoutParams(row(16));
        return view;
    }

    private Button button(int resource, boolean primary, Runnable action) {
        return button(resource, primary, action, OUTLINE);
    }

    private Button button(int resource, boolean primary, Runnable action, int outline) {
        Button view = button(stack, getText(resource), primary, outline);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private Button button(LinearLayout parent, CharSequence label, boolean primary) {
        return button(parent, label, primary, OUTLINE);
    }

    private Button button(LinearLayout parent, CharSequence label, boolean primary, int outline) {
        Button view = new Button(this);
        view.setAllCaps(false);
        view.setText(label);
        view.setTextSize(14);
        view.setMinHeight(dp(48));
        view.setPadding(dp(10), dp(6), dp(10), dp(6));
        view.setBackgroundTintList(null);
        view.setStateListAnimator(null);
        paintButton(view, primary, outline, false);
        parent.addView(view, row(5));
        return view;
    }

    private void paintButton(Button view, boolean primary, int outline, boolean high) {
        view.setTextColor(high ? TimerContrast.FOREGROUND : primary ? INK : TEXT);
        view.setBackground(new RippleDrawable(
            ColorStateList.valueOf(high ? TimerContrast.RIPPLE : primary ? 0x440c151c : 0x4076ead3),
            shape(high ? TimerContrast.BACKGROUND : primary ? TEAL : SURFACE,
                high ? TimerContrast.FOREGROUND : primary ? Color.TRANSPARENT : outline, 25), null));
    }

    private boolean canToggleTimerContrast(long end, boolean isBreak) {
        // Do not add a new appearance control to an ongoing travel interval.
        return foreground && (end == 0 || isBreak);
    }

    private void toggleTimerContrast() {
        long end = state.getLong(PauseReminder.END, 0);
        if (!canToggleTimerContrast(end, state.getBoolean(PauseReminder.BREAK, false))) return;
        state.edit().putBoolean(TimerContrast.KEY, !state.getBoolean(TimerContrast.KEY, false)).apply();
        refresh();
    }

    private boolean refreshTimerContrast(long end, boolean isBreak) {
        boolean selected = state.getBoolean(TimerContrast.KEY, false);
        int label = selected ? R.string.timer_contrast_on : R.string.timer_contrast_off;
        if (!getText(label).toString().contentEquals(timerContrast.getText())) timerContrast.setText(label);
        timerContrast.setVisibility(canToggleTimerContrast(end, isBreak)
            ? View.VISIBLE : View.GONE);
        boolean high = selected && end != 0;
        if (high == highContrastShown) return false;
        highContrastShown = high;
        int text = high ? TimerContrast.FOREGROUND : TEXT;
        timerCard.setBackground(shape(high ? TimerContrast.BACKGROUND : SURFACE,
            high ? TimerContrast.FOREGROUND : OUTLINE, 22));
        countdown.setTextColor(text);
        endTime.setTextColor(text);
        nextInterval.setTextColor(high ? TimerContrast.FOREGROUND : MUTED);
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(high ? TimerContrast.TRACK : OUTLINE));
        paintButton(startTravel, true, OUTLINE, high);
        paintButton(startBreak, false, PAUSE_ACTION_OUTLINE, high);
        paintButton(shortBreak, false, PAUSE_ACTION_OUTLINE, high);
        paintButton(extendBreak, true, OUTLINE, high);
        paintButton(stop, false, OUTLINE, high);
        paintButton(breakReadoutToggle, false, OUTLINE, high);
        return true;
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
                    IntervalPair.edit(state).putInt(isBreak ? BREAK_MINUTES : TRAVEL_MINUTES, duration).apply();
                    refresh();
                    closeDurationOptions();
                    control.requestFocus();
                });
            }
            options.setVisibility(View.VISIBLE);
        });
        return control;
    }

    private void openIntervalPair() {
        if (!foreground || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        closeDurationOptions();
        closeOneOffBreakChoices();
        startActivity(new Intent(this, IntervalPairActivity.class));
    }

    private void openIntervalProfiles() {
        if (!foreground || !DeparturePlanActivity.idleTimer(state.getAll())) return;
        startActivity(new Intent(this, IntervalProfilesActivity.class));
    }

    private void chooseBreakReferenceZone() {
        if (!foreground || !DeparturePlanActivity.idleTimer(state.getAll())
                || referenceZonePicker != null && referenceZonePicker.isShowing()) return;
        var prefs = getSharedPreferences(BreakReferenceZone.STORE, MODE_PRIVATE);
        var original = prefs.getAll();
        var chosen = BreakReferenceZone.chosen(original.get(BreakReferenceZone.SELECTED));
        var zones = BreakReferenceZone.options();
        var choices = new String[zones.length + 1];
        choices[0] = getString(R.string.break_zone_off);
        int selected = 0;
        var locale = getResources().getConfiguration().getLocales().get(0);
        for (int i = 0; i < zones.length; i++) {
            var zone = ZoneId.of(zones[i]);
            choices[i + 1] = BreakReferenceZone.name(locale, zone);
            if (zone.equals(chosen)) selected = i + 1;
        }
        referenceZonePicker = new android.app.AlertDialog.Builder(this).setTitle(R.string.break_zone_setting)
            .setSingleChoiceItems(choices, selected, (dialog, item) -> {
                if (referenceZonePicker != dialog || !foreground || !DeparturePlanActivity.idleTimer(state.getAll())
                        || !original.equals(prefs.getAll())) { dialog.dismiss(); return; }
                var edit = prefs.edit();
                if (item == 0) edit.remove(BreakReferenceZone.SELECTED);
                else edit.putString(BreakReferenceZone.SELECTED, zones[item - 1]);
                edit.apply();
                dialog.dismiss();
                referenceZonePicker = null;
            }).setNegativeButton(R.string.interval_pair_cancel, null).show();
    }

    private void resetIntervals() {
        // Reset only the next interval settings, never the active timer or its reminder.
        IntervalPair.edit(state).remove(TRAVEL_MINUTES).remove(BREAK_MINUTES).apply();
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
            .putString(PauseReminder.OWNER, PauseReminder.newOwner())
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
        state.edit().putLong(PauseReminder.END, end + EXTEND_MS)
            .putString(PauseReminder.OWNER, PauseReminder.newOwner()).apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private void toggleNormalDisplayTimeout() {
        if (!foreground) return;
        boolean normal = !state.getBoolean(NORMAL_DISPLAY_TIMEOUT, false);
        state.edit().putBoolean(NORMAL_DISPLAY_TIMEOUT, normal).apply();
        // Re-enabling the option never restores a previous keep-awake request.
        pauseDisplayUntilElapsed = 0;
        applyPauseDisplayFlag(false);
        refresh();
    }

    private void togglePauseDisplay() {
        if (state.getBoolean(NORMAL_DISPLAY_TIMEOUT, false)) return;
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
        boolean normal = state.getBoolean(NORMAL_DISPLAY_TIMEOUT, false);
        boolean enabled = !normal && PausePlan.keepPauseDisplayOn(
            foreground, isBreak, end, now, pauseDisplayUntilElapsed, SystemClock.elapsedRealtime());
        if (!enabled) pauseDisplayUntilElapsed = 0;
        applyPauseDisplayFlag(enabled);
        pauseDisplay.setVisibility(!normal && PausePlan.canOfferPauseDisplay(foreground, isBreak, end, now)
            ? View.VISIBLE : View.GONE);
        int action = normal ? R.string.pause_display_allow_brief : R.string.pause_display_normal;
        if (!getText(action).equals(normalDisplayTimeout.getText())) normalDisplayTimeout.setText(action);
        normalDisplayTimeout.setVisibility(foreground ? View.VISIBLE : View.GONE);
    }

    private void toggleBreakReadout() {
        if (!foreground || !PauseCockpitState.active(state.getBoolean(PauseReminder.BREAK, false),
                state.getLong(PauseReminder.END, 0), System.currentTimeMillis())) return;
        BreakReadout.toggle(state);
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
        boolean activeBreak = isBreak && seconds > 0;
        boolean coarse = activeBreak && BreakReadout.enabled(state);
        int bucket = coarse ? BreakReadout.bucket(end, now) : 0;
        boolean modeChanged = coarse != coarseBreakShown;
        if (modeChanged) {
            countdown.setTextSize(coarse ? 18 : 31);
            coarseBreakShown = coarse;
        }
        int action = coarse ? R.string.break_readout_exact : R.string.break_readout_coarse;
        if (!getText(action).toString().contentEquals(breakReadoutToggle.getText())) {
            breakReadoutToggle.setText(action);
        }
        breakReadoutToggle.setVisibility(foreground && activeBreak ? View.VISIBLE : View.GONE);
        if (coarse) {
            if (modeChanged || displayedCoarseBucket != bucket) {
                countdown.setText(BreakReadout.text(this, bucket));
                displayedCoarseBucket = bucket;
            }
        } else if (end == 0) countdown.setText(R.string.timer_dash);
        else countdown.setText(getString(R.string.clock_value, seconds / 60, seconds % 60));
        long spokenValue = coarse ? bucket : seconds;
        if (spokenRemaining != spokenValue || spokenIsBreak != isBreak || spokenCoarse != coarse) {
            timerPhase.setContentDescription(coarse
                ? getString(R.string.break_readout_spoken, BreakReadout.text(this, bucket))
                : seconds > 0 ? spokenCountdown(isBreak, seconds) : null);
            spokenRemaining = spokenValue;
            spokenIsBreak = isBreak;
            spokenCoarse = coarse;
        }

        boolean contrastChanged = refreshTimerContrast(end, isBreak);
        int color = highContrastShown ? TimerContrast.FOREGROUND
            : end == 0 ? MUTED : (isBreak || seconds == 0 ? AMBER : TEAL);
        if (contrastChanged || currentProgressColor != color) {
            int phaseSurface = color == AMBER ? BREAK_PHASE_SURFACE
                : color == TEAL ? TRAVEL_PHASE_SURFACE : INK;
            timerPhase.setBackground(shape(highContrastShown ? TimerContrast.BACKGROUND : phaseSurface,
                highContrastShown ? TimerContrast.FOREGROUND : Color.TRANSPARENT, 10));
            timerPhase.setTextColor(color);
            progress.setProgressTintList(ColorStateList.valueOf(color));
            currentProgressColor = color;
        }
        boolean showProgress = !coarse && startedAt > 0 && end > startedAt;
        progress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
        if (showProgress) {
            double elapsed = (double) (now - startedAt) / (end - startedAt);
            progress.setProgress((int) Math.round(100 * Math.max(0, Math.min(1, elapsed))));
        }
        refreshDeparturePlan(end, now);
        reviewIntervals.setVisibility(foreground && DeparturePlanActivity.idleTimer(state.getAll()) ? View.VISIBLE : View.GONE);
        tileSetupHelp.setVisibility(foreground && end == 0 ? View.VISIBLE : View.GONE);
        plannerHelp.setVisibility(foreground && end == 0 ? View.VISIBLE : View.GONE);
        stop.setVisibility(end == 0 ? View.GONE : View.VISIBLE);
        startTravel.setVisibility(end == 0 || (isBreak && seconds == 0) ? View.VISIBLE : View.GONE);
        boolean templateShown = refreshTemplatePreview(end);
        startBreak.setVisibility(!templateShown && (end == 0 || !isBreak) ? View.VISIBLE : View.GONE);
        shortBreak.setVisibility(canStartShortBreak(end) ? View.VISIBLE : View.GONE);
        boolean oneOffAvailable = foreground && end == 0;
        oneOffBreakControl.setVisibility(oneOffAvailable ? View.VISIBLE : View.GONE);
        if (!oneOffAvailable) closeOneOffBreakChoices();
        refreshPauseDisplay(isBreak, end, now);
        refreshEndTime(end, seconds > 0);
        intervalProfiles.setVisibility(reviewIntervals.getVisibility());
        referenceZoneControl.setVisibility(reviewIntervals.getVisibility());
        refreshPlannedInterval(end, isBreak);
        extendBreak.setVisibility(canExtend(end, startedAt, now, isBreak) ? View.VISIBLE : View.GONE);
        refreshReminders(end, isBreak, now);
        refreshPulseSection(end);
    }

    private void refreshReminders(long end, boolean isBreak, long now) {
        var snapshot = state.getAll();
        renderActiveReminder(foreground ? ActiveReminderIntent.read(snapshot, now) : null);
        boolean travelEnabled = PauseReminder.enabled(snapshot, false);
        boolean breakEnabled = PauseReminder.enabled(snapshot, true);
        renderReminderOption(travelReminders, R.string.reminder_option_travel, travelEnabled);
        renderReminderOption(breakReminders, R.string.reminder_option_break, breakEnabled);
        boolean canOpen = foreground && ReminderAvailability.canOpenSettings(end, isBreak);
        // This is a pre-start explanation, not a notification test or a delivery prediction.
        int preBreakText = 0;
        if (foreground && breakEnabled && DeparturePlanActivity.idleTimer(snapshot)) {
            if (reminderAvailability == ReminderAvailability.APP_BLOCKED) {
                preBreakText = R.string.pre_break_app_blocked;
            } else if (reminderAvailability == ReminderAvailability.CHANNEL_BLOCKED) {
                preBreakText = R.string.pre_break_channel_blocked;
            }
        }
        if (preBreakText != 0 && preBreakText != preBreakNoticeText) {
            preBreakNotice.setText(preBreakText);
            preBreakNoticeText = preBreakText;
        }
        preBreakNotice.setVisibility(preBreakText != 0 ? View.VISIBLE : View.GONE);
        refreshBatterySnapshot(foreground && DeparturePlanActivity.idleTimer(snapshot));
        final int statusText;
        if (reminderAvailability == ReminderAvailability.APP_BLOCKED) {
            statusText = R.string.reminder_app_blocked;
        } else if (reminderAvailability == ReminderAvailability.CHANNEL_BLOCKED) {
            statusText = R.string.reminder_channel_blocked;
        } else {
            statusText = travelEnabled || breakEnabled ? R.string.reminder_note : 0;
        }
        status.setVisibility(canOpen && statusText != 0 ? View.VISIBLE : View.GONE);
        if (statusText != 0 && statusText != reminderStatusLabel) {
            status.setText(statusText);
            reminderStatusLabel = statusText;
        }
        reminderSettings.setVisibility(canOpen && reminderAvailability != ReminderAvailability.AVAILABLE
            ? View.VISIBLE : View.GONE);
    }

    private void renderActiveReminder(ActiveReminderIntent active) {
        int statusText = active == null ? 0 : switch (active) {
            case PLANNED -> R.string.active_reminder_planned;
            case OFF -> R.string.active_reminder_off;
            case UNKNOWN -> R.string.active_reminder_unknown;
        };
        int restrictionText = active == null || active == ActiveReminderIntent.OFF ? 0
            : reminderAvailability == ReminderAvailability.APP_BLOCKED ? R.string.active_reminder_app_blocked
            : reminderAvailability == ReminderAvailability.CHANNEL_BLOCKED ? R.string.active_reminder_channel_blocked
            : 0;
        if (statusText != 0 && activeReminderStatusLabel != statusText) activeReminderStatus.setText(statusText);
        if (restrictionText != 0 && activeReminderRestrictionLabel != restrictionText)
            activeReminderRestriction.setText(restrictionText);
        activeReminderStatusLabel = statusText;
        activeReminderRestrictionLabel = restrictionText;
        int statusColor = highContrastShown ? TimerContrast.FOREGROUND : MUTED;
        int restrictionColor = highContrastShown ? TimerContrast.FOREGROUND : AMBER;
        if (activeReminderStatus.getCurrentTextColor() != statusColor) activeReminderStatus.setTextColor(statusColor);
        if (activeReminderRestriction.getCurrentTextColor() != restrictionColor)
            activeReminderRestriction.setTextColor(restrictionColor);
        activeReminderStatus.setVisibility(statusText == 0 ? View.GONE : View.VISIBLE);
        activeReminderRestriction.setVisibility(restrictionText == 0 ? View.GONE : View.VISIBLE);
    }

    private void refreshBatterySnapshot(boolean idle) {
        // Only a single read on foreground entry; do not retain a reading after any interval starts.
        if (!idle) {
            batterySnapshot = null;
            powerSaverSnapshot = null;
        }
        if (batterySnapshot == null) {
            batterySnapshotGroup.setVisibility(View.GONE);
            return;
        }
        String text = batterySnapshot.percent() == null ? getString(R.string.battery_level_unknown)
            : getString(R.string.battery_level_snapshot, batterySnapshot.percent());
        if (!text.contentEquals(batteryLevel.getText())) batteryLevel.setText(text);
        batteryLow.setVisibility(Boolean.TRUE.equals(batterySnapshot.systemLow()) ? View.VISIBLE : View.GONE);
        int saverLabel = switch (powerSaverSnapshot == null ? PowerSaverSnapshot.UNKNOWN : powerSaverSnapshot) {
            case ON -> R.string.power_saver_on;
            case OFF -> R.string.power_saver_off;
            case UNKNOWN -> R.string.power_saver_unknown;
        };
        if (!getText(saverLabel).toString().contentEquals(systemPowerSaver.getText()))
            systemPowerSaver.setText(saverLabel);
        batterySnapshotGroup.setVisibility(View.VISIBLE);
    }

    private void renderReminderOption(Button control, int label, boolean enabled) {
        int stateText = !enabled ? R.string.reminder_option_off
            : reminderAvailability == ReminderAvailability.AVAILABLE ? R.string.reminder_option_on
            : R.string.reminder_option_blocked;
        String text = getString(stateText, getText(label));
        if (!text.contentEquals(control.getText())) control.setText(text);
        control.setEnabled(pendingReminderPermission == 0);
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

    private void toggleReminders(boolean isBreak) {
        if (!foreground || pendingReminderPermission != 0) return;
        boolean enabled = PauseReminder.enabled(state.getAll(), isBreak);
        reminderAvailability = PauseReminder.availability(this);
        if (enabled) {
            setReminders(isBreak, false);
        } else if (!PauseReminder.hasRuntimePermission(this)) {
            if (canOpenReminderSettings()) {
                pendingReminderPermission = isBreak ? REQUEST_BREAK_NOTIFICATIONS : REQUEST_TRAVEL_NOTIFICATIONS;
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, pendingReminderPermission);
            }
        } else if (reminderAvailability == ReminderAvailability.AVAILABLE || canOpenReminderSettings()) {
            // Keep the user's local choice separate from Android's notification controls.
            setReminders(isBreak, true);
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
        if (!launchReminderSettings(appSettings)) {
            Toast.makeText(this, R.string.reminder_settings_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private ReminderSettingsTarget reminderSettingsTarget() {
        var snapshot = state.getAll();
        return new ReminderSettingsTarget(snapshot.get(STARTED_AT) instanceof Long start ? start : 0L,
            snapshot.get(PauseReminder.END) instanceof Long end ? end : 0L,
            Boolean.TRUE.equals(snapshot.get(PauseReminder.BREAK)),
            snapshot.get(PauseReminder.OWNER) instanceof String owner ? owner : null);
    }

    private boolean launchReminderSettings(Intent intent) {
        ReminderSettingsTarget target = reminderSettingsTarget();
        try {
            startActivity(intent);
            returningFromReminderSettings = target;
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void setReminders(boolean isBreak, boolean enabled) {
        state.edit().putBoolean(PauseReminder.preferenceKey(isBreak), enabled).apply();
        reminderAvailability = PauseReminder.availability(this);
        // The other choice must not replace an already-scheduled alarm or dismiss its notification.
        ReminderSettingsTarget current = reminderSettingsTarget();
        if (current.end() != 0 && current.isBreak() == isBreak) PauseReminder.schedule(this);
        refresh();
    }

    private boolean canTogglePulseSection(long end) {
        return foreground && end == 0 && !reading && !pulsePermissionPending;
    }

    private void togglePulseSection() {
        long end = state.getLong(PauseReminder.END, 0);
        if (!canTogglePulseSection(end)) return;
        state.edit().putBoolean(TIMER_ONLY, !state.getBoolean(TIMER_ONLY, false)).apply();
        refreshPulseSection(end);
    }

    private void refreshPulseSection(long end) {
        boolean hidden = state.getBoolean(TIMER_ONLY, false) && !reading && !pulsePermissionPending;
        pulseSection.setVisibility(hidden ? View.GONE : View.VISIBLE);
        pulseSection.setImportantForAccessibility(hidden
            ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        int action = hidden ? R.string.pulse_show_section : R.string.pulse_hide_section;
        if (!getText(action).equals(pulseSectionToggle.getText())) pulseSectionToggle.setText(action);
        pulseSectionToggle.setVisibility(foreground && end == 0 ? View.VISIBLE : View.GONE);
        pulseSectionToggle.setEnabled(canTogglePulseSection(end));
    }

    private String pulsePermission() {
        return Build.VERSION.SDK_INT >= 36 ? READ_HEART_RATE : Manifest.permission.BODY_SENSORS;
    }

    private void requestPulse() {
        if (checkSelfPermission(pulsePermission()) != PackageManager.PERMISSION_GRANTED) {
            pulsePermissionPending = true;
            refreshPulseSection(state.getLong(PauseReminder.END, 0));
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
        if ((code == REQUEST_TRAVEL_NOTIFICATIONS || code == REQUEST_BREAK_NOTIFICATIONS)
                && code == pendingReminderPermission) {
            pendingReminderPermission = 0;
            if (granted && PauseReminder.hasRuntimePermission(this)) {
                setReminders(code == REQUEST_BREAK_NOTIFICATIONS, true);
            } else {
                reminderAvailability = PauseReminder.availability(this);
                refresh();
            }
        }
        if (code == REQUEST_PULSE) {
            pulsePermissionPending = false;
            if (granted) beginPulse();
            else pulse.setText(R.string.pulse_unavailable);
            refreshPulseSection(state.getLong(PauseReminder.END, 0));
        }
    }
}
