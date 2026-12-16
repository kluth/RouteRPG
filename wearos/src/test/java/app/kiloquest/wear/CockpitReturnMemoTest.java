package app.kiloquest.wear;

import java.time.ZoneId;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitReturnMemoTest {
    @Test public void memoNeverDerivesFromDeadlineAndSurvivesItsEdit() {
        var memo = new CockpitReturnMemo();
        var pause = new CockpitTouchProtection.Pause(10, 50);
        var extended = new CockpitTouchProtection.Pause(10, 70);
        var shortened = new CockpitTouchProtection.Pause(10, 40);
        var value = new DepartureMemo.Entry(45, ZoneId.of("UTC"));
        assertNull(memo.read(pause));
        assertTrue(memo.set(pause, pause, value, true));
        assertSame(value, memo.read(extended));
        assertSame(value, memo.read(shortened));
        assertTrue(memo.set(extended, shortened, null, true));
        assertNull(memo.read(shortened));
    }

    @Test public void lockedExpiredAndReplacementInputCannotAttachOldMemo() {
        var memo = new CockpitReturnMemo();
        var pause = new CockpitTouchProtection.Pause(10, 50);
        var replacement = new CockpitTouchProtection.Pause(55, 80);
        var value = new DepartureMemo.Entry(45, ZoneId.of("UTC"));
        assertFalse(memo.set(pause, pause, value, false));
        assertTrue(memo.set(pause, pause, value, true));
        assertFalse(memo.set(pause, replacement, value, true));
        assertNull(memo.read(replacement));
        assertFalse(memo.set(pause, null, value, true));
        assertNull(memo.read(pause));
    }
}
