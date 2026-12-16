package app.kiloquest.wear;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class LanguageFocusReturnTest {
    @Test public void cancellationWaitsForWindowThenPrefersOriginOnce() {
        var focus = new LanguageFocusReturn();
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, false, true, true, true, true));
        assertEquals(LanguageFocusReturn.Target.LANGUAGE, focus.take(true, true, true, true, true, true));
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, true, true, true));
    }
    @Test public void choosesOnlyVisiblePassiveFallback() {
        var focus = new LanguageFocusReturn();
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.REMINDER_STATUS, focus.take(true, true, true, false, true, true));
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.PULSE_HEADING, focus.take(true, true, true, false, false, true));
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, false, false, false));
    }
    @Test public void noSelectionOrViewportMutationOnSelectedBackgroundOrWithoutExploration() {
        var focus = new LanguageFocusReturn();
        focus.dismissed(true, true);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, true, true, true));
        focus.dismissed(false, false);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, true, true, true));
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(false, true, true, true, true, true));
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, true, true, true));
        focus.dismissed(true, false);
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, false, true, true, true));
        focus.dismissed(true, false);
        focus.clear();
        assertEquals(LanguageFocusReturn.Target.NONE, focus.take(true, true, true, true, true, true));
    }
}
