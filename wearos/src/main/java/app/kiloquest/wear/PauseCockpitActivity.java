package app.kiloquest.wear;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.TimeZone;

/** Glance-only: no access to timer actions, alarms, sensors or network. */
public final class PauseCockpitActivity extends Activity {
    static final String SHOW_LAST_PAUSE = "show_last_pause";
    private static final int WINDOW_BACKGROUND = 0xff000000;
    private static final int SURFACE = 0xff192a36;
    private static final int AMBER = 0xffffce82;
    private static final int FOREGROUND = 0xffeff8ff;
    private final java.util.IdentityHashMap<TextView, Integer> standardLabelColors =
        new java.util.IdentityHashMap<>();
    private SharedPreferences appearance;
    private GradientDrawable contrastCard;
    private final CockpitChargeSnapshot chargeSnapshot = new CockpitChargeSnapshot();
    private TextView chargeText;
    private Button dimVisitAction;
    private Button returnTimeAction, returnTimeClear;
    private TextView returnTimeDetail, returnTimeError;
    private android.app.TimePickerDialog returnPicker;
    private boolean returnChoiceInvalid;
    private final CockpitDimVisit dimVisit = new CockpitDimVisit();
    private long shownDimPause;
    private boolean dimRendered;
    private Button contrastAction, touchProtectionAction, purposeAction;
    private LinearLayout purposeOptions;
    private TextView purposeText;
    private CockpitTouchProtection.Pause purposeEditing;
    private final CockpitTouchProtection touchProtection = new CockpitTouchProtection();
    private CockpitTouchProtection.Pause touchTarget;
    private boolean highContrast;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private TextView phase, remaining, time;
    private ProgressBar progress;
    private Button quietAction, lastPauseAction;
    private final PauseHalfway halfway = new PauseHalfway();
    private PauseHalfway.Target halfwayTarget;
    private Button halfwayAction;
    private TextView halfwayDetail;
    private final PauseStartDetail pauseStart = new PauseStartDetail();
    private PauseStartDetail.Target pauseStartTarget;
    private Button pauseStartAction;
    private TextView pauseStartDetail, pauseElapsedDetail, originalEndDetail, currentEndDetail;
    private PauseEndComparison endsToCompare;
    private long observedPauseMillis = -1;
    private final PauseVisualPhases visualPhases = new PauseVisualPhases();
    private PauseVisualPhases.Target phaseTarget;
    private Button phaseOpen, phaseWater, phaseSnack, phaseNext, phaseClose;
    private TextView phaseDetail;
    private Button walkAction;
    private TextView walkDetail;
    private final PauseWalkSession walk = new PauseWalkSession();
    private PauseWalkSession.Display walkShown;
    private final WalkTurnaround turnaround = new WalkTurnaround();
    private PauseWalkSession.Owner choosingTurnaround;
    private Button turnaroundAction, removeTurnaround;
    private LinearLayout turnaroundOptions;
    private TextView turnaroundSummary;
    private TextView lastPauseDetail, lastPauseDuration;
    private Button removeLastDuration;
    private LastPauseClosure.Receipt shownDuration;
    private boolean lastPauseOpen, pendingLastPause;
    private boolean foreground, renderedQuiet;
    private long quietStart, renderedQuietBucket = Long.MIN_VALUE;
    private QuietTarget quietTarget;
    private record QuietTarget(long start, long end) {}
    private long renderedSeconds = Long.MIN_VALUE;
    private final PauseEndLocalTime endLocalTime = new PauseEndLocalTime();
    private PauseEndLocalTime.Detail renderedEnd;
    private ClockLabelKey renderedEndClock;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            ui.postDelayed(this, 500);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        state = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        appearance = getSharedPreferences(CockpitContrastPalette.STORE, MODE_PRIVATE);
        highContrast = CockpitContrastPalette.enabled(appearance.getAll().get(CockpitContrastPalette.KEY));
        boolean round = getResources().getConfiguration().isScreenRound();
        var scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(WINDOW_BACKGROUND);
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(round ? 26 : 16), dp(round ? 30 : 14), dp(round ? 26 : 16), dp(round ? 30 : 14));
        scroll.addView(content);
        setContentView(scroll);

        var heading = label(content, 14, AMBER);
        heading.setText(R.string.cockpit_title);
        heading.setAccessibilityHeading(true);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

        var card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(6), dp(8), dp(6), dp(10));
        var background = new GradientDrawable();
        background.setColor(SURFACE);
        background.setCornerRadius(dp(20));
        card.setBackground(background);
        contrastCard = background;
        var cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(6);
        content.addView(card, cardParams);
        phase = label(card, 14, AMBER);
        phase.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        remaining = label(card, 31, FOREGROUND);
        remaining.setFontFeatureSettings("tnum");
        remaining.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        // Seconds never trigger a live announcement. The status has its own live region.
        remaining.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(AMBER));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xff344a5d));
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        var bar = new LinearLayout.LayoutParams(-1, dp(6));
        bar.setMargins(dp(10), dp(2), dp(10), dp(5));
        card.addView(progress, bar);
        time = label(card, 12, FOREGROUND);
        returnTimeDetail = label(card, 12, FOREGROUND);
        returnTimeDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        returnTimeDetail.setVisibility(View.GONE);
        chargeText = label(card, 12, FOREGROUND);
        chargeText.setText(getString(R.string.cockpit_charging_icon, getText(R.string.cockpit_charging_detail)));
        chargeText.setContentDescription(getText(R.string.cockpit_charging_detail));
        chargeText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        chargeText.setVisibility(View.GONE);
        purposeText = label(card, 12, FOREGROUND);
        purposeText.setVisibility(View.GONE);
        purposeText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        time.setSingleLine(false);
        time.setEllipsize(null);
        time.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        time.setVisibility(View.GONE);

        touchProtectionAction = turnButton(R.string.cockpit_touch_lock, () -> {
            if (!foreground || !touchProtectionAction.isShown()) return;
            touchProtection.toggle(touchTarget, currentTouchPause());
            render();
        });
        content.addView(touchProtectionAction, new LinearLayout.LayoutParams(-1, -2));

        purposeAction = turnButton(R.string.pause_purpose_choose, () -> {
            var current = currentTouchPause();
            if (!purposeAction.isShown() || current == null || !canEditCockpitPause()) return;
            purposeEditing = purposeEditing == null ? current : null;
            render();
        });
        content.addView(purposeAction, new LinearLayout.LayoutParams(-1, -2));
        purposeOptions = new LinearLayout(this);
        purposeOptions.setOrientation(LinearLayout.VERTICAL);
        for (var option : CockpitPausePurpose.Choice.values()) {
            var action = turnButton(purposeLabel(option), () -> choosePausePurpose(option));
            action.setVisibility(View.VISIBLE);
            purposeOptions.addView(action, new LinearLayout.LayoutParams(-1, -2));
        }
        var clearPurpose = turnButton(R.string.pause_purpose_clear, () -> choosePausePurpose(null));
        clearPurpose.setVisibility(View.VISIBLE);
        purposeOptions.addView(clearPurpose, new LinearLayout.LayoutParams(-1, -2));
        purposeOptions.setVisibility(View.GONE);
        content.addView(purposeOptions, new LinearLayout.LayoutParams(-1, -2));

        returnTimeAction = turnButton(R.string.cockpit_return_time_choose, this::openReturnPicker);
        returnTimeClear = turnButton(R.string.cockpit_return_time_remove, () -> {
            var current = currentTouchPause();
            if (!returnTimeClear.isShown() || !CockpitReturnMemo.LOCAL.set(
                    current, current, null, canEditCockpitPause())) return;
            returnChoiceInvalid = false;
            render();
            if (returnTimeAction.isShown()) returnTimeAction.requestFocus();
        });
        content.addView(returnTimeAction, new LinearLayout.LayoutParams(-1, -2));
        content.addView(returnTimeClear, new LinearLayout.LayoutParams(-1, -2));
        returnTimeError = label(content, 12, FOREGROUND);
        returnTimeError.setText(R.string.cockpit_return_time_invalid);
        returnTimeError.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        returnTimeError.setVisibility(View.GONE);

        var planner = new Button(this);
        planner.setAllCaps(false);
        planner.setText(R.string.cockpit_planner);
        planner.setTextSize(13);
        planner.setMinHeight(dp(48));
        planner.setOnClickListener(v -> {
            startActivity(new Intent(this, WearActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
        var buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(4);
        content.addView(planner, buttonParams);

        contrastAction = new Button(this);
        contrastAction.setAllCaps(false);
        contrastAction.setTextSize(13);
        contrastAction.setMinHeight(dp(48));
        contrastAction.setSoundEffectsEnabled(false);
        contrastAction.setHapticFeedbackEnabled(false);
        contrastAction.setOnClickListener(v -> {
            if (!foreground || !v.isShown()) return;
            highContrast = !highContrast;
            appearance.edit().putBoolean(CockpitContrastPalette.KEY, highContrast).apply();
            applyReadingPalette();
            render();
        });
        content.addView(contrastAction, new LinearLayout.LayoutParams(-1, -2));
        dimVisitAction = turnButton(R.string.cockpit_dim_on, () -> {
            var current = currentTouchPause();
            if (!dimVisitAction.isShown()) return;
            dimVisit.toggle(foreground, highContrast, shownDimPause, current == null ? 0 : current.start());
            render();
        });
        content.addView(dimVisitAction, new LinearLayout.LayoutParams(-1, -2));
        applyReadingPalette();

        quietAction = new Button(this);
        quietAction.setAllCaps(false);
        quietAction.setTextSize(13);
        quietAction.setMinHeight(dp(48));
        quietAction.setText(R.string.cockpit_quiet_on);
        quietAction.setSoundEffectsEnabled(false);
        quietAction.setHapticFeedbackEnabled(false);
        quietAction.setVisibility(View.GONE);
        quietAction.setOnClickListener(v -> toggleQuiet());
        content.addView(quietAction, new LinearLayout.LayoutParams(-1, -2));

        halfwayAction = turnButton(R.string.cockpit_halfway_open, () -> {
            var expected = halfwayTarget;
            render(); // Reject a replaced, expired, or revised pause at the point of action.
            halfway.toggle(expected, halfwayTarget);
            renderHalfway();
        });
        content.addView(halfwayAction, new LinearLayout.LayoutParams(-1, -2));
        halfwayDetail = label(content, 12, FOREGROUND);
        halfwayDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        halfwayDetail.setVisibility(View.GONE);

        pauseStartAction = turnButton(R.string.cockpit_start_open, () -> {
            var expected = pauseStartTarget;
            render();
            pauseStart.toggle(expected, pauseStartTarget);
            renderPauseStart();
        });
        content.addView(pauseStartAction, new LinearLayout.LayoutParams(-1, -2));
        pauseStartDetail = label(content, 12, FOREGROUND);
        pauseStartDetail.setSingleLine(false);
        pauseStartDetail.setEllipsize(null);
        pauseStartDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        pauseStartDetail.setVisibility(View.GONE);
        pauseElapsedDetail = label(content, 12, FOREGROUND);
        pauseElapsedDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        pauseElapsedDetail.setVisibility(View.GONE);
        originalEndDetail = label(content, 12, FOREGROUND);
        originalEndDetail.setSingleLine(false);
        originalEndDetail.setEllipsize(null);
        originalEndDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        originalEndDetail.setVisibility(View.GONE);
        currentEndDetail = label(content, 12, FOREGROUND);
        currentEndDetail.setSingleLine(false);
        currentEndDetail.setEllipsize(null);
        currentEndDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        currentEndDetail.setVisibility(View.GONE);

        walkAction = new Button(this);
        walkAction.setAllCaps(false);
        walkAction.setTextSize(13);
        walkAction.setMinHeight(dp(48));
        walkAction.setText(R.string.cockpit_walk_start);
        walkAction.setSoundEffectsEnabled(false);
        walkAction.setHapticFeedbackEnabled(false);
        walkAction.setVisibility(View.GONE);
        walkAction.setOnClickListener(v -> onWalkAction());
        content.addView(walkAction, new LinearLayout.LayoutParams(-1, -2));
        walkDetail = label(content, 12, FOREGROUND);
        walkDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        walkDetail.setVisibility(View.GONE);

        turnaroundAction = turnButton(R.string.walk_turn_choose, this::toggleTurnaround);
        content.addView(turnaroundAction, new LinearLayout.LayoutParams(-1, -2));
        turnaroundOptions = new LinearLayout(this);
        turnaroundOptions.setOrientation(LinearLayout.VERTICAL);
        turnaroundOptions.setVisibility(View.GONE);
        content.addView(turnaroundOptions, new LinearLayout.LayoutParams(-1, -2));
        int[] labels = {R.string.walk_turn_set_5, R.string.walk_turn_set_10, R.string.walk_turn_set_15};
        int[] choices = {5, 10, 15};
        for (int i = 0; i < choices.length; i++) {
            int minutes = choices[i];
            var action = turnButton(labels[i], () -> setTurnaround(minutes));
            action.setVisibility(View.VISIBLE);
            turnaroundOptions.addView(action, new LinearLayout.LayoutParams(-1, -2));
        }
        removeTurnaround = turnButton(R.string.walk_turn_remove, () -> setTurnaround(0));
        turnaroundOptions.addView(removeTurnaround, new LinearLayout.LayoutParams(-1, -2));
        turnaroundSummary = label(content, 12, FOREGROUND);
        turnaroundSummary.setSingleLine(false);
        turnaroundSummary.setEllipsize(null);
        turnaroundSummary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        turnaroundSummary.setVisibility(View.GONE);

        phaseOpen = turnButton(R.string.visual_phase_open, () -> changePhases(visualPhases::open));
        content.addView(phaseOpen, new LinearLayout.LayoutParams(-1, -2));
        phaseDetail = label(content, 12, FOREGROUND);
        phaseDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        phaseDetail.setVisibility(View.GONE);
        phaseWater = turnButton(R.string.visual_phase_choose_water, () -> changePhases(
            target -> visualPhases.choose(target, PauseVisualPhases.Choice.WATER)));
        phaseSnack = turnButton(R.string.visual_phase_choose_snack, () -> changePhases(
            target -> visualPhases.choose(target, PauseVisualPhases.Choice.SNACK)));
        phaseNext = turnButton(R.string.visual_phase_next, () -> changePhases(visualPhases::next));
        phaseClose = turnButton(R.string.visual_phase_close, () -> {
            if (!canEditCockpitPause()) return;
            visualPhases.close();
            renderVisualPhases();
            if (phaseOpen.isShown()) phaseOpen.requestFocus();
        });
        for (var button : new Button[]{phaseWater, phaseSnack, phaseNext, phaseClose}) {
            content.addView(button, new LinearLayout.LayoutParams(-1, -2));
        }

        lastPauseAction = new Button(this);
        lastPauseAction.setAllCaps(false);
        lastPauseAction.setTextSize(13);
        lastPauseAction.setMinHeight(dp(48));
        lastPauseAction.setText(R.string.cockpit_last_pause);
        lastPauseAction.setSoundEffectsEnabled(false);
        lastPauseAction.setHapticFeedbackEnabled(false);
        lastPauseAction.setVisibility(View.GONE);
        lastPauseAction.setOnClickListener(v -> {
            if (!foreground || !lastPauseAction.isShown()) return;
            lastPauseOpen = !lastPauseOpen;
            render();
        });
        content.addView(lastPauseAction, new LinearLayout.LayoutParams(-1, -2));
        lastPauseDetail = label(content, 12, FOREGROUND);
        lastPauseDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        lastPauseDetail.setVisibility(View.GONE);
        lastPauseDuration = label(content, 12, FOREGROUND);
        lastPauseDuration.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        lastPauseDuration.setVisibility(View.GONE);
        removeLastDuration = new Button(this);
        removeLastDuration.setAllCaps(false);
        removeLastDuration.setTextSize(13);
        removeLastDuration.setMinHeight(dp(48));
        removeLastDuration.setText(R.string.last_pause_duration_remove);
        removeLastDuration.setSoundEffectsEnabled(false);
        removeLastDuration.setHapticFeedbackEnabled(false);
        removeLastDuration.setVisibility(View.GONE);
        removeLastDuration.setOnClickListener(v -> {
            if (!foreground || !lastPauseOpen || !removeLastDuration.isShown()) return;
            if (LastPauseClosure.LOCAL.removeDuration(shownDuration, android.os.SystemClock.elapsedRealtime())) render();
        });
        content.addView(removeLastDuration, new LinearLayout.LayoutParams(-1, -2));
        pendingLastPause = saved == null && getIntent().getBooleanExtra(SHOW_LAST_PAUSE, false);
    }

    @Override protected void onStart() {
        super.onStart();
        renderedEnd = null; // Re-read time/zone formatting on return.
        tick.run();
    }

    @Override protected void onResume() {
        super.onResume();
        boolean current = CockpitContrastPalette.enabled(appearance.getAll().get(CockpitContrastPalette.KEY));
        if (current != highContrast) {
            highContrast = current;
            applyReadingPalette();
        }
        foreground = true;
        var chargePause = currentTouchPause();
        chargeSnapshot.opened(chargePause, chargePause != null && isChargingAtOpen());
        lastPauseOpen = pendingLastPause;
        pendingLastPause = false;
        render();
    }

    @Override protected void onPause() {
        foreground = false;
        quietStart = 0;
        render();
        super.onPause();
    }

    @Override protected void onStop() {
        ui.removeCallbacks(tick);
        super.onStop();
    }

    private void render() {
        // Read a fresh snapshot; a stopped/replaced timer is never restarted here.
        long now = System.currentTimeMillis();
        var snapshot = state.getAll();
        long end = snapshot.get(PauseReminder.END) instanceof Long writtenEnd ? writtenEnd : 0L;
        long start = snapshot.get(WearActivity.STARTED_AT) instanceof Long writtenStart ? writtenStart : 0L;
        boolean isBreak = Boolean.TRUE.equals(snapshot.get(PauseReminder.BREAK));
        boolean active = PauseCockpitState.active(isBreak, end, now);
        long elapsedNow = android.os.SystemClock.elapsedRealtime();
        LastPauseClosure.LOCAL.sample(isBreak, start, end, now, elapsedNow);
        renderLastPause(foreground && end <= now ? LastPauseClosure.LOCAL.receipt(elapsedNow) : null);
        var walkOwner = PauseWalkSession.owner(isBreak, start, end, now);
        var walkDisplay = walk.read(walkOwner, now, elapsedNow);
        renderWalk(foreground ? walkDisplay : null);
        renderTurnaround(walkDisplay, now, elapsedNow);
        quietTarget = foreground && active && start > 0 && start <= now && start < end
            ? new QuietTarget(start, end) : null;
        if (quietTarget == null || quietTarget.start() != quietStart) quietStart = 0;
        boolean quiet = quietStart != 0;
        quietAction.setVisibility(quietTarget != null ? View.VISIBLE : View.GONE);
        int actionLabel = quiet ? R.string.cockpit_quiet_off : R.string.cockpit_quiet_on;
        if (!getText(actionLabel).toString().contentEquals(quietAction.getText())) quietAction.setText(actionLabel);
        boolean modeChanged = renderedQuiet != quiet;
        if (modeChanged) remaining.setTextSize(quiet ? 18 : 31);
        renderedQuiet = quiet;
        long seconds = active ? PausePlan.secondsRemaining(end, now) : -1;
        if ((seconds < 0) != (renderedSeconds < 0) || renderedSeconds == Long.MIN_VALUE) {
            phase.setText(active ? R.string.cockpit_active : R.string.cockpit_idle);
            remaining.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        if (active && quiet) {
            int bucket = PauseCockpitState.quietMinutes(end, now);
            if (modeChanged || bucket != renderedQuietBucket) {
                remaining.setText(bucket <= 0 ? getText(R.string.cockpit_quiet_under_minute)
                    : getResources().getQuantityString(R.plurals.cockpit_quiet_minutes, bucket, bucket));
                remaining.setContentDescription(null);
                renderedQuietBucket = bucket;
            }
        } else if (active && (modeChanged || seconds != renderedSeconds)) {
            remaining.setText(getString(R.string.clock_value, seconds / 60, seconds % 60));
            int minutes = (int) (seconds / 60);
            int remainder = (int) (seconds % 60);
            var res = getResources();
            String spokenSeconds = res.getQuantityString(R.plurals.timer_spoken_seconds, remainder, remainder);
            String spokenMinutes = res.getQuantityString(R.plurals.timer_spoken_minutes, minutes, minutes);
            remaining.setContentDescription(minutes == 0 ? spokenSeconds : remainder == 0 ? spokenMinutes
                : getString(R.string.timer_spoken_join, spokenMinutes, spokenSeconds));
        }
        observedPauseMillis = active ? LastPauseClosure.LOCAL.activeElapsedMillis(
            isBreak, start, end, now, elapsedNow) : -1;
        boolean confirmed = observedPauseMillis >= 0;
        phaseTarget = visualPhases.bind(foreground && confirmed, start, end);
        renderVisualPhases();
        halfwayTarget = halfway.target(foreground && confirmed, start, end, now);
        renderHalfway();
        pauseStartTarget = pauseStart.target(foreground && active, confirmed, start, end, now);
        endsToCompare = foreground && confirmed ? LastPauseClosure.LOCAL.activeEndComparison(
            isBreak, start, end, now, elapsedNow) : null;
        renderPauseStart();
        var endDetail = endLocalTime.read(confirmed, start, end, now, ZoneId.systemDefault());
        renderEndTime(endDetail);
        renderedSeconds = seconds;
        int value = active && !quiet ? PauseCockpitState.progress(start, end, now) : -1;
        progress.setVisibility(value >= 0 ? View.VISIBLE : View.GONE);
        if (value >= 0) progress.setProgress(value);
        var activePause = CockpitTouchProtection.Pause.active(isBreak, start, end, now);
        renderTouchProtection(activePause);
        renderPausePurpose(activePause);
        renderDimVisit(activePause);
        renderReturnMemo(activePause, now);
        chargeText.setVisibility(chargeSnapshot.show(foreground, activePause) ? View.VISIBLE : View.GONE);
    }

    private void changePhases(java.util.function.Consumer<PauseVisualPhases.Target> change) {
        var expected = phaseTarget;
        render(); // Reject stale input across expiry, extension or replacement.
        if (!canEditCockpitPause() || expected == null || !expected.equals(phaseTarget)) return;
        change.accept(expected);
        renderVisualPhases();
        var mode = visualPhases.view().step();
        if (mode == PauseVisualPhases.Step.CHOOSE && phaseWater.isShown()) phaseWater.requestFocus();
        else if (mode == PauseVisualPhases.Step.REST && phaseNext.isShown()) phaseNext.requestFocus();
        else if (mode == PauseVisualPhases.Step.NEXT && phaseClose.isShown()) phaseClose.requestFocus();
    }

    private void renderVisualPhases() {
        var view = visualPhases.view();
        var mode = view.step();
        phaseOpen.setVisibility(phaseTarget != null && mode == PauseVisualPhases.Step.CLOSED ? View.VISIBLE : View.GONE);
        int detailVisibility = mode == PauseVisualPhases.Step.CLOSED ? View.GONE : View.VISIBLE;
        phaseDetail.setVisibility(detailVisibility);
        phaseWater.setVisibility(mode == PauseVisualPhases.Step.CHOOSE ? View.VISIBLE : View.GONE);
        phaseSnack.setVisibility(phaseWater.getVisibility());
        phaseNext.setVisibility(mode == PauseVisualPhases.Step.REST ? View.VISIBLE : View.GONE);
        phaseClose.setVisibility(detailVisibility);
        if (mode == PauseVisualPhases.Step.CLOSED) {
            if (phaseDetail.length() != 0) phaseDetail.setText("");
            return;
        }
        int label = switch (mode) {
            case CHOOSE -> R.string.visual_phase_pick;
            case REST -> view.choice() == PauseVisualPhases.Choice.WATER
                ? R.string.visual_phase_rest_water : R.string.visual_phase_rest_snack;
            case NEXT -> view.choice() == PauseVisualPhases.Choice.WATER
                ? R.string.visual_phase_water_now : R.string.visual_phase_snack_now;
            default -> throw new IllegalStateException();
        };
        if (!getText(label).toString().contentEquals(phaseDetail.getText())) phaseDetail.setText(label);
    }

    private void renderHalfway() {
        var visible = halfway.visible(halfwayTarget);
        halfwayAction.setVisibility(halfwayTarget == null ? View.GONE : View.VISIBLE);
        int action = visible == null ? R.string.cockpit_halfway_open : R.string.cockpit_halfway_close;
        if (!getText(action).toString().contentEquals(halfwayAction.getText())) halfwayAction.setText(action);
        halfwayDetail.setVisibility(visible == null ? View.GONE : View.VISIBLE);
        CharSequence detail = visible == null ? "" : getText(visible == PauseHalfway.Status.BEFORE
            ? R.string.cockpit_halfway_before : R.string.cockpit_halfway_reached);
        if (!detail.toString().contentEquals(halfwayDetail.getText())) halfwayDetail.setText(detail);
    }

    private void renderPauseStart() {
        var detail = pauseStart.detail(pauseStartTarget);
        renderEndComparison(detail == null ? null : endsToCompare);
        pauseStartAction.setVisibility(pauseStartTarget == null ? View.GONE : View.VISIBLE);
        int action = detail == null ? R.string.cockpit_start_open : R.string.cockpit_start_close;
        if (!getText(action).toString().contentEquals(pauseStartAction.getText())) pauseStartAction.setText(action);
        int visibility = detail == null ? View.GONE : View.VISIBLE;
        pauseStartDetail.setVisibility(visibility);
        pauseElapsedDetail.setVisibility(visibility);
        if (detail == null) {
            if (pauseStartDetail.length() != 0) pauseStartDetail.setText("");
            if (pauseElapsedDetail.length() != 0) pauseElapsedDetail.setText("");
            return;
        }
        // Format the actual start instant in the watch's current system format; never derive it.
        String text = detail.startMillis() == null ? getString(R.string.cockpit_start_unknown)
            : getString(R.string.cockpit_start_at, DateFormat.getTimeFormat(this).format(new Date(detail.startMillis())));
        if (!text.contentEquals(pauseStartDetail.getText())) pauseStartDetail.setText(text);
        int minutes = pauseStart.elapsedMinutes(pauseStartTarget, observedPauseMillis);
        String elapsed = minutes < 0 ? getString(R.string.cockpit_elapsed_unknown)
            : minutes == 0 ? getString(R.string.cockpit_elapsed_under_minute)
            : getResources().getQuantityString(R.plurals.cockpit_elapsed_minutes, minutes, minutes);
        if (!elapsed.contentEquals(pauseElapsedDetail.getText())) pauseElapsedDetail.setText(elapsed);
    }

    private void renderEndComparison(PauseEndComparison ends) {
        int visibility = ends == null ? View.GONE : View.VISIBLE;
        originalEndDetail.setVisibility(visibility);
        currentEndDetail.setVisibility(visibility);
        if (ends == null) {
            if (originalEndDetail.length() != 0) originalEndDetail.setText("");
            if (currentEndDetail.length() != 0) currentEndDetail.setText("");
            return;
        }
        var zone = ZoneId.systemDefault();
        var format = ends.format(zone);
        updateComparedEnd(originalEndDetail, R.string.cockpit_compare_original, ends.original(), zone, format);
        updateComparedEnd(currentEndDetail, R.string.cockpit_compare_current, ends.current(), zone, format);
    }

    private void updateComparedEnd(TextView row, int label, long instant, ZoneId zone,
            PauseEndComparison.Format format) {
        String clock = formatPauseEnd(instant, zone, format.includeDates(), PauseEndLocalTime.utcLabel(instant, zone, format.includeOffsets()));
        String text = getString(label, clock);
        if (!text.contentEquals(row.getText())) row.setText(text);
    }

    private void renderEndTime(PauseEndLocalTime.Detail detail) {
        time.setVisibility(detail != null ? View.VISIBLE : View.GONE);
        if (detail == null) {
            if (time.length() != 0) time.setText("");
            renderedEnd = null;
            renderedEndClock = null;
            return;
        }
        var key = new ClockLabelKey(detail.endMillis(), detail.zone(), DateFormat.is24HourFormat(this),
            getResources().getConfiguration().getLocales().toLanguageTags());
        if (detail.equals(renderedEnd) && key.equals(renderedEndClock)) return;
        String clock = formatPauseEnd(detail.endMillis(), detail.zone(), detail.differentDay(), detail.utcLabel());
        String text = getString(R.string.interval_ends_at, clock);
        if (!text.contentEquals(time.getText())) time.setText(text);
        renderedEnd = detail;
        renderedEndClock = key;
    }

    private String formatPauseEnd(long millis, ZoneId zone, boolean dateVisible, String utc) {
        var date = new Date(millis);
        var tz = TimeZone.getTimeZone(zone);
        var clockFormat = DateFormat.getTimeFormat(this);
        clockFormat.setTimeZone(tz);
        String clock = clockFormat.format(date);
        if (dateVisible) {
            var dateFormat = DateFormat.getDateFormat(this);
            dateFormat.setTimeZone(tz);
            clock = getString(R.string.cockpit_end_with_date, dateFormat.format(date), clock);
        }
        if (utc != null) clock = getString(R.string.cockpit_end_with_zone, clock, utc);
        return clock;
    }

    private void renderLastPause(LastPauseClosure.Receipt closure) {
        if (closure == null) lastPauseOpen = false;
        lastPauseAction.setVisibility(closure == null ? View.GONE : View.VISIBLE);
        int action = lastPauseOpen ? R.string.cockpit_last_pause_close : R.string.cockpit_last_pause;
        if (!getText(action).toString().contentEquals(lastPauseAction.getText())) lastPauseAction.setText(action);
        boolean show = lastPauseOpen && closure != null;
        CharSequence detail = !show ? "" : getText(closure.cause() == LastPauseClosure.Cause.ELAPSED
            ? R.string.cockpit_last_pause_elapsed : R.string.cockpit_last_pause_stopped);
        if (!detail.toString().contentEquals(lastPauseDetail.getText())) lastPauseDetail.setText(detail);
        lastPauseDetail.setVisibility(show ? View.VISIBLE : View.GONE);
        shownDuration = show && closure.durationMillis() >= 0 ? closure : null;
        lastPauseDuration.setVisibility(shownDuration == null ? View.GONE : View.VISIBLE);
        removeLastDuration.setVisibility(shownDuration == null ? View.GONE : View.VISIBLE);
        if (shownDuration == null) {
            if (lastPauseDuration.length() != 0) lastPauseDuration.setText("");
            return;
        }
        int minutes = (int) (shownDuration.durationMillis() / 60_000L);
        CharSequence time = minutes == 0 ? getText(R.string.cockpit_quiet_under_minute)
            : getResources().getQuantityString(R.plurals.cockpit_walk_minutes, minutes, minutes);
        String duration = getString(R.string.last_pause_duration_value, time);
        if (!duration.contentEquals(lastPauseDuration.getText())) lastPauseDuration.setText(duration);
    }

    private void renderWalk(PauseWalkSession.Display display) {
        walkShown = display;
        walkAction.setVisibility(display == null ? View.GONE : View.VISIBLE);
        walkDetail.setVisibility(display == null ? View.GONE : View.VISIBLE);
        if (display == null) {
            if (walkDetail.length() != 0) walkDetail.setText("");
            return;
        }
        int action = switch (display.stage()) {
            case READY -> R.string.cockpit_walk_start;
            case RUNNING -> R.string.cockpit_walk_finish;
            case ENDED -> R.string.cockpit_walk_clear;
        };
        if (!getText(action).toString().contentEquals(walkAction.getText())) walkAction.setText(action);
        CharSequence detail;
        if (display.stage() == PauseWalkSession.Stage.READY) {
            detail = getText(R.string.cockpit_walk_hint);
        } else {
            int minutes = display.minutes();
            CharSequence duration = minutes == 0 ? getText(R.string.cockpit_quiet_under_minute)
                : getResources().getQuantityString(R.plurals.cockpit_walk_minutes, minutes, minutes);
            detail = getString(display.stage() == PauseWalkSession.Stage.RUNNING
                ? R.string.cockpit_walk_running : R.string.cockpit_walk_finished, duration);
        }
        if (!detail.toString().contentEquals(walkDetail.getText())) walkDetail.setText(detail);
    }

    private CockpitTouchProtection.Pause currentTouchPause() {
        var values = state.getAll();
        long start = values.get(WearActivity.STARTED_AT) instanceof Long written ? written : 0L;
        long end = values.get(PauseReminder.END) instanceof Long written ? written : 0L;
        return CockpitTouchProtection.Pause.active(Boolean.TRUE.equals(values.get(PauseReminder.BREAK)),
            start, end, System.currentTimeMillis());
    }

    private boolean canEditCockpitPause() {
        return foreground && !touchProtection.locked(currentTouchPause());
    }

    private void renderTouchProtection(CockpitTouchProtection.Pause current) {
        touchTarget = foreground ? current : null;
        boolean locked = touchProtection.locked(current);
        touchProtectionAction.setVisibility(touchTarget == null ? View.GONE : View.VISIBLE);
        int action = locked ? R.string.cockpit_touch_unlock : R.string.cockpit_touch_lock;
        if (!getText(action).toString().contentEquals(touchProtectionAction.getText())) {
            touchProtectionAction.setText(action);
        }
        for (var button : new Button[]{walkAction, turnaroundAction, phaseOpen, phaseWater,
                phaseSnack, phaseNext, phaseClose}) button.setEnabled(!locked);
        for (int i = 0; i < turnaroundOptions.getChildCount(); i++) {
            turnaroundOptions.getChildAt(i).setEnabled(!locked);
        }
    }

    private static int purposeLabel(CockpitPausePurpose.Choice choice) {
        return switch (choice) {
            case RESTROOM -> R.string.pause_purpose_restroom;
            case SNACK -> R.string.pause_purpose_snack;
            case STRETCH -> R.string.pause_purpose_stretch;
        };
    }

    private void choosePausePurpose(CockpitPausePurpose.Choice choice) {
        var current = currentTouchPause();
        if (!CockpitPausePurpose.LOCAL.select(purposeEditing, current, choice,
                purposeOptions.isShown() && canEditCockpitPause())) return;
        purposeEditing = null;
        render();
        if (purposeAction.isShown()) purposeAction.requestFocus();
    }

    private void renderPausePurpose(CockpitTouchProtection.Pause active) {
        var choice = CockpitPausePurpose.LOCAL.read(active);
        boolean editable = foreground && active != null && !touchProtection.locked(active);
        if (!editable || !active.equals(purposeEditing)) purposeEditing = null;
        purposeOptions.setVisibility(purposeEditing == null ? View.GONE : View.VISIBLE);
        purposeAction.setVisibility(editable ? View.VISIBLE : View.GONE);
        int action = purposeEditing == null ? R.string.pause_purpose_choose : R.string.pause_purpose_close;
        if (!getText(action).toString().contentEquals(purposeAction.getText())) purposeAction.setText(action);
        CharSequence detail = choice == null ? "" : getString(R.string.pause_purpose_value, getText(purposeLabel(choice)));
        if (!detail.toString().contentEquals(purposeText.getText())) purposeText.setText(detail);
        purposeText.setVisibility(choice == null ? View.GONE : View.VISIBLE);
    }

    private void onWalkAction() {
        if (!canEditCockpitPause()) return;
        var shown = walkShown;
        if (!foreground || shown == null || !walkAction.isShown()) return;
        var current = state.getAll();
        long now = System.currentTimeMillis();
        long start = current.get(WearActivity.STARTED_AT) instanceof Long written ? written : 0L;
        long end = current.get(PauseReminder.END) instanceof Long written ? written : 0L;
        var owner = PauseWalkSession.owner(Boolean.TRUE.equals(current.get(PauseReminder.BREAK)), start, end, now);
        if (walk.act(shown, owner, now, android.os.SystemClock.elapsedRealtime())) render();
    }

    private Button turnButton(int label, Runnable action) {
        var button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(13);
        button.setMinHeight(dp(48));
        button.setSoundEffectsEnabled(false);
        button.setHapticFeedbackEnabled(false);
        button.setVisibility(View.GONE);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private PauseWalkSession.Display currentWalk(long now, long elapsed) {
        var snapshot = state.getAll();
        long start = snapshot.get(WearActivity.STARTED_AT) instanceof Long written ? written : 0L;
        long end = snapshot.get(PauseReminder.END) instanceof Long written ? written : 0L;
        return walk.read(PauseWalkSession.owner(Boolean.TRUE.equals(snapshot.get(PauseReminder.BREAK)),
            start, end, now), now, elapsed);
    }

    private void toggleTurnaround() {
        if (!canEditCockpitPause()) return;
        var shown = walkShown;
        if (!foreground || shown == null || shown.stage() != PauseWalkSession.Stage.READY) return;
        var current = currentWalk(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime());
        if (current == null || current.stage() != PauseWalkSession.Stage.READY
                || !current.owner().equals(shown.owner())) return;
        choosingTurnaround = current.owner().equals(choosingTurnaround) ? null : current.owner();
        render();
    }

    private void setTurnaround(int minutes) {
        if (!canEditCockpitPause()) return;
        var choosing = choosingTurnaround;
        if (!foreground || choosing == null || !turnaroundOptions.isShown()) return;
        long wall = System.currentTimeMillis(), elapsed = android.os.SystemClock.elapsedRealtime();
        var current = currentWalk(wall, elapsed);
        if (current == null || current.stage() != PauseWalkSession.Stage.READY
                || !choosing.equals(current.owner())) return;
        if (minutes == 0) turnaround.clear();
        else if (!turnaround.set(choosing, wall, elapsed, minutes)) return;
        choosingTurnaround = null;
        render();
    }

    private void renderTurnaround(PauseWalkSession.Display display, long wall, long elapsed) {
        var owner = display == null || display.stage() == PauseWalkSession.Stage.ENDED ? null : display.owner();
        var planned = turnaround.read(owner, wall, elapsed);
        boolean editable = foreground && display != null && display.stage() == PauseWalkSession.Stage.READY;
        if (!editable || !display.owner().equals(choosingTurnaround)) choosingTurnaround = null;
        boolean choosing = choosingTurnaround != null;
        turnaroundAction.setVisibility(editable ? View.VISIBLE : View.GONE);
        int action = choosing ? R.string.walk_turn_close : R.string.walk_turn_choose;
        if (!getText(action).toString().contentEquals(turnaroundAction.getText())) turnaroundAction.setText(action);
        turnaroundOptions.setVisibility(choosing ? View.VISIBLE : View.GONE);
        removeTurnaround.setVisibility(choosing && planned != null ? View.VISIBLE : View.GONE);
        boolean show = foreground && planned != null;
        turnaroundSummary.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) {
            if (turnaroundSummary.length() != 0) turnaroundSummary.setText("");
            return;
        }
        Date at = new Date(planned.atWall());
        String clock = DateFormat.getTimeFormat(this).format(at);
        var zone = java.time.ZoneId.systemDefault();
        if (!at.toInstant().atZone(zone).toLocalDate()
                .equals(java.time.Instant.ofEpochMilli(wall).atZone(zone).toLocalDate())) {
            clock = DateFormat.getDateFormat(this).format(at) + " · " + clock;
        }
        long left = planned.leftMillis();
        CharSequence detail;
        if (left == 0) detail = getText(R.string.walk_turn_reached);
        else if (left < 60_000L) detail = getText(R.string.cockpit_quiet_under_minute);
        else {
            int mins = (int) (left / 60_000L);
            detail = getResources().getQuantityString(R.plurals.cockpit_walk_minutes, mins, mins);
        }
        String text = getString(R.string.walk_turn_summary, clock, detail);
        if (!text.contentEquals(turnaroundSummary.getText())) turnaroundSummary.setText(text);
    }

    private void toggleQuiet() {
        QuietTarget shown = quietTarget;
        if (!foreground || shown == null || !quietAction.isShown()) return;
        var current = state.getAll();
        long now = System.currentTimeMillis();
        if (!Long.valueOf(shown.start()).equals(current.get(WearActivity.STARTED_AT))
                || !Long.valueOf(shown.end()).equals(current.get(PauseReminder.END))
                || !PauseCockpitState.active(Boolean.TRUE.equals(current.get(PauseReminder.BREAK)), shown.end(), now)
                || shown.start() > now) return;
        quietStart = quietStart == 0 ? shown.start() : 0;
        render();
    }

    private void openReturnPicker() {
        var shown = currentTouchPause();
        if (shown == null || !canEditCockpitPause() || returnPicker != null || !returnTimeAction.isShown()) return;
        long wallNow = System.currentTimeMillis();
        var zone = ZoneId.systemDefault();
        var local = Instant.ofEpochMilli(wallNow).atZone(zone);
        var saved = CockpitReturnMemo.LOCAL.read(shown);
        var initial = saved != null && !saved.past(wallNow) && zone.equals(saved.agreedZone())
            ? Instant.ofEpochMilli(saved.millis()).atZone(zone) : local;
        returnChoiceInvalid = false;
        var dialog = new android.app.TimePickerDialog(this, (view, hour, minute) -> {
            var choice = DepartureMemo.agreed(local.toLocalDate(), hour, minute, zone,
                ZoneId.systemDefault(), System.currentTimeMillis());
            var current = currentTouchPause();
            if (returnPicker == null || !canEditCockpitPause()
                    || current == null || current.start() != shown.start()) return;
            returnChoiceInvalid = choice == null;
            if (choice != null) CockpitReturnMemo.LOCAL.set(shown, current, choice, true);
            render();
        }, initial.getHour(), initial.getMinute(), DateFormat.is24HourFormat(this));
        returnPicker = dialog;
        dialog.setTitle(R.string.cockpit_return_time_choose);
        dialog.setOnDismissListener(d -> {
            if (returnPicker == dialog) returnPicker = null;
            if (returnTimeAction.isShown()) returnTimeAction.requestFocus();
        });
        dialog.show();
    }

    private void renderReturnMemo(CockpitTouchProtection.Pause active, long now) {
        var memo = CockpitReturnMemo.LOCAL.read(active);
        boolean editable = foreground && active != null && !touchProtection.locked(active);
        if (!editable) {
            returnChoiceInvalid = false;
            if (returnPicker != null) {
                var old = returnPicker;
                returnPicker = null;
                old.dismiss();
            }
        }
        returnTimeAction.setVisibility(editable ? View.VISIBLE : View.GONE);
        returnTimeClear.setVisibility(editable && memo != null ? View.VISIBLE : View.GONE);
        returnTimeError.setVisibility(editable && returnChoiceInvalid ? View.VISIBLE : View.GONE);
        returnTimeDetail.setVisibility(foreground && memo != null ? View.VISIBLE : View.GONE);
        if (memo == null || !foreground) return;
        var timeFormat = DateFormat.getTimeFormat(this);
        timeFormat.setTimeZone(java.util.TimeZone.getTimeZone(memo.agreedZone()));
        String shown = timeFormat.format(new Date(memo.millis()));
        if (memo.showDate(now, ZoneId.systemDefault())) {
            var dateFormat = DateFormat.getDateFormat(this);
            dateFormat.setTimeZone(java.util.TimeZone.getTimeZone(memo.agreedZone()));
            shown = dateFormat.format(new Date(memo.millis())) + " · " + shown + " · " + memo.agreedZone().getId();
        }
        String text = getString(memo.past(now) ? R.string.cockpit_return_time_past
            : R.string.cockpit_return_time_value, shown);
        if (!text.contentEquals(returnTimeDetail.getText())) returnTimeDetail.setText(text);
    }

    private boolean isChargingAtOpen() {
        try {
            // Null receiver reads the current system snapshot once without subscribing.
            var sample = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            return sample != null && Intent.ACTION_BATTERY_CHANGED.equals(sample.getAction())
                && sample.getBooleanExtra(android.os.BatteryManager.EXTRA_PRESENT, true)
                && sample.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                    == android.os.BatteryManager.BATTERY_STATUS_CHARGING;
        } catch (SecurityException unavailable) {
            return false;
        }
    }

    private void renderDimVisit(CockpitTouchProtection.Pause active) {
        shownDimPause = foreground && !highContrast && active != null ? active.start() : 0;
        boolean dimmed = dimVisit.shown(foreground, highContrast, shownDimPause);
        dimVisitAction.setVisibility(shownDimPause == 0 ? View.GONE : View.VISIBLE);
        int action = dimmed ? R.string.cockpit_dim_off : R.string.cockpit_dim_on;
        if (!getText(action).toString().contentEquals(dimVisitAction.getText())) dimVisitAction.setText(action);
        if (dimRendered != dimmed) {
            dimRendered = dimmed;
            contrastCard.setColor(highContrast || dimmed ? CockpitContrastPalette.PAPER : SURFACE);
        }
    }

    private void applyReadingPalette() {
        int ink = CockpitContrastPalette.INK;
        contrastCard.setColor(highContrast || dimRendered ? CockpitContrastPalette.PAPER : SURFACE);
        contrastCard.setStroke(highContrast ? dp(2) : 0, highContrast ? ink : 0);
        progress.setProgressTintList(ColorStateList.valueOf(highContrast ? ink : AMBER));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(
            highContrast ? CockpitContrastPalette.TRACK : 0xff344a5d));
        for (var entry : standardLabelColors.entrySet()) {
            entry.getKey().setTextColor(highContrast ? ink : entry.getValue());
        }
        contrastAction.setText(highContrast ? R.string.cockpit_contrast_off : R.string.cockpit_contrast_on);
    }

    private TextView label(LinearLayout parent, int sizeSp, int color) {
        var label = new TextView(this);
        label.setGravity(Gravity.CENTER);
        label.setTextSize(sizeSp);
        label.setTextColor(highContrast ? CockpitContrastPalette.INK : color);
        standardLabelColors.put(label, color);
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return label;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
