package app.kiloquest.wear;
import static org.junit.Assert.*;
import org.junit.Test;

public class PulseAccessTest {
    @Test public void gatesEverySessionInputBeforePermissionOrMeasurement() {
        for (int mask = 0; mask < 8; mask++) {
            boolean resumed = (mask & 1) != 0, idle = (mask & 2) != 0, enabled = (mask & 4) != 0;
            assertEquals(mask == 7, PulseAccess.allowed(resumed, idle, enabled));
            assertEquals(mask == 7 ? PulseAccess.Request.ASK_PERMISSION : PulseAccess.Request.BLOCKED,
                PulseAccess.request(resumed, idle, enabled, false));
            assertEquals(mask == 7 ? PulseAccess.Request.START : PulseAccess.Request.BLOCKED,
                PulseAccess.request(resumed, idle, enabled, true));
        }
    }

    @Test public void sampleRequiresLiveListenerAndFreshPermissionInAdditionToEveryAccessGate() {
        for (int mask = 0; mask < 32; mask++) {
            assertEquals(mask == 31, PulseAccess.acceptSample((mask & 1) != 0, (mask & 2) != 0,
                (mask & 4) != 0, (mask & 8) != 0, (mask & 16) != 0));
        }
    }
}
