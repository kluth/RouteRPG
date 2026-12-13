package app.kiloquest.wear;

/** Two aliases for existing planned pause lengths; never part of the timer store. */
record BreakTemplate(String name, int minutes) {
    static final String STORE = "local_break_templates";
    static final String EXTRA_SLOT = "template_slot";
    static final String EXTRA_VALUE = "template_value";
    static final int SLOT_COUNT = 2;

    static boolean validSlot(int slot) { return slot >= 0 && slot < SLOT_COUNT; }

    static String key(int slot) { return "slot_" + slot; }

    static BreakTemplate checked(String rawName, int minutes) {
        if (rawName == null || PausePlan.validMinutes(minutes, true) != minutes) return null;
        String name = rawName.trim();
        if (name.isEmpty() || name.length() > 20 || name.codePoints().anyMatch(
            cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT)) return null;
        return new BreakTemplate(name, minutes);
    }

    String encode() { return minutes + "|" + name; }

    static BreakTemplate decode(Object value) {
        if (!(value instanceof String text)) return null;
        int split = text.indexOf('|');
        if (split <= 0) return null;
        try {
            return checked(text.substring(split + 1), Integer.parseInt(text.substring(0, split)));
        } catch (NumberFormatException malformed) {
            return null;
        }
    }
}
