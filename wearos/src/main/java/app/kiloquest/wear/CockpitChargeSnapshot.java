package app.kiloquest.wear;

final class CockpitChargeSnapshot {
    private long ownerStart;

    void opened(CockpitTouchProtection.Pause pause, boolean systemCharging) {
        ownerStart = pause != null && systemCharging ? pause.start() : 0;
    }

    boolean show(boolean foreground, CockpitTouchProtection.Pause pause) {
        if (!foreground || pause == null || pause.start() != ownerStart) ownerStart = 0;
        return ownerStart != 0;
    }
}
