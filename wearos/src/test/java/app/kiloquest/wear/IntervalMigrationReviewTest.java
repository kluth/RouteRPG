package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class IntervalMigrationReviewTest {
    @Test public void showsEffectiveStandardsOnlyAfterDeliberateOpenAndClosesOnIdleLoss() {
        var review = new IntervalMigrationReview();
        var defaults = IntervalPairDraft.Source.capture(null, null);
        assertNull(review.render(true, defaults));
        review.toggle(false);
        assertNull(review.render(true, defaults));
        review.toggle(true);
        assertEquals(defaults.effective(), review.render(true, defaults));
        int customDrive = java.util.Arrays.stream(PausePlan.options(false))
            .filter(value -> value != PausePlan.defaultMinutes(false)).findFirst().orElseThrow();
        var updated = IntervalPairDraft.Source.capture(customDrive, null);
        assertEquals(customDrive, review.render(true, updated).drive());
        assertNull(review.render(false, updated));
        assertNull(review.render(true, updated));
        review.toggle(true);
        review.toggle(true);
        assertNull(review.render(true, updated));
    }
}
