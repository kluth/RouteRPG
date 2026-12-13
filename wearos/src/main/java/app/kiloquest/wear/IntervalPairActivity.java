package app.kiloquest.wear;

import android.app.Activity;
import android.app.AlertDialog;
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

/** An explicit preview of two future intervals. It cannot change a current timer. */
public final class IntervalPairActivity extends Activity {
    private SharedPreferences prefs;
    private IntervalPair.Snapshot baseline;
    private boolean foreground;
    private int travel, rest;
    private Button travelButton, restButton;
    private TextView preview, error;
    private AlertDialog choiceDialog;
    private final SharedPreferences.OnSharedPreferenceChangeListener timerListener = (p, key) -> {
        if (!DeparturePlanActivity.idleTimer(p.getAll())) finish();
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        var values = prefs.getAll();
        if (!DeparturePlanActivity.idleTimer(values)) { finish(); return; }
        baseline = saved == null ? IntervalPair.snapshot(values) : new IntervalPair.Snapshot(
            saved.containsKey("original_travel") ? saved.getInt("original_travel") : null,
            saved.containsKey("original_break") ? saved.getInt("original_break") : null,
            saved.getString("revision"));
        if (baseline == null) { finish(); return; }
        travel = saved == null ? baseline.travel() : PausePlan.validMinutes(saved.getInt("travel"), false);
        rest = saved == null ? baseline.rest() : PausePlan.validMinutes(saved.getInt("break"), true);
        prefs.registerOnSharedPreferenceChangeListener(timerListener);

        var scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setFillViewport(true);
        var content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        boolean round = getResources().getConfiguration().isScreenRound();
        content.setPadding(dp(round ? 26 : 16), dp(round ? 25 : 16), dp(round ? 26 : 16), dp(round ? 32 : 16));
        scroll.addView(content);
        setContentView(scroll);
        var heading = label(content, 18);
        heading.setText(R.string.interval_pair_title);
        heading.setAccessibilityHeading(true);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label(content, 13).setText(R.string.interval_pair_safety);
        travelButton = button(content, 0, () -> choose(false));
        restButton = button(content, 0, () -> choose(true));
        preview = label(content, 13);
        preview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error = label(content, 13);
        error.setText(R.string.interval_pair_stale);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(content, R.string.interval_pair_apply, this::applyPair);
        button(content, R.string.interval_pair_cancel, this::finish);
        showPreview();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!DeparturePlanActivity.idleTimer(prefs.getAll())) { finish(); return; }
        foreground = !isFinishing();
    }

    @Override protected void onPause() {
        foreground = false;
        if (choiceDialog != null) { choiceDialog.dismiss(); choiceDialog = null; }
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(timerListener);
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (baseline == null) return;
        if (baseline.travelRaw() != null) out.putInt("original_travel", baseline.travelRaw());
        if (baseline.breakRaw() != null) out.putInt("original_break", baseline.breakRaw());
        out.putString("revision",baseline.revision());
        out.putInt("travel", travel);
        out.putInt("break", rest);
    }

    private boolean allowed() {
        if (!foreground || isFinishing()) return false;
        if (DeparturePlanActivity.idleTimer(prefs.getAll())) return true;
        finish();
        return false;
    }

    private void showPreview() {
        travelButton.setText(getString(R.string.travel_length, travel));
        restButton.setText(getString(R.string.break_length, rest));
        preview.setText(getString(R.string.interval_pair_summary, travel, rest));
    }

    private void choose(boolean breaks) {
        if (!allowed()) return;
        int[] values = PausePlan.options(breaks);
        CharSequence[] labels = new CharSequence[values.length];
        int selected = -1;
        for (int i = 0; i < values.length; i++) {
            labels[i] = getString(R.string.duration_preset_value, values[i]);
            if (values[i] == (breaks ? rest : travel)) selected = i;
        }
        choiceDialog = new AlertDialog.Builder(this).setTitle(breaks ? restButton.getText() : travelButton.getText())
            .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                dialog.dismiss();
                if (!allowed()) return;
                if (breaks) rest = values[which]; else travel = values[which];
                showPreview();
            })
            .setNegativeButton(R.string.interval_pair_cancel, null).show();
    }

    private void applyPair() {
        if (!allowed()) return;
        if (!IntervalPair.apply(prefs, baseline, travel, rest)) { error.setVisibility(View.VISIBLE); return; }
        foreground = false;
        finish();
    }

    private TextView label(LinearLayout content, int size) {
        var label = new TextView(this);
        label.setTextSize(size);
        label.setTextColor(0xffeff8ff);
        content.addView(label, row());
        return label;
    }

    private Button button(LinearLayout content, int text, Runnable click) {
        var button = new Button(this);
        button.setAllCaps(false);
        if (text != 0) button.setText(text);
        button.setMinHeight(dp(48));
        button.setHapticFeedbackEnabled(false);
        button.setSoundEffectsEnabled(false);
        button.setOnClickListener(v -> click.run());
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
