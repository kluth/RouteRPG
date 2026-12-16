package app.kiloquest.wear;

/** This foreground visit only; no preferences, alarm or hardware brightness. */
final class CockpitDimVisit {
    private long owner;

    boolean shown(boolean foreground, boolean highContrast, long pauseStart) {
        if (!foreground || highContrast || pauseStart <= 0 || pauseStart != owner) owner = 0;
        return owner != 0;
    }

    void toggle(boolean foreground, boolean highContrast, long displayedPause, long actualPause) {
        if (!foreground || highContrast || displayedPause <= 0 || displayedPause != actualPause) return;
        owner = shown(foreground, highContrast, actualPause) ? 0 : actualPause;
    }
}
