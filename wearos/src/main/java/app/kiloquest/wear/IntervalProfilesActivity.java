package app.kiloquest.wear;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Stationary UI is not inferred: opening requires idle timer ownership, not motion detection. */
public final class IntervalProfilesActivity extends Activity {
    private static final String REVISION = "revision";
    private SharedPreferences timer, profiles;
    private LinearLayout content;
    private TextView error;
    private boolean foreground;
    private long generation;
    private final SharedPreferences.OnSharedPreferenceChangeListener timerListener = (p, key) -> {
        if (!DeparturePlanActivity.idleTimer(p.getAll())) finish();
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        timer = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        profiles = getSharedPreferences(IntervalProfile.STORE, MODE_PRIVATE);
        if (!DeparturePlanActivity.idleTimer(timer.getAll())) { finish(); return; }
        timer.registerOnSharedPreferenceChangeListener(timerListener);
        showList();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = !isFinishing() && DeparturePlanActivity.idleTimer(timer.getAll());
        if (!foreground) finish();
    }

    @Override protected void onPause() {
        foreground = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        foreground = false;
        if (timer != null) timer.unregisterOnSharedPreferenceChangeListener(timerListener);
        super.onDestroy();
    }

    private boolean allowed(long page) {
        if (!foreground || isFinishing() || page != generation) return false;
        if (DeparturePlanActivity.idleTimer(timer.getAll())) return true;
        finish();
        return false;
    }

    private void screen() {
        generation++;
        var scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        boolean round = getResources().getConfiguration().isScreenRound();
        content.setPadding(dp(round ? 26 : 16), dp(round ? 25 : 16), dp(round ? 26 : 16), dp(round ? 32 : 16));
        scroll.addView(content);
        setContentView(scroll);
        var heading = label(getString(R.string.profiles_title), 17);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        error = label("", 13);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private void showList() {
        screen();
        label(getString(R.string.profiles_intro), 13);
        var saved = profiles.getAll();
        int free = -1;
        for (int i = 0; i < IntervalProfile.CAPACITY; i++) {
            var profile = IntervalProfile.decode(saved.get(IntervalProfile.key(i)));
            if (!saved.containsKey(IntervalProfile.key(i))) {
                if (free < 0) free = i;
            } else if (profile != null) {
                int slot = i;
                button(profile.name(), getString(R.string.profiles_open, profile.name(), summary(profile)),
                    () -> showPreview(slot, saved, profile));
                label(summary(profile), 13);
            } else {
                int slot = i;
                button(R.string.profiles_unreadable, () -> confirmRemove(slot, saved, null));
            }
        }
        if (free >= 0) {
            int slot = free;
            button(R.string.profiles_new, () -> {
                var defaults = IntervalPair.snapshot(timer.getAll());
                if (defaults == null) { failure(R.string.interval_pair_stale); return; }
                showName(slot, saved, defaults, null);
            });
        }
        button(R.string.interval_pair_cancel, this::finish);
    }

    private void showPreview(int slot, Map<String, ?> saved, IntervalProfile profile) {
        var baseline = IntervalPair.snapshot(timer.getAll());
        screen();
        label(profile.name(), 15).setAccessibilityHeading(true);
        label(summary(profile), 13);
        button(R.string.interval_pair_apply, () -> {
            if (!unchanged(saved) || !IntervalPair.apply(timer, baseline, profile.travel(), profile.rest())) {
                failure(R.string.interval_pair_stale); return;
            }
            finish();
        });
        button(R.string.profiles_rename, () -> showName(slot, saved, null, profile));
        button(R.string.profiles_remove, () -> confirmRemove(slot, saved, profile));
        button(R.string.interval_pair_cancel, this::showList);
    }

    private void showName(int slot, Map<String, ?> saved, IntervalPair.Snapshot defaults, IntervalProfile previous) {
        int travel = previous == null ? defaults.travel() : previous.travel();
        int rest = previous == null ? defaults.rest() : previous.rest();
        screen();
        label(getString(R.string.interval_pair_summary, travel, rest), 13);
        label(getString(R.string.profiles_name_guidance), 13);
        var name = new EditText(this);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        name.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_DONE);
        name.setFilters(new InputFilter[] { new InputFilter.LengthFilter(20) });
        name.setHint(R.string.profiles_name);
        if (previous != null) name.setText(previous.name());
        content.addView(name, row());
        button(R.string.profiles_save, () -> {
            if (!unchanged(saved) || (defaults != null
                    && !Objects.equals(defaults, IntervalPair.snapshot(timer.getAll())))) {
                failure(R.string.interval_pair_stale); return;
            }
            var value = IntervalProfile.checked(name.getText().toString(), travel, rest);
            if (value == null) { failure(R.string.profiles_bad_name); return; }
            for (int i = 0; i < IntervalProfile.CAPACITY; i++) {
                if (i == slot) continue;
                var other = IntervalProfile.decode(saved.get(IntervalProfile.key(i)));
                if (other != null && value.sameName(other)) { failure(R.string.profiles_duplicate); return; }
            }
            edit().putString(IntervalProfile.key(slot), value.encode()).apply();
            showList();
        });
        button(R.string.interval_pair_cancel, this::showList);
    }

    private void confirmRemove(int slot, Map<String, ?> saved, IntervalProfile value) {
        screen();
        if (value != null) {
            label(value.name(), 15).setAccessibilityHeading(true);
            label(summary(value), 13);
        }
        label(getString(R.string.profiles_remove_question), 13);
        button(R.string.profiles_remove, () -> {
            if (!unchanged(saved)) { failure(R.string.interval_pair_stale); return; }
            edit().remove(IntervalProfile.key(slot)).apply();
            showList();
        });
        button(R.string.interval_pair_cancel, this::showList);
    }

    private String summary(IntervalProfile profile) {
        return getString(R.string.interval_pair_summary, profile.travel(), profile.rest());
    }

    private boolean unchanged(Map<String, ?> saved) { return saved.equals(profiles.getAll()); }

    private SharedPreferences.Editor edit() {
        return profiles.edit().putString(REVISION, UUID.randomUUID().toString());
    }

    private void failure(int message) {
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private TextView label(String text, int size) {
        var label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(0xffeff8ff);
        content.addView(label, row());
        return label;
    }

    private void button(int id, Runnable click) { button(getString(id), null, click); }

    private void button(String text, String spoken, Runnable click) {
        long page = generation;
        var button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        if (spoken != null) button.setContentDescription(spoken);
        button.setMinHeight(dp(48));
        button.setSoundEffectsEnabled(false);
        button.setHapticFeedbackEnabled(false);
        button.setOnClickListener(v -> { if (allowed(page)) click.run(); });
        content.addView(button, row());
    }

    private LinearLayout.LayoutParams row() {
        var row = new LinearLayout.LayoutParams(-1, -2);
        row.topMargin = dp(6);
        return row;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
