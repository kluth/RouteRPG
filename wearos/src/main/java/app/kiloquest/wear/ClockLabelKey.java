package app.kiloquest.wear;

import java.time.ZoneId;

/** Identity of a rendered clock label, not a timer value or a user preference. */
record ClockLabelKey(long instant, ZoneId zone, boolean hour24, String localeTags) {}
