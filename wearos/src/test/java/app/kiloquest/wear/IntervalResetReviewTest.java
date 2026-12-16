package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class IntervalResetReviewTest {
    @Test public void onlyExactUnchangedIdlePreviewCanConfirm() {
        var shown = IntervalPairDraft.Source.capture(30, 10);
        assertTrue(IntervalResetReview.matches(shown, IntervalPairDraft.Source.capture(30, 10), true));
        assertFalse(IntervalResetReview.matches(shown, IntervalPairDraft.Source.capture(45, 10), true));
        assertFalse(IntervalResetReview.matches(shown, IntervalPairDraft.Source.capture(30, 15), true));
        assertFalse(IntervalResetReview.matches(shown, shown, false));
        assertFalse(IntervalResetReview.matches(null, shown, true));
    }
}
