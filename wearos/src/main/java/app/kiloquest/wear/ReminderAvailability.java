package app.kiloquest.wear;

/** Distinguishes local preference from the watch's notification controls. */
enum ReminderAvailability {
    AVAILABLE, APP_BLOCKED, CHANNEL_BLOCKED;

    static ReminderAvailability resolve(boolean appEnabled, boolean channelEnabled) {
        if (!appEnabled) return APP_BLOCKED;
        return channelEnabled ? AVAILABLE : CHANNEL_BLOCKED;
    }

    static boolean canOpenSettings(long end, boolean isBreak) {
        // Expired travel is still a travel phase until explicitly dismissed.
        return end == 0 || isBreak;
    }

    static boolean shouldRearmAfterAppSettings(boolean openedAppSettings, boolean localEnabled,
                                               ReminderAvailability current, long end, long now) {
        return openedAppSettings && localEnabled && current == AVAILABLE && end > now;
    }
}
