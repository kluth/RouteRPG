package app.kiloquest.wear;

import static org.junit.Assert.*;
import static app.kiloquest.wear.FamilyPitstop.Check.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public final class FamilyPitstopTest {
    @Test public void explicitStopAndIndependentReversibleChecks() {
        var fresh = FamilyPitstop.fresh();
        assertSame(fresh, fresh.setChecked(0, WATER, true));
        var stop = fresh.begin(0);
        assertTrue(stop.isActive());
        assertSame(stop, stop.begin(stop.revision()));
        var toilet = stop.setChecked(stop.revision(), TOILET, true);
        var water = toilet.setChecked(toilet.revision(), WATER, true);
        var all = water.setChecked(water.revision(), EVERYONE_BACK, true);
        assertTrue(all.isChecked(TOILET));
        assertTrue(all.isChecked(WATER));
        assertTrue(all.isChecked(EVERYONE_BACK));
        assertSame(all, all.setChecked(all.revision(), EVERYONE_BACK, true));
        var undone = all.setChecked(all.revision(), WATER, false);
        assertTrue(undone.isActive());
        assertFalse(undone.isChecked(WATER));
        assertTrue(undone.isChecked(TOILET));
        assertTrue(undone.isChecked(EVERYONE_BACK));
    }

    @Test public void restoreContinuesSameStopAndRejectsLateCallback() {
        var stop = FamilyPitstop.fresh().begin(0);
        var checked = stop.setChecked(stop.revision(), TOILET, true);
        var restored = FamilyPitstop.restore(checked.encode()).orElseThrow();
        assertEquals(checked.encode(), restored.encode());
        assertTrue(restored.isChecked(TOILET));
        assertSame(restored, restored.setChecked(stop.revision(), WATER, true));
        assertSame(restored, restored.end(stop.revision()));
        var unchecked = restored.setChecked(restored.revision(), TOILET, false);
        assertFalse(unchecked.isChecked(TOILET));
        assertSame(unchecked, unchecked.setChecked(stop.revision(), TOILET, true));
    }

    @Test public void endedStopLeavesNoChecksAndCannotChangeTheNextStop() {
        var first = FamilyPitstop.fresh().begin(0);
        var checked = first.setChecked(first.revision(), EVERYONE_BACK, true);
        var ended = checked.end(checked.revision());
        var restored = FamilyPitstop.restore(ended.encode()).orElseThrow();
        assertFalse(restored.isActive());
        assertFalse(restored.isChecked(EVERYONE_BACK));
        assertSame(restored, restored.begin(first.revision()));
        var next = restored.begin(restored.revision());
        assertTrue(next.isActive());
        assertFalse(next.isChecked(EVERYONE_BACK));
        assertSame(next, next.setChecked(checked.revision(), TOILET, true));
        assertSame(next, next.end(checked.revision()));
    }

    @Test public void activeStopCannotWrapRevisionAfterFinalEditAndRestore() {
        var before = FamilyPitstop.restore("1:" + (Long.MAX_VALUE - 1) + ":1:4").orElseThrow();
        assertTrue(before.isActive());
        assertTrue(before.isChecked(EVERYONE_BACK));

        var finalEdit = before.setChecked(before.revision(), EVERYONE_BACK, false);
        assertEquals(Long.MAX_VALUE, finalEdit.revision());
        assertEquals("1:" + Long.MAX_VALUE + ":1:0", finalEdit.encode());

        var restored = FamilyPitstop.restore(finalEdit.encode()).orElseThrow();
        assertTrue(restored.isActive());
        assertFalse(restored.isChecked(EVERYONE_BACK));
        assertSame(restored, restored.setChecked(Long.MAX_VALUE, TOILET, true));
        assertSame(restored, restored.end(Long.MAX_VALUE));
    }

    @Test public void restoreAcceptsExactlyReachableSmallCanonicalStates() {
        var fresh = FamilyPitstop.fresh();
        Map<String, FamilyPitstop> reachable = Map.of(fresh.encode(), fresh);
        for (long revision = 0; revision <= 32; revision++) {
            for (int active = 0; active <= 1; active++) {
                for (int checks = 0; checks <= 7; checks++) {
                    var encoded = "1:" + revision + ":" + active + ":" + checks;
                    var restored = FamilyPitstop.restore(encoded);
                    assertEquals(encoded, reachable.containsKey(encoded), restored.isPresent());
                    if (restored.isPresent()) assertEquals(encoded, restored.orElseThrow().encode());
                }
            }

            Map<String, FamilyPitstop> next = new HashMap<>();
            for (var state : reachable.values()) {
                var moves = new ArrayList<FamilyPitstop>();
                moves.add(state.begin(revision));
                moves.add(state.end(revision));
                for (var check : FamilyPitstop.Check.values()) {
                    moves.add(state.setChecked(revision, check, true));
                    moves.add(state.setChecked(revision, check, false));
                }
                for (var move : moves) {
                    if (move.revision() == revision + 1) next.put(move.encode(), move);
                }
            }
            reachable = next;
        }
    }

    @Test public void malformedStateDoesNotBecomeAUsableFreshStopAndRevisionCannotWrap() {
        for (String invalid : new String[]{null, "", "2:0:0:0", "1:0:1:0", "1:1:0:4", "1:1:0:0", "1:1:1:1",
                "1:-1:1:0", "1:1:2:0", "1:1:1:8", "1:01:1:0", "1:+1:1:0", "1:1:1:0:"}) {
            assertFalse(invalid, FamilyPitstop.restore(invalid).isPresent());
        }
        var largest = FamilyPitstop.restore("1:" + Long.MAX_VALUE + ":0:0").orElseThrow();
        assertSame(largest, largest.begin(Long.MAX_VALUE));
    }
}
