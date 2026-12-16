package app.kiloquest.wear;

final class IntervalResetReview {
    static boolean matches(IntervalPairDraft.Source shown, IntervalPairDraft.Source current, boolean idle) {
        return idle && shown != null && shown.equals(current);
    }
}
