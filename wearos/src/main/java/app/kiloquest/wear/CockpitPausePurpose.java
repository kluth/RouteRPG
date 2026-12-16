package app.kiloquest.wear;

final class CockpitPausePurpose {
    static final CockpitPausePurpose LOCAL = new CockpitPausePurpose();
    enum Choice { RESTROOM, SNACK, STRETCH }

    private CockpitTouchProtection.Pause owner;
    private Choice choice;

    Choice read(CockpitTouchProtection.Pause now) {
        if (owner == null || now == null || now.start() != owner.start() || now.end() < owner.end()) {
            owner = null;
            choice = null;
        } else {
            owner = now;
        }
        return choice;
    }

    boolean select(CockpitTouchProtection.Pause shown, CockpitTouchProtection.Pause current,
            Choice value, boolean editable) {
        read(current);
        if (!editable || shown == null || !shown.equals(current)) return false;
        owner = value == null ? null : current;
        choice = value;
        return true;
    }
}
