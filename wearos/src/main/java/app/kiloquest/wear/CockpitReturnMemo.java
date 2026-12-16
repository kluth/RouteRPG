package app.kiloquest.wear;

final class CockpitReturnMemo {
    static final CockpitReturnMemo LOCAL = new CockpitReturnMemo();
    private long pauseStart;
    private DepartureMemo.Entry agreed;

    DepartureMemo.Entry read(CockpitTouchProtection.Pause current) {
        if (current == null || pauseStart != current.start()) {
            agreed = null;
            pauseStart = 0;
        }
        return agreed;
    }

    boolean set(CockpitTouchProtection.Pause shown, CockpitTouchProtection.Pause current,
            DepartureMemo.Entry choice, boolean editable) {
        read(current);
        if (!editable || shown == null || current == null || current.start() != shown.start()) return false;
        pauseStart = current.start();
        agreed = choice;
        return true;
    }
}
