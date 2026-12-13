package app.kiloquest.wear;

/** Separate picker entry so an existing slot keeps its original configured provider. */
public final class NeutralShortcutComplicationService extends PausePlannerComplicationService {
    public NeutralShortcutComplicationService() {
        super(R.string.neutral_complication_short, R.string.neutral_complication_description, 6030);
    }
}
