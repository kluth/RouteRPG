package app.kiloquest.wear;

/** One-shot focus return after a cancelled local language picker. */
final class LanguageFocusReturn {
    enum Target { NONE, LANGUAGE, REMINDER_STATUS, PULSE_HEADING }
    private boolean pending;

    void dismissed(boolean eligible, boolean selected) {
        pending = eligible && !selected;
    }

    void clear() { pending = false; }

    Target take(boolean eligible, boolean windowFocused, boolean exploring,
            boolean languageVisible, boolean reminderVisible, boolean pulseVisible) {
        if (!eligible) clear();
        if (!pending || !windowFocused) return Target.NONE;
        clear();
        if (!exploring) return Target.NONE;
        if (languageVisible) return Target.LANGUAGE;
        if (reminderVisible) return Target.REMINDER_STATUS;
        if (pulseVisible) return Target.PULSE_HEADING;
        return Target.NONE;
    }
}
