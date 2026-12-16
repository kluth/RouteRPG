package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class PauseVisualPhasesTest {
    @Test public void choicesAndTransitionAreExplicitAndDoNotChangePauseEnd() {
        var model = new PauseVisualPhases();
        var active = model.bind(true, 1000, 9000);
        model.next(active);
        assertEquals(PauseVisualPhases.Step.CLOSED, model.view().step());
        model.open(active);
        assertEquals(PauseVisualPhases.Step.CHOOSE, model.view().step());
        model.choose(active, PauseVisualPhases.Choice.WATER);
        assertEquals(new PauseVisualPhases.View(PauseVisualPhases.Step.REST, PauseVisualPhases.Choice.WATER), model.view());
        for (int i = 0; i < 10; i++) model.bind(true, active.start(), active.end());
        assertEquals(PauseVisualPhases.Step.REST, model.view().step());
        model.next(active);
        assertEquals(new PauseVisualPhases.View(PauseVisualPhases.Step.NEXT, PauseVisualPhases.Choice.WATER), model.view());
        assertEquals(7, PausePlan.secondsRemaining(active.end(), 2000));
    }

    @Test public void sameWitnessedPauseKeepsChoiceAfterExtensionButOldActionIsRejected() {
        var model = new PauseVisualPhases();
        var active = model.bind(true, 1000, 9000);
        model.open(active);
        model.choose(active, PauseVisualPhases.Choice.SNACK);
        var extended = model.bind(true, active.start(), 10000);
        model.next(active);
        assertEquals(PauseVisualPhases.Step.REST, model.view().step());
        model.next(extended);
        assertEquals(new PauseVisualPhases.View(PauseVisualPhases.Step.NEXT, PauseVisualPhases.Choice.SNACK), model.view());
        model.bind(true, 2000, 20000);
        assertEquals(new PauseVisualPhases.View(PauseVisualPhases.Step.CLOSED, null), model.view());
    }

    @Test public void missingWitnessOrBackgroundNeverRestoreAPlan() {
        var model = new PauseVisualPhases();
        var witness = new LastPauseClosure();
        assertNull(model.bind(witness.activelyObserved(true, 1000, 9000, 1000, 1000), 1000, 9000));
        witness.started(true, 1000, 1000, 9000);
        var active = model.bind(witness.activelyObserved(true, 1000, 9000, 2000, 2000), 1000, 9000);
        model.open(active);
        model.choose(active, PauseVisualPhases.Choice.WATER);
        assertNull(model.bind(false, 1000, 9000));
        model.next(active);
        model.bind(true, 1000, 9000);
        assertEquals(new PauseVisualPhases.View(PauseVisualPhases.Step.CLOSED, null), model.view());
        assertNull(model.bind(witness.activelyObserved(true, 1000, 9000, 9000, 9000), 1000, 9000));
    }
}
