package app.kiloquest.wear;

/** Local display and sample gate. Idle describes the planner, not vehicle motion. */
final class PulseAccess {
    enum Request { BLOCKED, ASK_PERMISSION, START }
    static boolean allowed(boolean resumed, boolean idle, boolean optedIn) {
        return resumed && idle && optedIn;
    }
    static Request request(boolean resumed, boolean idle, boolean optedIn, boolean granted) {
        if (!allowed(resumed, idle, optedIn)) return Request.BLOCKED;
        return granted ? Request.START : Request.ASK_PERMISSION;
    }
    static boolean acceptSample(boolean resumed, boolean idle, boolean optedIn, boolean granted,
            boolean currentListener) {
        return allowed(resumed, idle, optedIn) && granted && currentListener;
    }
}
