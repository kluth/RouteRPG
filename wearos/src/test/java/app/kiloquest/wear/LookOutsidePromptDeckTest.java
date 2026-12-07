package app.kiloquest.wear;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import static app.kiloquest.wear.LookOutsidePromptDeck.AgeBand.*;
import static app.kiloquest.wear.LookOutsidePromptDeck.Visibility.DARK;
import static app.kiloquest.wear.LookOutsidePromptDeck.Visibility.VERIFIED_DAY;
import static app.kiloquest.wear.LookOutsideSession.Task.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class LookOutsidePromptDeckTest {
    private static final Set<String> ALL = Set.of("day_clouds", "bridge", "cow", "ship");

    @Test public void allAgePromptsRemainAvailableWithoutAnAge() {
        var common = List.of(CLOUDS, BRIDGE, BOAT);
        assertEquals(common, LookOutsidePromptDeck.snapshot(VERIFIED_DAY, UNKNOWN, ALL, 0));
        assertEquals(common, LookOutsidePromptDeck.snapshot(VERIFIED_DAY, null, ALL, 0));
        assertEquals(common, LookOutsidePromptDeck.snapshot(VERIFIED_DAY, PRO, ALL, 0));
        assertEquals(List.of(CLOUDS, BRIDGE, ANIMALS),
                LookOutsidePromptDeck.snapshot(VERIFIED_DAY, MINI, ALL, 0));
        assertEquals(List.of(BOAT, CLOUDS, BRIDGE),
                LookOutsidePromptDeck.snapshot(VERIFIED_DAY, EXPLORER, ALL, -1));
    }

    @Test public void noVerifiedDayMeansNoSpottingPrompt() {
        assertTrue(LookOutsidePromptDeck.snapshot(DARK, MINI, ALL, 0).isEmpty());
        assertTrue(LookOutsidePromptDeck.snapshot(
                LookOutsidePromptDeck.Visibility.UNKNOWN, MINI, ALL, 0).isEmpty());
        assertTrue(LookOutsidePromptDeck.snapshot(null, MINI, ALL, 0).isEmpty());
    }

    @Test public void partialOrMissingLocalContentDoesNotCreateFallbacksOrDuplicates() {
        assertEquals(List.of(BRIDGE),
                LookOutsidePromptDeck.snapshot(VERIFIED_DAY, PRO, Set.of("bridge", "cow"), Integer.MIN_VALUE));
        assertTrue(LookOutsidePromptDeck.snapshot(VERIFIED_DAY, PRO, Set.of("cow", "unknown_id"), 0).isEmpty());
        assertTrue(LookOutsidePromptDeck.snapshot(VERIFIED_DAY, MINI, Set.of(), 0).isEmpty());
        assertTrue(LookOutsidePromptDeck.snapshot(VERIFIED_DAY, MINI, null, 0).isEmpty());
    }

    @Test public void aSessionSnapshotDoesNotReadBackModifiedLocalAvailability() {
        var available = new HashSet<>(ALL);
        var snapshot = LookOutsidePromptDeck.snapshot(VERIFIED_DAY, PRO, available, 0);
        available.clear();
        assertEquals(List.of(CLOUDS, BRIDGE, BOAT), snapshot);
        assertTrue(LookOutsidePromptDeck.snapshot(VERIFIED_DAY, PRO, available, 0).isEmpty());
    }
}
