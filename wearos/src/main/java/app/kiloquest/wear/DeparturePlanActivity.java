package app.kiloquest.wear;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Map;

/** An offline display preference; does not drive the timer or schedule any work. */
public final class DeparturePlanActivity extends Activity {
    private static final String ZONE = "zone", BASE_DATE = "base_date", DAY = "day", HOUR = "hour", MINUTE = "minute";
    private SharedPreferences timer, departures;
    private ZoneId zone;
    private LocalDate baseDate;
    private int day = -1, hour = -1, minute = -1;
    private Button pickDay, pickHour, pickMinute, save;
    private TextView error;
    private AlertDialog choiceDialog;
    private boolean foreground;
    private final SharedPreferences.OnSharedPreferenceChangeListener timerListener = (p, key) -> {
        if (!idleTimer(p.getAll())) finish();
    };

    static boolean idleTimer(Map<String, ?> state) {
        // Expired but undismissed intervals are still sessions. Incomplete ownership is not idle.
        Object end = state.get(PauseReminder.END);
        return (end == null && !state.containsKey(PauseReminder.END) || Long.valueOf(0L).equals(end))
            && !state.containsKey(PauseReminder.OWNER) && !state.containsKey(WearActivity.STARTED_AT)
            && !state.containsKey(PauseReminder.BREAK);
    }

    static String summary(Context context, Object raw, Instant now) {
        if (raw == null) return "";
        PlannedDeparture value = PlannedDeparture.decode(raw);
        if (value == null) return context.getString(R.string.departure_unknown);
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(locale).withZone(value.zone()).format(value.instant());
        return context.getString(value.pastAt(now) ? R.string.departure_past_value : R.string.departure_value,
            time, value.zone().getId());
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        timer = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        if (!idleTimer(timer.getAll())) { finish(); return; }
        departures = getSharedPreferences(PlannedDeparture.STORE, MODE_PRIVATE);
        try {
            zone = saved == null ? ZoneId.systemDefault() : ZoneId.of(saved.getString(ZONE, ""));
            baseDate = saved == null ? now().atZone(zone).toLocalDate() : LocalDate.parse(saved.getString(BASE_DATE, ""));
        } catch (DateTimeException invalid) {
            finish();
            return;
        }
        if (saved != null) {
            day = saved.getInt(DAY, -1);
            hour = saved.getInt(HOUR, -1);
            minute = saved.getInt(MINUTE, -1);
        }

        boolean round = getResources().getConfiguration().isScreenRound();
        var scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(!round);
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(round ? 26 : 16), dp(round ? 25 : 16),
            dp(round ? 26 : 16), dp(round ? 32 : 16));
        scroll.addView(content);
        setContentView(scroll);

