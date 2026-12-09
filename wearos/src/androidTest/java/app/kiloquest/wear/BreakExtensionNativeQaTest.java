package app.kiloquest.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class BreakExtensionNativeQaTest {
    private static final long MINUTE = 60_000L;
    private SharedPreferences prefs;

    @Before public void clearState() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = target.getSharedPreferences(PauseReminder.STORE, Context.MODE_PRIVATE);
        assertTrue(prefs.edit().clear().commit());
    }

    @After public void resetState() {
        if (prefs != null) prefs.edit().clear().commit();
    }

    @Test public void activePauseWithFutureStartCannotExtend() {
        long now = System.currentTimeMillis();
        long start = now + 2 * MINUTE;
        long end = start + 10 * MINUTE;
        seed(start, end);
        try (ActivityScenario<WearActivity> scenario = ActivityScenario.launch(WearActivity.class)) {
            scenario.onActivity(activity -> {
                Button button = button(activity);
                assertEquals("Future start must hide Extend", View.GONE, button.getVisibility());
                // Invoke the existing listener to assert its separate persistence guard.
                assertTrue(button.performClick());
                assertTimer(start, end);
            });
        }
    }

    @Test public void validPauseExtendsExactlyToTheLimitOnlyOnce() {
        long start = System.currentTimeMillis() - MINUTE;
        long end = start + 25 * MINUTE;
        seed(start, end);
        try (ActivityScenario<WearActivity> scenario = ActivityScenario.launch(WearActivity.class)) {
            scenario.onActivity(activity -> {
                Button button = button(activity);
                assertEquals(View.VISIBLE, button.getVisibility());
                assertTrue(button.performClick());
                assertTimer(start, end + 5 * MINUTE);
                assertEquals(View.GONE, button.getVisibility());
                assertTrue(button.performClick());
                assertTimer(start, end + 5 * MINUTE);
            });
        }
    }

    @Test public void pauseJustOverEligibleDurationCannotExtend() {
        long start = System.currentTimeMillis() - MINUTE;
        long end = start + 25 * MINUTE + 1;
        seed(start, end);
        try (ActivityScenario<WearActivity> scenario = ActivityScenario.launch(WearActivity.class)) {
            scenario.onActivity(activity -> {
                Button button = button(activity);
                assertEquals(View.GONE, button.getVisibility());
                assertTrue(button.performClick());
                assertTimer(start, end);
            });
        }
    }

    private void seed(long start, long end) {
        assertTrue(prefs.edit().putLong(WearActivity.STARTED_AT, start)
            .putLong(PauseReminder.END, end).putBoolean(PauseReminder.BREAK, true)
            .putBoolean(PauseReminder.ALERTS, false).commit());
    }

    private void assertTimer(long start, long end) {
        assertEquals(start, prefs.getLong(WearActivity.STARTED_AT, 0));
        assertEquals(end, prefs.getLong(PauseReminder.END, 0));
        assertTrue(prefs.getBoolean(PauseReminder.BREAK, false));
    }

    private static Button button(WearActivity activity) {
        Button result = byLabel(activity.getWindow().getDecorView(), activity.getString(R.string.extend_break));
        assertNotNull("Extend button is not attached", result);
        return result;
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
