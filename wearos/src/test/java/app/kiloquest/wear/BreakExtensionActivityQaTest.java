package app.kiloquest.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "round-w192dp-h192dp")
@LooperMode(LooperMode.Mode.PAUSED)
public final class BreakExtensionActivityQaTest {
    private static final long MINUTE = 60_000L;
    private SharedPreferences prefs;
    private ActivityController<WearActivity> controller;

    @Before public void clearState() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences(PauseReminder.STORE, Context.MODE_PRIVATE);
        assertTrue(prefs.edit().clear().commit());
    }

    @After public void closeActivity() {
        if (controller != null) controller.pause().stop().destroy();
        if (prefs != null) prefs.edit().clear().commit();
    }

    @Test public void activePauseWithFutureStartCannotExtend() {
        long now = System.currentTimeMillis();
        long end = now + 10 * MINUTE;
        Button extend = launch(now + 2 * MINUTE, end);
        assertEquals(View.GONE, extend.getVisibility());
        // Invoke the registered listener directly to verify the separate commit guard.
        assertTrue(extend.performClick());
        assertEquals(end, prefs.getLong(PauseReminder.END, 0));
    }

    @Test public void activePauseWithValidStartExtendsByFiveMinutesOnce() {
        long now = System.currentTimeMillis();
        long end = now + 10 * MINUTE;
        Button extend = launch(now - MINUTE, end);
        assertEquals(View.VISIBLE, extend.getVisibility());
        assertTrue(extend.performClick());
        assertEquals(end + 5 * MINUTE, prefs.getLong(PauseReminder.END, 0));
    }

    @Test public void pauseAlreadyAtMaximumCannotExtend() {
        long now = System.currentTimeMillis();
        long start = now - 2 * MINUTE;
        long end = start + 30 * MINUTE;
        Button extend = launch(start, end);
        assertEquals(View.GONE, extend.getVisibility());
        assertTrue(extend.performClick());
        assertEquals(end, prefs.getLong(PauseReminder.END, 0));
    }

    private Button launch(long start, long end) {
        assertTrue(prefs.edit().putLong(WearActivity.STARTED_AT, start)
            .putLong(PauseReminder.END, end).putBoolean(PauseReminder.BREAK, true)
            .putBoolean(PauseReminder.ALERTS, false).commit());
        controller = Robolectric.buildActivity(WearActivity.class).setup();
        WearActivity activity = controller.get();
        Button button = byLabel(activity.getWindow().getDecorView(), activity.getString(R.string.extend_break));
        assertNotNull(button);
        return button;
    }

    private static Button byLabel(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = byLabel(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
