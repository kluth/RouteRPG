package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class PracticePauseTest {
    @Test public void explicitThreeStepsUseOnlyFixedExampleMinutes() {
        var model = new PracticePause();
        assertEquals(PracticePause.Step.CLOSED, model.render(true).step());
        model.advance(true, PracticePause.Step.CLOSED);
        assertEquals(PracticePause.Step.READY, model.render(true).step());
        model.advance(true, PracticePause.Step.READY);
        assertEquals(new PracticePause.Preview(PracticePause.Step.DRIVE, 25), model.render(true));
        model.advance(true, PracticePause.Step.DRIVE);
        assertEquals(new PracticePause.Preview(PracticePause.Step.BREAK, 8), model.render(true));
        model.advance(true, PracticePause.Step.BREAK);
        assertEquals(new PracticePause.Preview(PracticePause.Step.DONE, 0), model.render(true));
        model.advance(true, PracticePause.Step.DONE);
        assertEquals(PracticePause.Step.READY, model.render(true).step());
    }

    @Test public void actualTimerStartAndExpirySnapshotsStayUntouchedAndHideExample() {
        var model = new PracticePause();
        var idle = java.util.Map.of("end", 0L);
        var running = java.util.Map.of("end", 9000L, "start", 1000L, "break", true);
        model.advance(PracticePause.idleTimerSnapshot(idle, "end", "break", "start"), PracticePause.Step.CLOSED);
        model.advance(true, PracticePause.Step.READY);
        assertEquals(PracticePause.Step.DRIVE, model.render(true).step());
        boolean allowed = PracticePause.idleTimerSnapshot(running, "end", "break", "start");
        assertFalse(allowed);
        model.advance(allowed, PracticePause.Step.DRIVE);
        assertEquals(PracticePause.Step.CLOSED, model.render(allowed).step());
        assertEquals(1, PausePlan.secondsRemaining((Long) running.get("end"), 8000));
        assertEquals(0, PausePlan.secondsRemaining((Long) running.get("end"), 9000));
        assertEquals(java.util.Map.of("end", 9000L, "start", 1000L, "break", true), running);
        assertEquals(PracticePause.Step.CLOSED,
            model.render(PracticePause.idleTimerSnapshot(idle, "end", "break", "start")).step());
    }

    @Test public void staleClickCloseBackgroundOrActualTimerChangeCannotResumeExample() {
        var model = new PracticePause();
        model.advance(true, PracticePause.Step.CLOSED);
        model.advance(true, PracticePause.Step.READY);
        model.advance(true, PracticePause.Step.READY);
        assertEquals(PracticePause.Step.DRIVE, model.render(true).step());
        assertEquals(PracticePause.Step.CLOSED, model.render(false).step());
        model.advance(false, PracticePause.Step.CLOSED);
        model.advance(true, PracticePause.Step.DRIVE);
        assertEquals(PracticePause.Step.CLOSED, model.render(true).step());
        model.advance(true, PracticePause.Step.CLOSED);
        model.close();
        assertEquals(PracticePause.Step.CLOSED, model.render(true).step());
        assertEquals(PracticePause.Step.CLOSED, new PracticePause().render(true).step());
    }
}
