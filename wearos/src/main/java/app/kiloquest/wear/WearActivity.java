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
import android.graphics.Rect;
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
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;

public final class WearActivity extends Activity {
    private static final String READ_HEART_RATE = "android.permission.health.READ_HEART_RATE";
    private static final int REQUEST_NOTIFICATIONS = 51;
    private static final int REQUEST_PULSE = 52;
    private static final String TRAVEL_MINUTES = "travel_minutes";
    private static final String BREAK_MINUTES = "break_minutes";
    private static final String PULSE_VISIBLE = "optional_pulse_visible";
    private static final String NEXT_BREAK_MINUTES = "next_break_minutes";
    private static final String DEPARTURE_TIME = "manual_departure_time";
    private static final String DEPARTURE_ZONE = "manual_departure_zone";
    private static final String STAMP_STORE = "watch_trip_day_stamps";
    private static final String STAMP_DAYS = "days";
    private static final TripStampLedger STAMPS = new TripStampLedger();
    private static final java.util.concurrent.Executor STAMP_DISK =
        java.util.concurrent.Executors.newSingleThreadExecutor();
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
    private Button lastPause;
    private ScrollView plannerScroll;
    private LinearLayout stack, openDurationOptions;
    private Button openDurationControl, travelDurationControl, breakDurationControl;
    private boolean openDurationIsBreak;
    private Button appLanguageControl, breakEndEstimateControl;
    private TextView breakEndEstimateText;
    private BreakEndEstimate breakEndEstimate;
    private android.app.AlertDialog appLanguagePicker;
    private final LanguageFocusReturn languageFocus = new LanguageFocusReturn();
    private TextView pulseHeading, pulseDisclosure;
    private Button departureToday, departureTomorrow, departureClear;
    private TextView departureSummary, departureError;
    private android.app.TimePickerDialog departurePicker;
    private SharedPreferences stampStore;
    private Button stampOpen, stampSave, stampClose;
    private TextView stampSummary, stampResult;
    private boolean stampsOpen, stampSaving;
    private long stampPanelRevision;
    private java.time.LocalDate displayedStampDay;
    private int stampResultLabel;
    private long departureGeneration;
    private final IntervalPairDraft intervalPair = new IntervalPairDraft();
    private Button pairOpen, pairDrive, pairPause, pairApply, pairCancel;
    private TextView pairCurrent, pairProposed;
    private final PauseStopConfirmation pauseStop = new PauseStopConfirmation();
    private TextView stopQuestion;
    private Button keepPause, confirmStop;
    private final PracticePause practice = new PracticePause();
    private PracticePause.Step renderedPractice = PracticePause.Step.CLOSED;
    private Button practiceOpen, practiceNext, practiceClose;
    private TextView practicePreview;
    private Button pulseToggle, pulseRead;
    private LocaleManager selectedLocaleManager;
    private final PlannerBatteryCheck batteryCheck = new PlannerBatteryCheck();
    private IntervalPairDraft.Source resetDraft;
    private Button extensionUndoAction;
    private PauseExtensionUndo extensionUndo;
    private Button resetOpen, resetCancel, resetApply, resetUndoAction;
    private Button migrationReviewAction;
    private TextView migrationReviewDetail;
    private final IntervalMigrationReview migrationReview = new IntervalMigrationReview();
    private IntervalPairDraft.Source resetUndo;
    private TextView resetPreview;
    private Button batteryCheckAction;
    private TextView batteryCheckText;
    private Button nextBreakOpen, nextBreakClear;
    private LinearLayout nextBreakOptions;
    private TextView nextBreakSummary;
    private boolean nextBreakEditing;
    private Button oneOffBreakControl;
    private LinearLayout oneOffBreakOptions;
    private TextView intervalHeading, timerPhase, countdown, endTime, nextInterval, pulse, status;
    private ClockLabelKey displayedEndClock;
    private ProgressBar progress;
    private int currentProgressColor;
    private LinearLayout timerCard;
    private Button plannerContrastAction;
    private SharedPreferences plannerAppearance;
    private boolean plannerContrast;
    private final java.util.IdentityHashMap<Button, android.graphics.drawable.Drawable> timerButtonBackgrounds =
        new java.util.IdentityHashMap<>();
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
    private SensorEventListener pulseListener;

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); ui.postDelayed(this, 500); }
    };

    private final Runnable pulseTimeout = () -> {
        stopPulse();
        if (pulseAllowed()) pulse.setText(R.string.pulse_unavailable);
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
        timerCard = card;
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
        endTime.setSingleLine(false);
        endTime.setEllipsize(null);
        endTime.setLayoutParams(row(6));
        endTime.setVisibility(View.GONE);
        nextInterval = label(card, R.string.plan_next_break, 12, MUTED);
        nextInterval.setLayoutParams(row(7));
        nextInterval.setBackground(shape(INK, Color.TRANSPARENT, 10));
        nextInterval.setPadding(dp(3), dp(3), dp(3), dp(3));
        nextInterval.setVisibility(View.GONE);

        startTravel = button(R.string.start_travel, true, () -> start(false));
        startBreak = button(R.string.start_break, false, this::startRegularBreak);
        shortBreak = button(R.string.start_short_break, false, this::startShortBreak);
        oneOffBreakControl = button(R.string.one_off_break, false, this::toggleOneOffBreakChoices);
        oneOffBreakControl.setStateDescription(getText(R.string.duration_collapsed));
        oneOffBreakOptions = new LinearLayout(this);
        oneOffBreakOptions.setOrientation(LinearLayout.VERTICAL);
        oneOffBreakOptions.setVisibility(View.GONE);
        stack.addView(oneOffBreakOptions, row(0));
        extendBreak = button(R.string.extend_break, true, this::extend);
        extensionUndoAction = practiceButton(R.string.break_extension_undo, this::undoExtension);
        extensionUndoAction.setVisibility(View.GONE);
        stop = button(R.string.stop_timer, false, this::requestStop);
        stopQuestion = label(stack, R.string.stop_pause_question, 14, TEXT);
        stopQuestion.setAccessibilityHeading(true);
        stopQuestion.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        keepPause = button(R.string.stop_pause_keep, false, () -> {
            pauseStop.cancel();
            refresh();
            if (stop.isShown()) stop.requestFocus();
        });
        confirmStop = button(R.string.stop_pause_confirm, false, this::confirmPauseStop);
        for (var control : new Button[]{stop, keepPause, confirmStop}) {
            control.setSoundEffectsEnabled(false);
            control.setHapticFeedbackEnabled(false);
        }
        lastPause = button(R.string.cockpit_last_pause, false, () -> {
            if (foreground && state.getLong(PauseReminder.END, 0) <= System.currentTimeMillis()
                    && LastPauseClosure.LOCAL.closure(SystemClock.elapsedRealtime()) != null) {
                startActivity(new Intent(this, PauseCockpitActivity.class)
                    .putExtra(PauseCockpitActivity.SHOW_LAST_PAUSE, true));
            }
        });
        lastPause.setSoundEffectsEnabled(false);
        lastPause.setHapticFeedbackEnabled(false);
        lastPause.setVisibility(View.GONE);

        breakEndEstimateControl = button(R.string.break_estimate_action, false, this::showBreakEndEstimate);
        breakEndEstimateControl.setSoundEffectsEnabled(false);
        breakEndEstimateControl.setHapticFeedbackEnabled(false);
        breakEndEstimateText = label(stack, R.string.break_estimate_action, 13, TEXT);
        breakEndEstimateText.setVisibility(View.GONE);
        breakEndEstimateText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        pauseDisplay = button(R.string.pause_display_keep, false, this::togglePauseDisplay);

        plannerAppearance = getSharedPreferences(CockpitContrastPalette.STORE, MODE_PRIVATE);
        plannerContrastAction = practiceButton(R.string.cockpit_contrast_on, () -> {
            if (!foreground || !plannerContrastAction.isShown() || !idleForNewSettings(state.getAll())) return;
            plannerAppearance.edit().putBoolean(CockpitContrastPalette.KEY, !plannerContrast).apply();
            loadPlannerContrast();
            refresh();
        });

        batteryCheckAction = practiceButton(R.string.battery_check_open, this::toggleBatteryCheck);
        batteryCheckText = label(stack, R.string.battery_check_unknown, 13, TEXT);
        batteryCheckText.setVisibility(View.GONE);
        batteryCheckText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        intervalHeading = section(R.string.plan_heading);
        travelDurationControl = durationButton(false);
        breakDurationControl = durationButton(true);
        pairOpen = practiceButton(R.string.interval_pair_open, this::openIntervalPair);
        pairCurrent = label(stack, R.string.interval_pair_stale, 12, TEXT);
        pairProposed = label(stack, R.string.interval_pair_stale, 13, TEXT);
        pairProposed.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pairDrive = practiceButton(R.string.interval_pair_next_drive, () -> advanceIntervalPair(false));
        pairPause = practiceButton(R.string.interval_pair_next_pause, () -> advanceIntervalPair(true));
        pairApply = practiceButton(R.string.interval_pair_apply, this::applyIntervalPair);
        pairCancel = practiceButton(R.string.interval_pair_cancel, () -> {
            intervalPair.cancel();
            refresh();
            if (pairOpen.isShown()) pairOpen.requestFocus();
        });
        appLanguageControl = button(R.string.app_language_setting, false, this::chooseAppLanguage);
        appLanguageControl.setSoundEffectsEnabled(false);
        appLanguageControl.setHapticFeedbackEnabled(false);
        resetOpen = practiceButton(R.string.reset_intervals, this::openIntervalReset);
        resetPreview = label(stack, R.string.interval_reset_review, 13, TEXT);
        resetPreview.setText(getString(R.string.interval_reset_review,
            PausePlan.defaultMinutes(false), PausePlan.defaultMinutes(true)));
        resetCancel = practiceButton(R.string.interval_pair_cancel, () -> {
            resetDraft = null;
            refresh();
            if (resetOpen.isShown()) resetOpen.requestFocus();
        });
        resetApply = practiceButton(R.string.interval_reset_confirm, this::confirmIntervalReset);
        resetUndoAction = practiceButton(R.string.interval_reset_undo, this::undoIntervalReset);
        migrationReviewAction = practiceButton(R.string.interval_migration_open, () -> {
            boolean idle = foreground && idleForNewSettings(state.getAll());
            migrationReview.toggle(idle && migrationReviewAction.isShown());
            renderMigrationReview(idle);
        });
        migrationReviewDetail = label(stack, R.string.interval_migration_open, 13, TEXT);
        migrationReviewDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        migrationReviewDetail.setVisibility(View.GONE);
        renderIntervalReset(false);
        reminders = button(R.string.reminders_off, false, this::toggleReminders);
        status = label(stack, R.string.reminder_note, 12, MUTED);
        reminderSettings = button(R.string.reminder_settings, false, this::openReminderSettings);
        reminderAvailability = PauseReminder.availability(this);
        pulseToggle = button(R.string.pulse_show, false, this::togglePulseVisibility);
        pulseToggle.setSoundEffectsEnabled(false);
        pulseToggle.setHapticFeedbackEnabled(false);
        pulseHeading = section(R.string.pulse_heading);
        pulseDisclosure = label(stack, R.string.pulse_disclosure, 12, TEXT);
        pulse = label(stack, R.string.pulse_hint, 13, MUTED);
        pulse.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        pulseRead = button(R.string.read_pulse, false, this::requestPulse);
        pulseRead.setSoundEffectsEnabled(false);
        pulseRead.setHapticFeedbackEnabled(false);
        departureToday = practiceButton(R.string.departure_memo_today, () -> chooseDeparture(0));
        departureTomorrow = practiceButton(R.string.departure_memo_tomorrow, () -> chooseDeparture(1));
        departureSummary = label(stack, R.string.departure_memo_remove, 12, TEXT);
        departureSummary.setSingleLine(false);
        departureSummary.setEllipsize(null);
        departureError = label(stack, R.string.departure_memo_error, 12, TEXT);
        departureError.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        departureError.setVisibility(View.GONE);
        departureClear = practiceButton(R.string.departure_memo_remove, () -> {
            if (!foreground || !idleForNewSettings(state.getAll())) return;
            state.edit().remove(DEPARTURE_TIME).remove(DEPARTURE_ZONE).apply();
            departureError.setVisibility(View.GONE);
            refresh();
            departureToday.requestFocus();
        });
        stampStore = getSharedPreferences(STAMP_STORE, MODE_PRIVATE);
        stampOpen = practiceButton(R.string.trip_stamp_open, () -> {
            if (!foreground || !idleForNewSettings(state.getAll())) return;
            stampsOpen = true;
            stampPanelRevision++;
            renderStamps(true);
            if (stampSave.isShown() && stampSave.isEnabled()) stampSave.requestFocus();
            else stampClose.requestFocus();
        });
        stampSummary = label(stack, R.string.trip_stamp_empty, 12, TEXT);
        stampSummary.setSingleLine(false);
        stampResult = label(stack, R.string.trip_stamp_not_confirmed, 12, TEXT);
        stampResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        stampSave = practiceButton(R.string.trip_stamp_save, this::saveTripStamp);
        stampClose = practiceButton(R.string.trip_stamp_close, () -> {
            closeStamps();
            renderStamps(foreground && idleForNewSettings(state.getAll()));
            if (stampOpen.isShown()) stampOpen.requestFocus();
        });

        nextBreakOpen = practiceButton(R.string.next_break_open, () -> {
            if (!foreground || !idleForNewSettings(state.getAll())) return;
            nextBreakEditing = !nextBreakEditing;
            refresh();
        });
        nextBreakSummary = label(stack, R.string.next_break_open, 12, TEXT);
        nextBreakSummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        nextBreakOptions = new LinearLayout(this);
        nextBreakOptions.setOrientation(LinearLayout.VERTICAL);
        nextBreakOptions.setVisibility(View.GONE);
        stack.addView(nextBreakOptions, row(0));
        nextBreakClear = practiceButton(R.string.next_break_remove, () -> {
            if (!foreground || !idleForNewSettings(state.getAll())) return;
            state.edit().remove(NEXT_BREAK_MINUTES).apply();
            nextBreakEditing = false;
            refresh();
            if (nextBreakOpen.isShown()) nextBreakOpen.requestFocus();
        });

        practiceOpen = practiceButton(R.string.practice_open, this::advancePractice);
        practicePreview = label(stack, R.string.practice_ready, 13, TEXT);
        practicePreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        practiceNext = practiceButton(R.string.practice_start, this::advancePractice);
        practiceClose = practiceButton(R.string.practice_close, () -> {
            practice.close();
            renderPractice(practiceAvailable());
            if (practiceOpen.isShown()) practiceOpen.requestFocus();
        });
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
        // Re-read the clock format on return from system settings.
        displayedEndClock = null;
        ui.removeCallbacks(tick);
        tick.run();
    }

    @Override protected void onResume() {
        super.onResume();
        if (plannerScroll == null) return;
        foreground = true;
        loadPlannerContrast();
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
        extensionUndo = null;
        extensionUndoAction.setVisibility(View.GONE);
        nextBreakEditing = false;
        renderNextBreak(false);
        renderBatteryCheck(false);
        renderMigrationReview(false);
        renderIntervalReset(false);
        closeStamps();
        renderStamps(false);
        if (departurePicker != null) {
            var picker = departurePicker;
            departurePicker = null;
            picker.dismiss();
        }
        departureError.setVisibility(View.GONE);
        intervalPair.cancel();
        renderIntervalPair(false, null);
        pauseStop.cancel();
        refreshStopConfirmation(false, null, 0, 0);
        renderPractice(false);
        refreshPulseUi(false);
        languageFocus.clear();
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
        ui.removeCallbacks(tick);
        refreshPulseUi(false);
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
        if (!isBreak) control.setSingleLine(false);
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
                    resetUndo = null;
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
        return PracticePause.idleTimerSnapshot(values, PauseReminder.END, PauseReminder.BREAK, STARTED_AT);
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
        languageFocus.clear();
        // Dismissal without an explicit valid choice includes Back and the neutral action.
        var picker = new android.app.AlertDialog.Builder(this).setTitle(R.string.app_language_setting)
            .setSingleChoiceItems(labels, selected, (dialog, item) -> {
                if (appLanguagePicker != dialog || !foreground || !idleForNewSettings(state.getAll())
                        || !original.equals(manager.getApplicationLocales())) { dialog.dismiss(); return; }
                appLanguagePicker = null; // Valid selection is not cancellation, even if unchanged.
                dialog.dismiss();
                if (!values[item].equals(original)) manager.setApplicationLocales(values[item]);
            }).setNegativeButton(R.string.app_language_cancel, null).create();
        picker.setOnDismissListener(dialog -> {
            if (appLanguagePicker != picker) return;
            appLanguagePicker = null;
            languageFocus.dismissed(foreground && idleForNewSettings(state.getAll())
                && original.equals(manager.getApplicationLocales()), false);
            appLanguageControl.post(this::returnLanguageFocus);
        });
        appLanguagePicker = picker;
        picker.show();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && appLanguageControl != null) appLanguageControl.post(this::returnLanguageFocus);
    }

    private void returnLanguageFocus() {
        var accessibility = getSystemService(AccessibilityManager.class);
        var target = languageFocus.take(foreground && appLanguagePicker == null && selectedLocaleManager != null
                && idleForNewSettings(state.getAll()), hasWindowFocus(),
            accessibility != null && accessibility.isEnabled() && accessibility.isTouchExplorationEnabled(),
            visibleForLanguageReturn(appLanguageControl), visibleForLanguageReturn(status),
            visibleForLanguageReturn(pulseHeading));
        View view = switch (target) {
            case LANGUAGE -> appLanguageControl;
            case REMINDER_STATUS -> status;
            case PULSE_HEADING -> pulseHeading;
            case NONE -> null;
        };
        if (view != null) view.performAccessibilityAction(
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
    }

    private static boolean visibleForLanguageReturn(View view) {
        return view != null && view.isShown() && view.getGlobalVisibleRect(new Rect());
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

    private void openIntervalReset() {
        var current = state.getAll();
        if (!foreground || !idleForNewSettings(current)) return;
        resetDraft = pairSource(current);
        renderIntervalReset(true);
        resetCancel.requestFocus();
    }

    private void confirmIntervalReset() {
        var current = state.getAll();
        if (!IntervalResetReview.matches(resetDraft, pairSource(current),
                foreground && idleForNewSettings(current))) {
            renderIntervalReset(false);
            return;
        }
        resetUndo = IntervalResetUndo.receipt(pairSource(current));
        resetDraft = null;
        breakEndEstimate = null;
        state.edit().remove(TRAVEL_MINUTES).remove(BREAK_MINUTES).apply();
        closeDurationOptions();
        refresh();
        resetOpen.requestFocus();
    }

    private void undoIntervalReset() {
        var current = state.getAll();
        var previous = resetUndo;
        resetUndo = null;
        if (resetDraft == null && IntervalResetUndo.canRestore(previous, pairSource(current),
                foreground && idleForNewSettings(current))) {
            var editor = state.edit();
            if (previous.drive() == null) editor.remove(TRAVEL_MINUTES);
            else editor.putInt(TRAVEL_MINUTES, previous.drive());
            if (previous.pause() == null) editor.remove(BREAK_MINUTES);
            else editor.putInt(BREAK_MINUTES, previous.pause());
            editor.apply();
            breakEndEstimate = null;
        }
        refresh();
        if (resetOpen.isShown()) resetOpen.requestFocus();
    }

    private void renderMigrationReview(boolean idle) {
        var standard = pairSource(state.getAll());
        var values = migrationReview.render(idle, standard);
        migrationReviewAction.setVisibility(idle && standard != null ? View.VISIBLE : View.GONE);
        int action = values == null ? R.string.interval_migration_open : R.string.interval_migration_close;
        if (!getText(action).toString().contentEquals(migrationReviewAction.getText())) {
            migrationReviewAction.setText(action);
        }
        migrationReviewDetail.setVisibility(values == null ? View.GONE : View.VISIBLE);
        if (values == null) return;
        String text = getString(R.string.interval_migration_values, values.drive(), values.pause(),
            getText(R.string.plan_heading));
        if (!text.contentEquals(migrationReviewDetail.getText())) migrationReviewDetail.setText(text);
    }

    private void renderIntervalReset(boolean idle) {
        if (!IntervalResetUndo.canRestore(resetUndo, pairSource(state.getAll()), idle)) resetUndo = null;
        resetUndoAction.setVisibility(resetUndo != null && resetDraft == null ? View.VISIBLE : View.GONE);
        if (!IntervalResetReview.matches(resetDraft, pairSource(state.getAll()), idle)) resetDraft = null;
        int detail = resetDraft == null ? View.GONE : View.VISIBLE;
        resetOpen.setVisibility(idle && resetDraft == null ? View.VISIBLE : View.GONE);
        resetPreview.setVisibility(detail);
        resetCancel.setVisibility(detail);
        resetApply.setVisibility(detail);
    }

    private void renderDurationControl(Button control, boolean isBreak, boolean expanded) {
        int label = isBreak ? R.string.break_length : R.string.travel_length;
        int confirmed = minutes(isBreak);
        String formatted = isBreak ? null : TravelIntervalLabel.longDuration(confirmed, new TravelIntervalLabel.Words() {
            @Override public String hours(int count) {
                return getResources().getQuantityString(R.plurals.timer_spoken_hours, count, count);
            }
            @Override public String minutes(int count) {
                return getResources().getQuantityString(R.plurals.timer_spoken_minutes, count, count);
            }
            @Override public String join(String hours, String minutes) {
                return getString(R.string.timer_spoken_join, hours, minutes);
            }
        });
        String description = formatted == null ? getString(label, confirmed)
            : getString(R.string.travel_length_long, formatted);
        control.setText(getString(expanded ? R.string.duration_disclosure_open
            : R.string.duration_disclosure_closed, description));
        // One accessible label: suppress the visual disclosure glyph and any repeated time.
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

    private static PauseStopConfirmation.Timer stopTarget(java.util.Map<String, ?> snapshot) {
        return new PauseStopConfirmation.Timer(Boolean.TRUE.equals(snapshot.get(PauseReminder.BREAK)),
            snapshot.get(STARTED_AT) instanceof Long start ? start : 0L,
            snapshot.get(PauseReminder.END) instanceof Long end ? end : 0L);
    }

    private void requestStop() {
        var current = stopTarget(state.getAll());
        long now = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        switch (pauseStop.request(foreground, current, now, elapsed)) {
            case DIRECT -> stopExistingTimer(current, now, elapsed);
            case CONFIRM -> {
                refreshStopConfirmation(true, current, now, elapsed);
                if (keepPause.isShown()) keepPause.requestFocus();
            }
            case IGNORED -> { }
        }
    }

    private void confirmPauseStop() {
        var current = stopTarget(state.getAll());
        long now = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        if (pauseStop.confirm(foreground, current, now, elapsed)) stopExistingTimer(current, now, elapsed);
        else refresh();
    }

    private void refreshStopConfirmation(boolean resumed, PauseStopConfirmation.Timer current,
            long now, long elapsed) {
        boolean open = pauseStop.visible(resumed, current, now, elapsed);
        stop.setVisibility(resumed && current != null && current.end() > 0 && !open ? View.VISIBLE : View.GONE);
        int visibility = open ? View.VISIBLE : View.GONE;
        stopQuestion.setVisibility(visibility);
        keepPause.setVisibility(visibility);
        confirmStop.setVisibility(visibility);
    }

    private void stopExistingTimer(PauseStopConfirmation.Timer current, long now, long elapsed) {
        LastPauseClosure.LOCAL.stopped(current.isBreak(), current.start(), current.end(), now, elapsed);
        state.edit().remove(PauseReminder.END).remove(PauseReminder.BREAK).remove(STARTED_AT).apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private void startShortBreak() {
        if (canStartShortBreak(state.getLong(PauseReminder.END, 0))) {
            start(true, PausePlan.SHORT_BREAK_MINUTES, System.currentTimeMillis());
        }
    }

    private boolean canStartShortBreak(long end) {
        return PausePlan.canStartShortBreak(foreground, end, minutes(true));
    }

    private void startRegularBreak() {
        var current = state.getAll();
        long now = System.currentTimeMillis();
        var target = stopTarget(current);
        var planned = NextBreakDuration.regularStart(foreground, target.isBreak(), target.end(), now,
            minutes(true), current.get(NEXT_BREAK_MINUTES));
        if (planned == null) return;
        startWithDeadline(true, now, planned.deadline(), planned.consume());
    }

    private void start(boolean isBreak) {
        start(isBreak, minutes(isBreak), System.currentTimeMillis());
    }

    private void start(boolean isBreak, int duration, long now) {
        startWithDeadline(isBreak, now, PausePlan.deadline(now, duration, isBreak));
    }

    private void startWithDeadline(boolean isBreak, long now, long deadline) {
        startWithDeadline(isBreak, now, deadline, false);
    }

    private void startWithDeadline(boolean isBreak, long now, long deadline, boolean consumeNextBreak) {
        pauseStop.cancel();
        // Keeping the display on is opt-in for this break only, never persisted.
        pauseDisplayUntilElapsed = 0;
        long elapsed = SystemClock.elapsedRealtime();
        var editor = state.edit().putBoolean(PauseReminder.BREAK, isBreak)
            .putLong(STARTED_AT, now)
            .putLong(PauseReminder.END, deadline);
        if (!isBreak) editor.remove(DEPARTURE_TIME).remove(DEPARTURE_ZONE);
        if (consumeNextBreak) editor.remove(NEXT_BREAK_MINUTES);
        editor.apply();
        LastPauseClosure.LOCAL.started(isBreak, now, elapsed, deadline);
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
        pauseStop.cancel();
        long extended = end + EXTEND_MS;
        long elapsed = SystemClock.elapsedRealtime();
        extensionUndo = foreground ? PauseExtensionUndo.record(startedAt, end, extended, now, elapsed) : null;
        LastPauseClosure.LOCAL.extended(startedAt, end, extended, now, elapsed);
        state.edit().putLong(PauseReminder.END, extended).apply();
        PauseReminder.schedule(this);
        refresh();
    }

    private void undoExtension() {
        var receipt = extensionUndo;
        if (receipt == null || !extensionUndoAction.isShown()) return;
        extensionUndo = null;
        var current = state.getAll();
        long start = current.get(STARTED_AT) instanceof Long value ? value : 0L;
        long end = current.get(PauseReminder.END) instanceof Long value ? value : 0L;
        long wall = System.currentTimeMillis(), elapsed = SystemClock.elapsedRealtime();
        if (foreground && receipt.available(Boolean.TRUE.equals(current.get(PauseReminder.BREAK)),
                start, end, wall, elapsed)) {
            pauseStop.cancel();
            LastPauseClosure.LOCAL.extensionUndone(start, end, receipt.originalEnd(), wall, elapsed);
            state.edit().putLong(PauseReminder.END, receipt.originalEnd()).apply();
            PauseReminder.schedule(this);
        }
        refresh();
        if (extendBreak.isShown()) extendBreak.requestFocus();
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
        long elapsedNow = SystemClock.elapsedRealtime();
        LastPauseClosure.LOCAL.sample(isBreak, startedAt, end, now, elapsedNow);
        lastPause.setVisibility(foreground && end <= now && LastPauseClosure.LOCAL.closure(elapsedNow) != null
            ? View.VISIBLE : View.GONE);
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

        int normalColor = end == 0 ? MUTED : (isBreak || seconds == 0 ? AMBER : TEAL);
        int color = CockpitContrastPalette.timerInk(plannerContrast, normalColor);
        if (currentProgressColor != color) {
            int phaseSurface = color == AMBER ? BREAK_PHASE_SURFACE
                : color == TEAL ? TRAVEL_PHASE_SURFACE : INK;
            timerPhase.setBackground(shape(plannerContrast ? CockpitContrastPalette.PAPER : phaseSurface,
                plannerContrast ? CockpitContrastPalette.INK : Color.TRANSPARENT, 10));
            timerPhase.setTextColor(color);
            progress.setProgressTintList(ColorStateList.valueOf(color));
            currentProgressColor = color;
        }
        progress.setVisibility(startedAt > 0 && end > startedAt ? View.VISIBLE : View.GONE);
        if (startedAt > 0 && end > startedAt) {
            double elapsed = (double) (now - startedAt) / (end - startedAt);
            progress.setProgress((int) Math.round(100 * Math.max(0, Math.min(1, elapsed))));
        }
        refreshStopConfirmation(foreground, new PauseStopConfirmation.Timer(isBreak, startedAt, end), now, elapsedNow);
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
        refreshPulseUi(idleSettings);
        renderPractice(idleSettings);
        renderDeparture(idleSettings, now);
        renderStamps(idleSettings);
        renderNextBreak(idleSettings);
        renderBatteryCheck(idleSettings);
        renderMigrationReview(idleSettings);
        plannerContrastAction.setVisibility(idleSettings ? View.VISIBLE : View.GONE);
        renderIntervalReset(idleSettings);
        renderIntervalPair(idleSettings, pairSource(state.getAll()));
        refreshPlannedInterval(end, isBreak);
        extendBreak.setVisibility(canExtend(end, startedAt, now, isBreak) ? View.VISIBLE : View.GONE);
        if (!foreground || extensionUndo != null
                && !extensionUndo.available(isBreak, startedAt, end, now, SystemClock.elapsedRealtime())) {
            extensionUndo = null;
        }
        extensionUndoAction.setVisibility(extensionUndo == null ? View.GONE : View.VISIBLE);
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
        var zone = ZoneId.systemDefault();
        var key = new ClockLabelKey(deadline, zone, DateFormat.is24HourFormat(this),
            getResources().getConfiguration().getLocales().toLanguageTags());
        if (!key.equals(displayedEndClock)) {
            var clock = DateFormat.getTimeFormat(this);
            clock.setTimeZone(java.util.TimeZone.getTimeZone(zone));
            String text = getString(R.string.interval_ends_at, clock.format(new Date(deadline)));
            if (!text.contentEquals(endTime.getText())) endTime.setText(text);
            displayedEndClock = key;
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

    private void loadPlannerContrast() {
        boolean enabled = CockpitContrastPalette.enabled(plannerAppearance.getAll().get(CockpitContrastPalette.KEY));
        plannerContrastAction.setText(enabled ? R.string.cockpit_contrast_off : R.string.cockpit_contrast_on);
        if (enabled == plannerContrast) return;
        plannerContrast = enabled;
        int ink = CockpitContrastPalette.INK, paper = CockpitContrastPalette.PAPER;
        timerCard.setBackground(shape(enabled ? paper : SURFACE, enabled ? ink : OUTLINE, 22));
        countdown.setTextColor(enabled ? ink : TEXT);
        endTime.setTextColor(enabled ? ink : TEXT);
        nextInterval.setTextColor(enabled ? ink : MUTED);
        nextInterval.setBackground(shape(enabled ? paper : INK, Color.TRANSPARENT, 10));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(enabled ? CockpitContrastPalette.TRACK : OUTLINE));
        for (var control : new Button[]{startTravel, startBreak, shortBreak, stop, keepPause, confirmStop,
                plannerContrastAction}) {
            if (enabled) {
                timerButtonBackgrounds.put(control, control.getBackground());
                control.setTextColor(ink);
                control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22ffffff),
                    shape(paper, ink, 25), null));
            } else {
                control.setTextColor(control == startTravel ? INK : TEXT);
                control.setBackground(timerButtonBackgrounds.remove(control));
            }
        }
    }

    private void toggleBatteryCheck() {
        if (!batteryCheckAction.isShown()) return;
        batteryCheck.toggle(foreground, idleForNewSettings(state.getAll()), this::readPlannerBattery);
        renderBatteryCheck(foreground && idleForNewSettings(state.getAll()));
    }

    private PlannerBatteryCheck.Snapshot readPlannerBattery() {
        try {
            // A null receiver queries the sticky sample without registering a listener.
            var sample = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (sample == null || !Intent.ACTION_BATTERY_CHANGED.equals(sample.getAction())
                    || !sample.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT, true)) return null;
            return PlannerBatteryCheck.Snapshot.fromSystem(
                sample.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1),
                sample.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1),
                sample.getBooleanExtra(android.os.BatteryManager.EXTRA_BATTERY_LOW, false));
        } catch (SecurityException unavailable) {
            return null;
        }
    }

    private void renderBatteryCheck(boolean allowed) {
        var sample = batteryCheck.showWhile(allowed);
        batteryCheckAction.setVisibility(allowed ? View.VISIBLE : View.GONE);
        int action = sample == null ? R.string.battery_check_open : R.string.battery_check_close;
        if (!getText(action).toString().contentEquals(batteryCheckAction.getText())) batteryCheckAction.setText(action);
        batteryCheckText.setVisibility(sample == null ? View.GONE : View.VISIBLE);
        if (sample == null) {
            if (batteryCheckText.length() != 0) batteryCheckText.setText("");
            return;
        }
        String text = sample.percent() < 0 ? getString(R.string.battery_check_unknown)
            : getString(R.string.battery_check_percent, sample.percent());
        if (sample.systemLow()) text += "\n" + getString(R.string.battery_check_low);
        if (!text.contentEquals(batteryCheckText.getText())) batteryCheckText.setText(text);
    }

    private void renderNextBreak(boolean idle) {
        if (!idle) nextBreakEditing = false;
        int standard = minutes(true);
        Integer queued = NextBreakDuration.pending(state.getAll().get(NEXT_BREAK_MINUTES));
        nextBreakOpen.setVisibility(idle ? View.VISIBLE : View.GONE);
        nextBreakClear.setVisibility(idle && queued != null ? View.VISIBLE : View.GONE);
        nextBreakSummary.setVisibility(foreground && queued != null ? View.VISIBLE : View.GONE);
        if (foreground && queued != null) {
            var text = getString(R.string.next_break_summary, queued, standard);
            if (!text.contentEquals(nextBreakSummary.getText())) nextBreakSummary.setText(text);
        }
        int label = nextBreakEditing ? R.string.next_break_close : R.string.next_break_open;
        if (!getText(label).toString().contentEquals(nextBreakOpen.getText())) nextBreakOpen.setText(label);
        nextBreakOptions.setVisibility(nextBreakEditing ? View.VISIBLE : View.GONE);
        if (!nextBreakEditing) {
            nextBreakOptions.removeAllViews();
            return;
        }
        // Keep focus on existing native controls during the 500 ms refresh.
        if (nextBreakOptions.getChildCount() != 0
                && java.util.Objects.equals(nextBreakOptions.getTag(), standard)) return;
        nextBreakOptions.removeAllViews();
        nextBreakOptions.setTag(standard);
        for (int value : PausePlan.options(true)) {
            if (value == standard) continue;
            var option = button(nextBreakOptions, getString(R.string.next_break_select, value), false);
            option.setSoundEffectsEnabled(false);
            option.setHapticFeedbackEnabled(false);
            option.setOnClickListener(v -> {
                if (!nextBreakEditing || v.getParent() != nextBreakOptions
                        || !NextBreakDuration.canQueue(foreground, idleForNewSettings(state.getAll()),
                            value, minutes(true))) return;
                state.edit().putInt(NEXT_BREAK_MINUTES, value).apply();
                nextBreakEditing = false;
                refresh();
                if (nextBreakOpen.isShown()) nextBreakOpen.requestFocus();
            });
        }
    }

    private void closeStamps() {
        if (stampsOpen) stampPanelRevision++;
        stampsOpen = false;
        displayedStampDay = null;
        stampResultLabel = 0;
    }

    private void saveTripStamp() {
        var day = java.time.LocalDate.now();
        if (!foreground || !stampsOpen || stampSaving || !idleForNewSettings(state.getAll())
                || !day.equals(displayedStampDay)) {
            refresh();
            return;
        }
        stampSaving = true;
        stampResultLabel = R.string.trip_stamp_saving;
        long revision = stampPanelRevision;
        renderStamps(true);
        var prefs = stampStore;
        STAMP_DISK.execute(() -> {
            TripStampLedger.Result saved;
            try {
                saved = STAMPS.add(day, new TripStampLedger.Store() {
                    @Override public Object read() { return prefs.getAll().get(STAMP_DAYS); }
                    @Override public boolean confirm(java.util.Set<String> days) {
                        return prefs.edit().putStringSet(STAMP_DAYS, days).commit();
                    }
                });
            } catch (RuntimeException unavailable) {
                saved = TripStampLedger.Result.NOT_CONFIRMED;
            }
            final var outcome = saved;
            ui.post(() -> {
                stampSaving = false;
                if (revision == stampPanelRevision && stampsOpen && foreground && idleForNewSettings(state.getAll())) {
                    stampResultLabel = switch (outcome) {
                        case SAVED -> R.string.trip_stamp_saved;
                        case ALREADY_SAVED -> R.string.trip_stamp_exists;
                        case NOT_CONFIRMED -> R.string.trip_stamp_not_confirmed;
                    };
                }
                renderStamps(foreground && idleForNewSettings(state.getAll()));
            });
        });
    }

    private void renderStamps(boolean available) {
        if (!available) closeStamps();
        boolean opened = available && stampsOpen;
        stampOpen.setVisibility(available && !opened ? View.VISIBLE : View.GONE);
        int visibility = opened ? View.VISIBLE : View.GONE;
        stampSummary.setVisibility(visibility);
        stampSave.setVisibility(visibility);
        stampClose.setVisibility(visibility);
        stampResult.setVisibility(opened && stampResultLabel != 0 ? View.VISIBLE : View.GONE);
        if (!opened) return;
        displayedStampDay = java.time.LocalDate.now();
        var dates = STAMPS.confirmed(stampStore.getAll().get(STAMP_DAYS));
        stampSave.setEnabled(!stampSaving && !dates.contains(displayedStampDay));
        int action = dates.contains(displayedStampDay) ? R.string.trip_stamp_exists : R.string.trip_stamp_save;
        if (!getText(action).toString().contentEquals(stampSave.getText())) stampSave.setText(action);
        if (stampResultLabel != 0 && !getText(stampResultLabel).toString().contentEquals(stampResult.getText())) {
            stampResult.setText(stampResultLabel);
        }
        String text = getString(R.string.trip_stamp_empty);
        if (!dates.isEmpty()) {
            var formatter = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                .withLocale(getResources().getConfiguration().getLocales().get(0));
            var recent = new java.util.ArrayList<String>();
            for (int i = dates.size() - 1; i >= Math.max(0, dates.size() - 3); i--) recent.add(formatter.format(dates.get(i)));
            text = getString(R.string.trip_stamp_recent, String.join("\n", recent));
        }
        if (!text.contentEquals(stampSummary.getText())) stampSummary.setText(text);
    }

    private DepartureMemo.Entry departureEntry(java.util.Map<String, ?> values) {
        return DepartureMemo.load(values.get(DEPARTURE_TIME), values.get(DEPARTURE_ZONE));
    }

    private void chooseDeparture(int dayOffset) {
        var before = state.getAll();
        if (!foreground || !idleForNewSettings(before) || departurePicker != null) return;
        departureError.setVisibility(View.GONE);
        var zone = ZoneId.systemDefault();
        var now = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone);
        var date = now.toLocalDate().plusDays(dayOffset);
        var prior = departureEntry(before);
        long generation = ++departureGeneration;
        var picker = new android.app.TimePickerDialog(this, (view, hour, minute) -> {
            var current = state.getAll();
            if (!foreground || departurePicker == null || generation != departureGeneration || !idleForNewSettings(current)
                    || !java.util.Objects.equals(prior, departureEntry(current))) return;
            var currentZone = ZoneId.systemDefault();
            long wall = System.currentTimeMillis();
            var currentDate = Instant.ofEpochMilli(wall).atZone(currentZone).toLocalDate();
            var selected = date.equals(currentDate.plusDays(dayOffset))
                ? DepartureMemo.agreed(date, hour, minute, zone, currentZone, wall) : null;
            if (selected == null) {
                departureError.setVisibility(View.VISIBLE);
                return;
            }
            state.edit().putLong(DEPARTURE_TIME, selected.millis())
                .putString(DEPARTURE_ZONE, selected.agreedZone().getId()).apply();
            departureError.setVisibility(View.GONE);
            refresh();
        }, now.getHour(), now.getMinute(), DateFormat.is24HourFormat(this));
        picker.setTitle(dayOffset == 0 ? R.string.departure_memo_today : R.string.departure_memo_tomorrow);
        picker.setOnDismissListener(dialog -> { if (departurePicker == picker) departurePicker = null; });
        departurePicker = picker;
        picker.show();
        if (picker.getWindow() != null) silenceDeparturePicker(picker.getWindow().getDecorView());
    }

    private static void silenceDeparturePicker(View view) {
        view.setSoundEffectsEnabled(false);
        view.setHapticFeedbackEnabled(false);
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) silenceDeparturePicker(group.getChildAt(i));
        }
    }

    private void renderDeparture(boolean idle, long now) {
        var memo = idle ? departureEntry(state.getAll()) : null;
        int available = idle ? View.VISIBLE : View.GONE;
        departureToday.setVisibility(available);
        departureTomorrow.setVisibility(available);
        if (!idle) departureError.setVisibility(View.GONE);
        int visibility = memo != null ? View.VISIBLE : View.GONE;
        departureSummary.setVisibility(visibility);
        departureClear.setVisibility(visibility);
        if (memo == null) return;
        var zone = memo.agreedZone();
        var tz = java.util.TimeZone.getTimeZone(zone);
        var timeFormat = DateFormat.getTimeFormat(this);
        timeFormat.setTimeZone(tz);
        var date = new Date(memo.millis());
        String clock = timeFormat.format(date);
        if (memo.showDate(now, ZoneId.systemDefault())) {
            var dateFormat = DateFormat.getMediumDateFormat(this);
            dateFormat.setTimeZone(tz);
            clock = getString(R.string.cockpit_end_with_date, dateFormat.format(date), clock);
        }
        String text = getString(memo.past(now) ? R.string.departure_memo_past : R.string.departure_memo_agreed,
            clock, zone.getId());
        if (!text.contentEquals(departureSummary.getText())) departureSummary.setText(text);
    }

    private static IntervalPairDraft.Source pairSource(java.util.Map<String, ?> values) {
        return IntervalPairDraft.Source.capture(values.get(TRAVEL_MINUTES), values.get(BREAK_MINUTES));
    }

    private void openIntervalPair() {
        var values = state.getAll();
        intervalPair.open(foreground && idleForNewSettings(values), pairSource(values));
        if (intervalPair.original() != null) {
            closeDurationOptions();
            closeOneOffBreakChoices();
        }
        refresh();
        if (pairDrive.isShown()) pairDrive.requestFocus();
    }

    private void advanceIntervalPair(boolean pause) {
        var values = state.getAll();
        intervalPair.advance(foreground && idleForNewSettings(values), pairSource(values), pause);
        refresh();
    }

    private void applyIntervalPair() {
        var values = state.getAll();
        var proposal = intervalPair.apply(foreground && idleForNewSettings(values), pairSource(values));
        if (proposal != null) {
            // Apply this pair together; no timer, preset list, alarm or shortcut settings change.
            resetUndo = null;
            state.edit().putInt(TRAVEL_MINUTES, proposal.drive()).putInt(BREAK_MINUTES, proposal.pause()).apply();
            breakEndEstimate = null;
            closeDurationOptions();
            renderDurationControl(travelDurationControl, false, false);
            renderDurationControl(breakDurationControl, true, false);
        }
        refresh();
        if (pairOpen.isShown()) pairOpen.requestFocus();
    }

    private void renderIntervalPair(boolean available, IntervalPairDraft.Source current) {
        var proposed = intervalPair.preview(available, current);
        var original = intervalPair.original();
        boolean open = proposed != null;
        boolean stale = intervalPair.stale();
        pairOpen.setVisibility(available && current != null && !open ? View.VISIBLE : View.GONE);
        pairCurrent.setVisibility(open ? View.VISIBLE : View.GONE);
        pairProposed.setVisibility(open || stale ? View.VISIBLE : View.GONE);
        pairDrive.setVisibility(open ? View.VISIBLE : View.GONE);
        pairPause.setVisibility(pairDrive.getVisibility());
        pairCancel.setVisibility(pairDrive.getVisibility());
        pairApply.setVisibility(pairDrive.getVisibility());
        pairApply.setEnabled(open && !proposed.equals(original));
        if (open) {
            var old = getString(R.string.interval_pair_current, original.drive(), original.pause());
            var next = getString(R.string.interval_pair_proposed, proposed.drive(), proposed.pause());
            if (!old.contentEquals(pairCurrent.getText())) pairCurrent.setText(old);
            if (!next.contentEquals(pairProposed.getText())) pairProposed.setText(next);
        } else if (stale) {
            if (!getText(R.string.interval_pair_stale).toString().contentEquals(pairProposed.getText())) {
                pairProposed.setText(R.string.interval_pair_stale);
            }
        }
    }

    private Button practiceButton(int resource, Runnable action) {
        var control = button(resource, false, action);
        control.setSoundEffectsEnabled(false);
        control.setHapticFeedbackEnabled(false);
        return control;
    }

    private boolean practiceAvailable() {
        return foreground && idleForNewSettings(state.getAll());
    }

    private void advancePractice() {
        var expected = renderedPractice;
        boolean available = practiceAvailable();
        practice.advance(available, expected);
        renderPractice(available);
        if (expected == PracticePause.Step.CLOSED && practiceNext.isShown()) practiceNext.requestFocus();
    }

    private void renderPractice(boolean available) {
        var preview = practice.render(available);
        var step = preview.step();
        renderedPractice = step;
        boolean open = available && step != PracticePause.Step.CLOSED;
        int detailVisibility = open ? View.VISIBLE : View.GONE;
        practiceOpen.setVisibility(available && !open ? View.VISIBLE : View.GONE);
        practicePreview.setVisibility(detailVisibility);
        practiceNext.setVisibility(detailVisibility);
        practiceClose.setVisibility(detailVisibility);
        if (!open) return;
        CharSequence detail = switch (step) {
            case DRIVE -> getString(R.string.practice_drive_example, preview.exampleMinutes());
            case BREAK -> getString(R.string.practice_break_example, preview.exampleMinutes());
            case DONE -> getText(R.string.practice_done);
            default -> getText(R.string.practice_ready);
        };
        int action = switch (step) {
            case DRIVE -> R.string.practice_switch;
            case BREAK -> R.string.practice_finish;
            case DONE -> R.string.practice_repeat;
            default -> R.string.practice_start;
        };
        if (!detail.toString().contentEquals(practicePreview.getText())) practicePreview.setText(detail);
        if (!getText(action).toString().contentEquals(practiceNext.getText())) practiceNext.setText(action);
    }

    private boolean pulseOptedIn() {
        return Boolean.TRUE.equals(state.getAll().get(PULSE_VISIBLE));
    }

    private boolean pulseAllowed() {
        return PulseAccess.allowed(foreground, idleForNewSettings(state.getAll()), pulseOptedIn());
    }

    private boolean pulseGranted() {
        return checkSelfPermission(pulsePermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void togglePulseVisibility() {
        if (!foreground || !idleForNewSettings(state.getAll())) return;
        state.edit().putBoolean(PULSE_VISIBLE, !pulseOptedIn()).apply();
        refresh();
    }

    private void refreshPulseUi(boolean idleSettings) {
        boolean enabled = pulseOptedIn();
        boolean show = PulseAccess.allowed(foreground, idleSettings, enabled);
        pulseToggle.setVisibility(idleSettings ? View.VISIBLE : View.GONE);
        int action = enabled ? R.string.pulse_hide : R.string.pulse_show;
        if (!getText(action).toString().contentEquals(pulseToggle.getText())) pulseToggle.setText(action);
        int visibility = show ? View.VISIBLE : View.GONE;
        pulseHeading.setVisibility(visibility);
        pulseDisclosure.setVisibility(visibility);
        pulse.setVisibility(visibility);
        pulseRead.setVisibility(visibility);
        if (!show || !pulseGranted()) clearPulse();
    }

    private void requestPulse() {
        switch (PulseAccess.request(foreground, idleForNewSettings(state.getAll()), pulseOptedIn(), pulseGranted())) {
            case BLOCKED -> { }
            case ASK_PERMISSION -> {
                clearPulse();
                requestPermissions(new String[]{pulsePermission()}, REQUEST_PULSE);
            }
            case START -> beginPulse();
        }
    }

    private void beginPulse() {
        if (!pulseAllowed() || !pulseGranted()) return;
        clearPulse();
        Sensor sensor = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_HEART_RATE);
        if (sensor == null) { pulse.setText(R.string.pulse_unavailable); return; }
        var listener = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent event) { acceptPulse(this, event); }
            @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
        };
        pulseListener = listener;
        try {
            if (!sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) pulseListener = null;
        } catch (SecurityException unavailable) {
            pulseListener = null;
        }
        pulse.setText(pulseListener != null ? R.string.pulse_measuring : R.string.pulse_unavailable);
        if (pulseListener != null) ui.postDelayed(pulseTimeout, 20_000);
    }

    private void stopPulse() {
        var listener = pulseListener;
        pulseListener = null; // Reject already-queued callbacks before unregistering.
        if (listener != null && sensors != null) sensors.unregisterListener(listener);
        ui.removeCallbacks(pulseTimeout);
    }

    private void clearPulse() {
        stopPulse();
        ui.removeCallbacks(hidePulse);
        if (!getText(R.string.pulse_hint).toString().contentEquals(pulse.getText())) pulse.setText(R.string.pulse_hint);
    }

    private void acceptPulse(SensorEventListener listener, SensorEvent event) {
        if (!PulseAccess.acceptSample(foreground, idleForNewSettings(state.getAll()), pulseOptedIn(),
                pulseGranted(), listener == pulseListener)) return;
        if (event.sensor.getType() != Sensor.TYPE_HEART_RATE
            || event.accuracy < SensorManager.SENSOR_STATUS_ACCURACY_LOW || event.values.length == 0) return;
        float value = event.values[0];
        if (!Float.isFinite(value) || value <= 0) return;
        stopPulse();
        pulse.setText(getString(R.string.pulse_value, Math.round(value)));
        ui.postDelayed(hidePulse, 30_000);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] result) {
        super.onRequestPermissionsResult(code, permissions, result);
        boolean granted = result.length > 0 && result[0] == PackageManager.PERMISSION_GRANTED;
        if (code == REQUEST_NOTIFICATIONS) setReminders(granted && PauseReminder.hasRuntimePermission(this));
        // No read on permission result (including delayed results). A fresh explicit tap is required.
    }
}
