package app.kiloquest.wear;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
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

import java.time.ZoneId;
import java.util.Date;

/** Glance-only: no access to timer actions, alarms, sensors or network. */
public final class PauseCockpitActivity extends Activity {
    private static final int WINDOW_BACKGROUND = 0xff000000;
    private static final int SURFACE = 0xff192a36;
    private static final int AMBER = 0xffffce82;
    private static final int FOREGROUND = 0xffeff8ff;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private TextView phase, remaining, time, localPlannedEnd, referencePlannedEnd;
    private SharedPreferences referenceZone;
    private boolean readReferenceZone;
    private ZoneId lastReferenceZone;
    private record TimeDisplayKey(long end, ZoneId watch, ZoneId reference, boolean twentyFourHour) {}
    private TimeDisplayKey renderedTime;
    private LinearLayout timerCard;
    private Button planner, breakReadoutToggle;
    private boolean foreground, renderedCoarse;
    private int renderedBucket;
    private Drawable defaultPlannerBackground, defaultReadoutBackground;
    private ColorStateList defaultPlannerTint, defaultPlannerText, defaultReadoutTint, defaultReadoutText;
    private boolean highContrastShown;
    private ProgressBar progress;
    private long renderedSeconds = Long.MIN_VALUE;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            ui.postDelayed(this, 500);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        state = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        referenceZone = getSharedPreferences(BreakReferenceZone.STORE, MODE_PRIVATE);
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
        timerCard = card;
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(6), dp(8), dp(6), dp(10));
        var background = new GradientDrawable();
        background.setColor(SURFACE);
        background.setCornerRadius(dp(20));
        card.setBackground(background);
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

        planner = new Button(this);
        defaultPlannerBackground = planner.getBackground();
        defaultPlannerTint = planner.getBackgroundTintList();
        defaultPlannerText = planner.getTextColors();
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
        breakReadoutToggle = new Button(this);
        defaultReadoutBackground = breakReadoutToggle.getBackground();
        defaultReadoutTint = breakReadoutToggle.getBackgroundTintList();
        defaultReadoutText = breakReadoutToggle.getTextColors();
        breakReadoutToggle.setAllCaps(false);
        breakReadoutToggle.setMinHeight(dp(48));
        breakReadoutToggle.setTextSize(13);
        breakReadoutToggle.setSoundEffectsEnabled(false);
        breakReadoutToggle.setHapticFeedbackEnabled(false);
        breakReadoutToggle.setVisibility(View.GONE);
        breakReadoutToggle.setOnClickListener(v -> {
            if (!foreground || !PauseCockpitState.active(state.getBoolean(PauseReminder.BREAK, false),
                    state.getLong(PauseReminder.END, 0), System.currentTimeMillis())) return;
            BreakReadout.toggle(state);
            render();
        });
        var readoutParams = new LinearLayout.LayoutParams(-1, -2);
        readoutParams.topMargin = dp(4);
        content.addView(breakReadoutToggle, readoutParams);
        // Keep the entire optional pair below the existing countdown and navigation actions.
        localPlannedEnd = label(content, 12, FOREGROUND);
        referencePlannedEnd = label(content, 12, FOREGROUND);
        for (TextView row : new TextView[]{localPlannedEnd, referencePlannedEnd}) {
            row.setPadding(0, dp(6), 0, dp(3));
            row.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
            row.setVisibility(View.GONE);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        renderedTime = null; // Re-read time/zone formatting on return.
        readReferenceZone = false;
        tick.run();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        render();
    }

    @Override protected void onPause() {
        foreground = false;
        breakReadoutToggle.setVisibility(View.GONE);
        localPlannedEnd.setVisibility(View.GONE);
        referencePlannedEnd.setVisibility(View.GONE);
        super.onPause();
    }

    @Override protected void onStop() {
        ui.removeCallbacks(tick);
        super.onStop();
    }

    private void render() {
        // Read a fresh snapshot; a stopped/replaced timer is never restarted here.
        long now = System.currentTimeMillis();
        long end = state.getLong(PauseReminder.END, 0);
        boolean active = PauseCockpitState.active(state.getBoolean(PauseReminder.BREAK, false), end, now);
        long seconds = active ? PausePlan.secondsRemaining(end, now) : -1;
        if ((seconds < 0) != (renderedSeconds < 0) || renderedSeconds == Long.MIN_VALUE) {
            phase.setText(active ? R.string.cockpit_active : R.string.cockpit_idle);
            remaining.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        renderContrast(active && state.getBoolean(TimerContrast.KEY, false));
        boolean coarse = active && BreakReadout.enabled(state);
        int bucket = coarse ? BreakReadout.bucket(end, now) : 0;
        boolean modeChanged = coarse != renderedCoarse;
        if (modeChanged) remaining.setTextSize(coarse ? 18 : 31);
        int action = coarse ? R.string.break_readout_exact : R.string.break_readout_coarse;
        if (!getText(action).toString().contentEquals(breakReadoutToggle.getText())) {
            breakReadoutToggle.setText(action);
        }
        breakReadoutToggle.setVisibility(foreground && active ? View.VISIBLE : View.GONE);
        if (coarse) {
            if (modeChanged || bucket != renderedBucket) {
                String text = BreakReadout.text(this, bucket);
                remaining.setText(text);
                remaining.setContentDescription(getString(R.string.break_readout_spoken, text));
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
        renderPlannedTime(active, end, now);
        renderedSeconds = seconds;
        renderedCoarse = coarse;
        renderedBucket = bucket;
        int value = active && !coarse ? PauseCockpitState.progress(state.getLong(WearActivity.STARTED_AT, 0), end, now) : -1;
        progress.setVisibility(value >= 0 ? View.VISIBLE : View.GONE);
        if (value >= 0) progress.setProgress(value);
    }

    private void renderPlannedTime(boolean active, long end, long now) {
        if (!active) {
            time.setVisibility(View.GONE);
            localPlannedEnd.setVisibility(View.GONE);
            referencePlannedEnd.setVisibility(View.GONE);
            renderedTime = null;
            return;
        }
        ZoneId watch = ZoneId.systemDefault();
        if (!readReferenceZone) {
            lastReferenceZone = BreakReferenceZone.chosen(referenceZone.getAll().get(BreakReferenceZone.SELECTED));
            readReferenceZone = true;
        }
        ZoneId reference = foreground && lastReferenceZone != null
                && BreakReferenceZone.knownActiveBreak(state.getAll(), now, end)
                && !BreakReferenceZone.sameZone(watch, lastReferenceZone) ? lastReferenceZone : null;
        var key = new TimeDisplayKey(end, watch, reference, DateFormat.is24HourFormat(this));
        if (!key.equals(renderedTime)) {
            if (reference == null) {
                time.setText(getString(R.string.interval_ends_at, DateFormat.getTimeFormat(this).format(new Date(end))));
            } else {
                var display = BreakReferenceZone.format(this, end, watch, reference);
                localPlannedEnd.setText(getString(R.string.break_zone_planned_local, display.onWatch()));
                referencePlannedEnd.setText(getString(R.string.break_zone_planned_reference, display.reference()));
            }
            renderedTime = key;
        }
        time.setVisibility(reference == null ? View.VISIBLE : View.GONE);
        localPlannedEnd.setVisibility(reference == null ? View.GONE : View.VISIBLE);
        referencePlannedEnd.setVisibility(reference == null ? View.GONE : View.VISIBLE);
    }

    private void renderContrast(boolean high) {
        if (high == highContrastShown) return;
        highContrastShown = high;
        var card = new GradientDrawable();
        card.setColor(high ? TimerContrast.BACKGROUND : SURFACE);
        card.setCornerRadius(dp(20));
        if (high) card.setStroke(dp(1), TimerContrast.FOREGROUND);
        timerCard.setBackground(card);
        phase.setTextColor(high ? TimerContrast.FOREGROUND : AMBER);
        remaining.setTextColor(high ? TimerContrast.FOREGROUND : FOREGROUND);
        time.setTextColor(high ? TimerContrast.FOREGROUND : FOREGROUND);
        localPlannedEnd.setTextColor(high ? TimerContrast.FOREGROUND : FOREGROUND);
        referencePlannedEnd.setTextColor(high ? TimerContrast.FOREGROUND : FOREGROUND);
        progress.setProgressTintList(ColorStateList.valueOf(high ? TimerContrast.FOREGROUND : AMBER));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(high ? TimerContrast.TRACK : 0xff344a5d));
        paintAction(planner, high, defaultPlannerBackground, defaultPlannerTint, defaultPlannerText);
        paintAction(breakReadoutToggle, high, defaultReadoutBackground, defaultReadoutTint, defaultReadoutText);
    }

    private void paintAction(Button button, boolean high, Drawable background,
            ColorStateList tint, ColorStateList text) {
        if (high) {
            var edge = new GradientDrawable();
            edge.setColor(TimerContrast.BACKGROUND);
            edge.setCornerRadius(dp(24));
            edge.setStroke(dp(1), TimerContrast.FOREGROUND);
            button.setBackgroundTintList(null);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(TimerContrast.RIPPLE), edge, null));
            button.setTextColor(TimerContrast.FOREGROUND);
        } else {
            button.setBackground(background);
            button.setBackgroundTintList(tint);
            button.setTextColor(text);
        }
    }

    private TextView label(LinearLayout parent, int sizeSp, int color) {
        var label = new TextView(this);
        label.setGravity(Gravity.CENTER);
        label.setTextSize(sizeSp);
        label.setTextColor(color);
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return label;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
