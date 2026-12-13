package app.kiloquest.wear;

import java.util.Map;

/** Local configuration for the current phase only; never proof of alarm registration or delivery. */
enum ActiveReminderIntent {
    PLANNED, OFF, UNKNOWN;

    static ActiveReminderIntent read(Map<String, ?> state, long now) {
        if (!(state.get(PauseReminder.END) instanceof Long end) || end <= 0 || end <= now)
            return null;
        if (!(state.get(PauseReminder.BREAK) instanceof Boolean rest)) return UNKNOWN;
        String key = PauseReminder.preferenceKey(rest);
        Object value = state.get(key);
        if (!state.containsKey(key)) value = state.get(PauseReminder.ALERTS);
        if (value == null && (state.containsKey(key) || state.containsKey(PauseReminder.ALERTS))) return UNKNOWN;
        if (value != null && !(value instanceof Boolean)) return UNKNOWN;
        if (!Boolean.TRUE.equals(value)) return OFF;
        if (!(state.get(PauseReminder.OWNER) instanceof String owner) || owner.isBlank()
                || !(state.get(WearActivity.STARTED_AT) instanceof Long start) || start <= 0
                || start >= end || start > now) return UNKNOWN;
        return PLANNED;
    }
}