        var heading = label(content, getText(R.string.departure_edit), 18);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        label(content, getText(R.string.departure_stopped_copy), 13);
        label(content, getString(R.string.departure_zone_at_edit, zone.getId()), 13);
        String existing = summary(this, departures.getAll().get(PlannedDeparture.VALUE), now());
        if (!existing.isEmpty()) label(content, existing, 13);
        pickDay = button(content, R.string.departure_day, this::chooseDay);
        pickHour = button(content, R.string.departure_hour, () -> chooseNumber(true));
        pickMinute = button(content, R.string.departure_minute, () -> chooseNumber(false));
        error = label(content, "", 13);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        save = button(content, R.string.departure_save, this::savePlan);
        if (departures.contains(PlannedDeparture.VALUE))
            button(content, R.string.departure_clear, this::clearPlan);
        button(content, R.string.departure_back, this::finish);
        refreshChoice();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!idleTimer(timer.getAll())) { finish(); return; }
        foreground = !isFinishing();
        if (foreground) timer.registerOnSharedPreferenceChangeListener(timerListener);
    }

    @Override protected void onPause() {
        foreground = false;
        timer.unregisterOnSharedPreferenceChangeListener(timerListener);
        if (choiceDialog != null) { choiceDialog.dismiss(); choiceDialog = null; }
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (zone == null || baseDate == null) return;
        outState.putString(ZONE, zone.getId());
        outState.putString(BASE_DATE, baseDate.toString());
        outState.putInt(DAY, day);
        outState.putInt(HOUR, hour);
        outState.putInt(MINUTE, minute);
    }

    private static Instant now() { return Instant.ofEpochMilli(System.currentTimeMillis()); }

    private boolean canEdit() {
        if (!foreground || isFinishing()) return false;
        if (idleTimer(timer.getAll())) return true;
        finish();
        return false;
    }

    private void chooseDay() {
        if (!canEdit()) return;
        choiceDialog = new AlertDialog.Builder(this).setTitle(R.string.departure_day)
            .setItems(new String[]{date(baseDate), date(baseDate.plusDays(1))}, (d, selected) -> {
                if (!canEdit()) return;
                day = selected;
                refreshChoice();
            }).setNegativeButton(android.R.string.cancel, null).show();
        silenceChoiceDialog();
    }

    private void chooseNumber(boolean forHour) {
        if (!canEdit()) return;
        String[] options = new String[forHour ? 24 : 60];
        for (int i = 0; i < options.length; i++) options[i] = number(i);
        choiceDialog = new AlertDialog.Builder(this).setTitle(forHour ? R.string.departure_hour : R.string.departure_minute)
            .setItems(options, (d, number) -> {
                if (!canEdit()) return;
                if (forHour) hour = number; else minute = number;
                refreshChoice();
            }).setNegativeButton(android.R.string.cancel, null).show();
        silenceChoiceDialog();
    }

    private void silenceChoiceDialog() {
        for (View control : new View[]{choiceDialog.getListView(), choiceDialog.getButton(AlertDialog.BUTTON_NEGATIVE)}) {
            if (control != null) {
                control.setSoundEffectsEnabled(false);
                control.setHapticFeedbackEnabled(false);
            }
        }
    }

    private String date(LocalDate value) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
            .withLocale(getResources().getConfiguration().getLocales().get(0)).format(value);
    }

    private String number(int value) {
        return String.format(getResources().getConfiguration().getLocales().get(0), "%02d", value);
    }

    private boolean hasChoice() {
        return day >= 0 && day <= 1 && hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59;
    }

    private void refreshChoice() {
        pickDay.setText(day < 0 || day > 1 ? getText(R.string.departure_day)
            : getString(R.string.departure_day_selected, date(baseDate.plusDays(day))));
        pickHour.setText(hour < 0 ? getText(R.string.departure_hour)
            : getString(R.string.departure_hour_selected, number(hour)));
        pickMinute.setText(minute < 0 ? getText(R.string.departure_minute)
            : getString(R.string.departure_minute_selected, number(minute)));
        error.setVisibility(View.GONE);
        save.setEnabled(hasChoice());
    }

    private void savePlan() {
        if (!canEdit() || !hasChoice()) return;
        var value = PlannedDeparture.resolve(baseDate.plusDays(day), hour, minute, zone);
        if (value == null || value.pastAt(now())) {
            error.setText(value == null ? R.string.departure_clock_unknown : R.string.departure_past_error);
            error.setVisibility(View.VISIBLE);
            return;
        }
        if (!canEdit()) return;
        departures.edit().putString(PlannedDeparture.VALUE, value.encode()).apply();
        finish();
    }

    private void clearPlan() {
        if (!canEdit()) return;
        departures.edit().remove(PlannedDeparture.VALUE).apply();
        finish();
    }

    private TextView label(LinearLayout content, CharSequence text, int sp) {
        var label = new TextView(this);
        label.setText(text);
        label.setTextColor(0xffeff8ff);
        label.setTextSize(sp);
        content.addView(label, row());
        return label;
    }

    private Button button(LinearLayout content, int resId, Runnable action) {
        var button = new Button(this);
        button.setAllCaps(false);
        button.setText(resId);
        button.setMinHeight(dp(48));
        button.setSoundEffectsEnabled(false);
        button.setHapticFeedbackEnabled(false);
        button.setOnClickListener(v -> action.run());
        content.addView(button, row());
        return button;
    }

    private LinearLayout.LayoutParams row() {
        var row = new LinearLayout.LayoutParams(-1, -2);
        row.topMargin = dp(6);
        return row;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
