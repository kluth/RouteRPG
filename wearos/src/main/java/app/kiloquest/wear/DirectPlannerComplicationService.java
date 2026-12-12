package app.kiloquest.wear;

/** Explicit planner-only choice without changing already configured adaptive shortcuts. */
public final class DirectPlannerComplicationService extends PausePlannerComplicationService {
    public DirectPlannerComplicationService() {
        super(R.string.direct_planner_complication_short, R.string.direct_planner_complication_description,
            6031, false);
    }
}
