package app.kiloquest.wear;

import org.junit.Test;

/** Runs the pure-Java local behavior checks under the standard Wear Gradle test task. */
public class LocalFeatureModelsTest {
    @Test public void pauseWheelDraftNeverStartsTimer() {
        PauseWheelDraftTest.main(new String[0]);
    }

    @Test public void lookOutsideFailsClosedOnStaleContext() {
        LookOutsideSessionTest.main(new String[0]);
    }
}
