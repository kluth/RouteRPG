package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class PauseStopConfirmationTest {
    private static final PauseStopConfirmation.Timer PAUSE = new PauseStopConfirmation.Timer(true, 1_000, 10_000);

    @Test public void activePauseIsProtectedAndConfirmationIsOneShot() {
        var model = new PauseStopConfirmation();
        assertEquals(PauseStopConfirmation.Request.CONFIRM, model.request(true, PAUSE, 2_000, 2_000));
        assertEquals(PauseStopConfirmation.Request.IGNORED, model.request(true, PAUSE, 2_100, 2_100));
        assertTrue(model.visible(true, PAUSE, 2_100, 2_100));
        assertTrue(model.confirm(true, PAUSE, 3_000, 3_000));
        assertFalse(model.confirm(true, PAUSE, 3_001, 3_001));
    }

    @Test public void normalDriveOrEndedTimerKeepDirectCleanupButNoBackgroundOrEmptyStop() {
        var model = new PauseStopConfirmation();
        var drive = new PauseStopConfirmation.Timer(false, 1_000, 10_000);
        assertEquals(PauseStopConfirmation.Request.DIRECT, model.request(true, drive, 2_000, 2_000));
        assertEquals(PauseStopConfirmation.Request.DIRECT, model.request(true, PAUSE, 10_000, 10_000));
        assertEquals(PauseStopConfirmation.Request.IGNORED, model.request(false, PAUSE, 2_000, 2_000));
        assertEquals(PauseStopConfirmation.Request.IGNORED, model.request(true, new PauseStopConfirmation.Timer(false, 0, 0), 2_000, 2_000));
        assertFalse(model.confirm(true, PAUSE, 2_000, 2_000));
    }

    @Test public void expiryExtensionReplacementAndClockCorrectionInvalidateWithoutStoppingAnything() {
        verifyInvalid(PAUSE, 10_000, 10_000);
        verifyInvalid(new PauseStopConfirmation.Timer(true, 1_000, 11_000), 3_000, 3_000);
        verifyInvalid(new PauseStopConfirmation.Timer(true, 1_001, 10_000), 3_000, 3_000);
        verifyInvalid(new PauseStopConfirmation.Timer(false, 1_000, 10_000), 3_000, 3_000);
        verifyInvalid(PAUSE, 4_001, 2_000);
        verifyInvalid(PAUSE, 1_999, 2_001);
        assertEquals(7, PausePlan.secondsRemaining(PAUSE.end(), 3_000));
    }

    @Test public void cancelAndForegroundLossClearPendingWithoutAStop() {
        var model = new PauseStopConfirmation();
        model.request(true, PAUSE, 2_000, 2_000);
        model.cancel();
        assertFalse(model.confirm(true, PAUSE, 3_000, 3_000));
        model.request(true, PAUSE, 3_000, 3_000);
        assertFalse(model.visible(false, PAUSE, 4_000, 4_000));
        assertFalse(model.confirm(true, PAUSE, 5_000, 5_000));
    }

    private static void verifyInvalid(PauseStopConfirmation.Timer current, long wall, long elapsed) {
        var model = new PauseStopConfirmation();
        model.request(true, PAUSE, 2_000, 2_000);
        assertFalse(model.confirm(true, current, wall, elapsed));
        assertFalse(model.visible(true, PAUSE, 3_000, 3_000));
    }
}
