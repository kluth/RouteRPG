package app.kiloquest.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class LookOutsideSessionRotationTest {
    @Test public void allStartOffsetsFollowTheBundledOrderAndStopAfterThreeCards() {
        var parked = new LookOutsideSession.Observation(
                LookOutsideSession.Role.PARKED, LookOutsideSession.Evidence.LOCAL, 17);
        var expected = List.of(
                List.of("day_clouds", "bridge", "cow"),
                List.of("bridge", "cow", "ship"),
                List.of("cow", "ship", "day_clouds"),
                List.of("ship", "day_clouds", "bridge"));

        for (int variation = -1; variation < expected.size(); variation++) {
            var session = LookOutsideSession.open(parked, variation).orElseThrow();
            var shown = new ArrayList<String>();
            for (int i = 0; i < 3; i++) {
                var card = session.next(parked).orElseThrow();
                shown.add(card.task().catalogId());
                assertTrue(session.respond(card, LookOutsideSession.Choice.SKIP, parked).isPresent());
            }
            assertEquals("variation " + variation,
                    variation < 0 ? expected.get(3) : expected.get(variation), shown);
            assertTrue("no fourth task for variation " + variation, session.next(parked).isEmpty());
        }
    }
}
