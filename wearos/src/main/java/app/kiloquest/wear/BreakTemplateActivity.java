package app.kiloquest.wear;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Local template editor; never starts a pause and never writes to the planner session. */
public final class BreakTemplateActivity extends Activity {
    private SharedPreferences timer, templates;
    private ScrollView scroll;
    private LinearLayout content;
    private EditText nameInput;
    private Object editingOriginal;
    private TextView error;
    private int editing = -1, minutes = -1;
    private boolean foreground;
    private final SharedPreferences.OnSharedPreferenceChangeListener timerListener = (p, key) -> {
        if (!DeparturePlanActivity.idleTimer(p.getAll())) finish();
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        timer = getSharedPreferences(PauseReminder.STORE, MODE_PRIVATE);
        if (!DeparturePlanActivity.idleTimer(timer.getAll())) { finish(); return; }
        templates = getSharedPreferences(BreakTemplate.STORE, MODE_PRIVATE);
        boolean round = getResources().getConfiguration().isScreenRound();
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFocusableInTouchMode(true);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(!round);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(round ? 26 : 16), dp(round ? 25 : 16), dp(round ? 26 : 16), dp(round ? 32 : 16));
        scroll.addView(content);
        setContentView(scroll);
        int slot = saved == null ? -1 : saved.getInt("editing", -1);
        if (BreakTemplate.validSlot(slot)) {
            showEditor(slot, saved.getString("draft_name",""), saved.getInt("minutes",-1),
                saved.getBoolean("original_valid",true) ? saved.getString("original_raw") : Boolean.FALSE);
        }
        else showSlots();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!DeparturePlanActivity.idleTimer(timer.getAll())) { finish(); return; }
        foreground = !isFinishing();
        if (foreground) timer.registerOnSharedPreferenceChangeListener(timerListener);
    }

    @Override protected void onPause() {
        foreground = false;
        timer.unregisterOnSharedPreferenceChangeListener(timerListener);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("editing", editing);
        if (BreakTemplate.validSlot(editing) && nameInput != null) {
            outState.putString("draft_name", nameInput.getText().toString());
            outState.putInt("minutes", minutes);
            outState.putBoolean("original_valid", editingOriginal == null || editingOriginal instanceof String);
            if (editingOriginal instanceof String value) outState.putString("original_raw",value);
        }
    }

    private boolean allowed() {
        if (!foreground || isFinishing()) return false;
        if (DeparturePlanActivity.idleTimer(timer.getAll())) return true;
        finish();
        return false;
    }

    private void beginScreen(int title) {
        content.removeAllViews();
        var heading = label(getText(title),18);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        label(getText(R.string.template_stopped_copy),13);
        scroll.requestFocus();
        scroll.scrollTo(0,0);
    }

    private void showSlots() {
        editing = -1;
        nameInput = null;
        beginScreen(R.string.template_title);
        for (int i = 0; i < BreakTemplate.SLOT_COUNT; i++) {
            int slot = i;
            Object raw = templates.getAll().get(BreakTemplate.key(slot));
            BreakTemplate value = BreakTemplate.decode(raw);
            label(value == null ? getString(R.string.template_empty, slot + 1)
                : getString(R.string.template_slot_value, slot + 1, value.name(), value.minutes()), 13);
            if (value != null) {
                button(getString(R.string.template_select, slot + 1), () -> select(slot, raw));
            }
            button(getString(R.string.template_edit_slot, slot + 1), () -> {
                if (!allowed()) return;
                Object prior = templates.getAll().get(BreakTemplate.key(slot));
                BreakTemplate current = BreakTemplate.decode(prior);
                showEditor(slot, current == null ? "" : current.name(), current == null ? -1 : current.minutes(), prior);
            });
            if (raw != null) {
                button(getString(R.string.template_delete_slot, slot + 1), () -> {
                    if (!allowed() || !raw.equals(templates.getAll().get(BreakTemplate.key(slot)))) return;
                    templates.edit().remove(BreakTemplate.key(slot)).apply();
                    showSlots();
                });
            }
        }
        button(getText(R.string.template_close), this::finish);
    }

    private void select(int slot, Object expected) {
        if (!allowed() || !(expected instanceof String encoded)
                || !encoded.equals(templates.getAll().get(BreakTemplate.key(slot)))
                || BreakTemplate.decode(encoded) == null) return;
        setResult(RESULT_OK, new Intent().putExtra(BreakTemplate.EXTRA_SLOT, slot)
            .putExtra(BreakTemplate.EXTRA_VALUE, encoded));
        finish();
    }

    private void showEditor(int slot,String draftName,int selected,Object original) {
        editing = slot;
        editingOriginal = original;
        minutes = selected;
        beginScreen(R.string.template_edit_title);
        nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        nameInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)});
        nameInput.setHint(R.string.template_name);
        nameInput.setText(draftName);
        nameInput.setContentDescription(getText(R.string.template_name));
        nameInput.setHapticFeedbackEnabled(false);
        nameInput.setSoundEffectsEnabled(false);
        nameInput.setMinHeight(dp(48));
        content.addView(nameInput,row());
        label(getText(R.string.template_minutes_title),13);
        var selectedLabel = label(selectedDuration(),13);
        selectedLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        for (int duration : PausePlan.options(true)) {
            button(getString(R.string.template_minutes_choice,duration), () -> {
                if (!allowed() || editing != slot) return;
                minutes = duration;
                selectedLabel.setText(selectedDuration());
                error.setVisibility(View.GONE);
            });
        }
        error = label("",13);
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(getText(R.string.template_save), () -> {
            if (!allowed() || editing != slot) return;
            var value = BreakTemplate.checked(nameInput.getText().toString(), minutes);
            if (value == null) {
                error.setText(R.string.template_invalid);
                error.setVisibility(View.VISIBLE);
                return;
            }
            if (!allowed()) return;
            if (editingOriginal != null && !(editingOriginal instanceof String)
                    || !java.util.Objects.equals(editingOriginal, templates.getAll().get(BreakTemplate.key(slot)))) {
                error.setText(R.string.template_conflict);
                error.setVisibility(View.VISIBLE);
                return;
            }
            templates.edit().putString(BreakTemplate.key(slot),value.encode()).apply();
            showSlots();
        });
        button(getText(R.string.template_cancel_edit), () -> { if (allowed()) showSlots(); });
        scroll.requestFocus();
    }

    private CharSequence selectedDuration() {
        return minutes <= 0 ? getText(R.string.template_minutes_none)
            : getString(R.string.template_minutes_selected,minutes);
    }

    private TextView label(CharSequence text,int size) {
        var label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(0xffeff8ff);
        content.addView(label,row());
        return label;
    }

    private void button(CharSequence text,Runnable callback) {
        var b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setMinHeight(dp(48));
        b.setSoundEffectsEnabled(false);
        b.setHapticFeedbackEnabled(false);
        b.setOnClickListener(v -> callback.run());
        content.addView(b,row());
    }

    private LinearLayout.LayoutParams row() {
        var p = new LinearLayout.LayoutParams(-1,-2);
        p.topMargin = dp(6);
        return p;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
