package app.kiloquest.wear;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Fixed, locally displayed examples. Deliberately independent of the real planner. */
public final class PlannerDemoActivity extends Activity {
    private static final String STEP = "demo_step";
    private static final int TEXT = 0xffeff8ff;
    private static final int ACCENT = 0xff76ead3;
    private enum Step { INTRO, TRAVEL, BREAK, END }

    private Step step = Step.INTRO;
    private TextView example;
    private Button advance;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) {
            var steps = Step.values();
            int index = saved.getInt(STEP, 0);
            if (index >= 0 && index < steps.length) step = steps[index];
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

        var heading = label(content, R.string.demo_title, 18, 0);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(ACCENT);
        heading.setAccessibilityHeading(true);
        label(content, R.string.demo_disclaimer, 13, 6);
        example = label(content, R.string.demo_intro, 16, 10);
        example.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        advance = action(content, R.string.demo_start, this::advanceDemo);
        action(content, R.string.demo_close, this::finish);
        showExample();
    }

    private void advanceDemo() {
        if (isFinishing()) return;
        step = switch (step) {
            case INTRO, END -> Step.TRAVEL;
            case TRAVEL -> Step.BREAK;
            case BREAK -> Step.END;
        };
        showExample();
    }

    private void showExample() {
        example.setText(switch (step) {
            case INTRO -> R.string.demo_intro;
            case TRAVEL -> R.string.demo_travel;
            case BREAK -> R.string.demo_break;
            case END -> R.string.demo_end;
        });
        advance.setText(switch (step) {
            case INTRO -> R.string.demo_start;
            case TRAVEL -> R.string.demo_switch;
            case BREAK -> R.string.demo_finish;
            case END -> R.string.demo_replay;
        });
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STEP, step.ordinal());
    }

    private TextView label(LinearLayout parent, int textId, int sizeSp, int margin) {
        var label = new TextView(this);
        label.setText(textId);
        label.setTextSize(sizeSp);
        label.setTextColor(TEXT);
        label.setGravity(Gravity.START);
        parent.addView(label, row(margin));
        return label;
    }

    private Button action(LinearLayout parent, int textId, Runnable callback) {
        var button = new Button(this);
        button.setAllCaps(false);
        button.setText(textId);
        button.setTextSize(15);
        button.setTextColor(TEXT);
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setSoundEffectsEnabled(false);
        button.setHapticFeedbackEnabled(false);
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        var surface = new GradientDrawable();
        surface.setColor(0xff192a36);
        surface.setCornerRadius(dp(24));
        surface.setStroke(dp(1), 0xff718b9c);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4076ead3), surface, null));
        button.setOnClickListener(v -> callback.run());
        parent.addView(button, row(8));
        return button;
    }

    private LinearLayout.LayoutParams row(int margin) {
        var row = new LinearLayout.LayoutParams(-1, -2);
        row.topMargin = dp(margin);
        return row;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
