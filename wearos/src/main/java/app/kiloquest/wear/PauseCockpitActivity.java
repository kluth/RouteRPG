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

import java.util.Date;

/** Glance-only: no access to timer actions, alarms, sensors or network. */
public final class PauseCockpitActivity extends Activity {
    private static final int WINDOW_BACKGROUND = 0xff000000;
    private static final int SURFACE = 0xff192a36;
    private static final int AMBER = 0xffffce82;
    private static final int FOREGROUND = 0xffeff8ff;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences state;
    private TextView phase, remaining, time;
    private LinearLayout timerCard;
    private Button planner;
    private Drawable defaultPlannerBackground;
    private ColorStateList defaultPlannerTint, defaultPlannerText;
    private boolean highContrastShown;
    private ProgressBar progress;
    private long renderedSeconds = Long.MIN_VALUE;
    private long renderedEnd;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            ui.postDelayed(this, 500);
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        state = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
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
    }

    @Override protected void onStart() {
        super.onStart();
        renderedEnd = 0; // Re-read time/zone formatting on return.
        tick.run();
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
            time.setVisibility(active ? View.VISIBLE : View.GONE);
        }
        renderContrast(active && state.getBoolean(TimerContrast.KEY, false));
        if (active && seconds != renderedSeconds) {
            remaining.setText(getString(R.string.clock_value, seconds / 60, seconds % 60));
            int minutes = (int) (seconds / 60);
            int remainder = (int) (seconds % 60);
            var res = getResources();
            String spokenSeconds = res.getQuantityString(R.plurals.timer_spoken_seconds, remainder, remainder);
            String spokenMinutes = res.getQuantityString(R.plurals.timer_spoken_minutes, minutes, minutes);
            remaining.setContentDescription(minutes == 0 ? spokenSeconds : remainder == 0 ? spokenMinutes
                : getString(R.string.timer_spoken_join, spokenMinutes, spokenSeconds));
        }
        if (active && end != renderedEnd) {
            time.setText(getString(R.string.interval_ends_at, DateFormat.getTimeFormat(this).format(new Date(end))));
            renderedEnd = end;
        }
        renderedSeconds = seconds;
        int value = active ? PauseCockpitState.progress(state.getLong(WearActivity.STARTED_AT, 0), end, now) : -1;
        progress.setVisibility(value >= 0 ? View.VISIBLE : View.GONE);
        if (value >= 0) progress.setProgress(value);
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
        progress.setProgressTintList(ColorStateList.valueOf(high ? TimerContrast.FOREGROUND : AMBER));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(high ? TimerContrast.TRACK : 0xff344a5d));
        if (high) {
            var edge = new GradientDrawable();
            edge.setColor(TimerContrast.BACKGROUND);
            edge.setStroke(dp(1), TimerContrast.FOREGROUND);
            edge.setCornerRadius(dp(24));
            planner.setBackgroundTintList(null);
            planner.setBackground(new RippleDrawable(ColorStateList.valueOf(TimerContrast.RIPPLE), edge, null));
            planner.setTextColor(TimerContrast.FOREGROUND);
        } else {
            planner.setBackground(defaultPlannerBackground);
            planner.setBackgroundTintList(defaultPlannerTint);
            planner.setTextColor(defaultPlannerText);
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
