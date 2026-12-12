package app.kiloquest.wear;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Offline instructions. This Activity never performs planner or watch-face actions. */
public final class TileSetupHelpActivity extends Activity {
    static final String EXTRA_PLANNER_HELP = "planner_help";
    private static final int TEXT = 0xffeff8ff;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean plannerHelp = getIntent().getBooleanExtra(EXTRA_PLANNER_HELP, false);
        if (plannerHelp) setTitle(R.string.planner_help_title);
        boolean round = getResources().getConfiguration().isScreenRound();
        int horizontal = dp(round ? 26 : 16);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(R.id.tile_setup_scroll);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.BLACK);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(!round);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        content.setPadding(horizontal, dp(round ? 28 : 16), horizontal, dp(round ? 32 : 16));
        scroll.addView(content);
        setContentView(scroll);

        TextView heading = text(content,
            getText(plannerHelp ? R.string.planner_help_title : R.string.tile_setup_help), 18, 0);
        heading.setGravity(Gravity.CENTER);
        heading.setTextColor(0xff76ead3);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        if (plannerHelp) {
            text(content, getText(R.string.planner_help_swipe), 16, 10);
            if (hasRotaryScrollInput()) text(content, getText(R.string.planner_help_rotary), 16, 8);
            text(content, getText(R.string.planner_help_back), 16, 8);
            text(content, getString(R.string.planner_help_stop, getText(R.string.stop_timer)), 16, 8);
        } else {
            text(content, getText(R.string.tile_setup_step_swipe), 16, 10);
            text(content, getText(R.string.tile_setup_step_picker), 16, 8);
            text(content, getString(R.string.tile_setup_step_select, getText(R.string.pause_tile_provider)), 16, 8);
        }

        if (plannerHelp) {
            action(content, R.string.demo_open,
                () -> startActivity(new Intent(this, PlannerDemoActivity.class)));
        }
        action(content, R.string.tile_setup_back, this::finish);
    }

    private void action(LinearLayout content, int textId, Runnable callback) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(textId);
        button.setTextSize(15);
        button.setTextColor(TEXT);
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setSoundEffectsEnabled(false);
        button.setHapticFeedbackEnabled(false);
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xff192a36);
        surface.setCornerRadius(dp(25));
        surface.setStroke(dp(1), 0xff718b9c);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4076ead3), surface, null));
        button.setOnClickListener(v -> {
            if (!isFinishing()) callback.run();
        });
        content.addView(button, row(12));
    }

    private static boolean hasRotaryScrollInput() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device != null && device.supportsSource(InputDevice.SOURCE_ROTARY_ENCODER)) return true;
        }
        return false;
    }

    private TextView text(LinearLayout parent, CharSequence label, int sizeSp, int margin) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(sizeSp);
        view.setTextColor(TEXT);
        view.setGravity(Gravity.START);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        parent.addView(view, row(margin));
        return view;
    }

    private LinearLayout.LayoutParams row(int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(margin);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
