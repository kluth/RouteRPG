package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ReminderAvailabilityTest {
    @Test public void appBlockTakesPrecedenceOverChannelBlock() {
        assertEquals(ReminderAvailability.APP_BLOCKED, ReminderAvailability.resolve(false, false));
        assertEquals(ReminderAvailability.APP_BLOCKED, ReminderAvailability.resolve(false, true));
        assertEquals(ReminderAvailability.CHANNEL_BLOCKED, ReminderAvailability.resolve(true, false));
        assertEquals(ReminderAvailability.AVAILABLE, ReminderAvailability.resolve(true, true));
    }

    @Test public void onlyIdleAndBreakCanOpenSystemSettings() {
        assertTrue(ReminderAvailability.canOpenSettings(0, false));
        assertTrue(ReminderAvailability.canOpenSettings(120, true));
        assertFalse(ReminderAvailability.canOpenSettings(80, false)); // Expired travel
        assertFalse(ReminderAvailability.canOpenSettings(120, false)); // Active travel
    }

    @Test public void rearmRequiresExplicitAppSettingsReturnAndFutureLocalReminder() {
        var ok = ReminderAvailability.AVAILABLE;
        assertTrue(ReminderAvailability.shouldRearmAfterAppSettings(true, true, ok, 120, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(false, true, ok, 120, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(true, false, ok, 120, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(true, true, ok, 100, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(true, true, ok, 90, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(true, true, ReminderAvailability.CHANNEL_BLOCKED, 120, 100));
        assertFalse(ReminderAvailability.shouldRearmAfterAppSettings(true, true, ReminderAvailability.APP_BLOCKED, 120, 100));
    }
}
