package app.kiloquest.wear;

import android.content.Context;
import android.icu.text.TimeZoneNames;
import android.text.format.DateFormat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Two readings of the same stored planned instant, never a second deadline. */
final class BreakReferenceZone {
    static final String STORE = "local_break_reference_zone";
    static final String SELECTED = "zone";
    private static final String[] IDS = {
        "Europe/Berlin", "Europe/Copenhagen", "Europe/Stockholm", "Europe/London",
        "America/New_York", "America/Los_Angeles", "Asia/Tokyo", "UTC"
    };

    record Display(String onWatch, String reference) {}

    private BreakReferenceZone() {}

    static String[] options() { return IDS.clone(); }

    static ZoneId chosen(Object value) {
        for (String id : IDS) if (id.equals(value)) return ZoneId.of(id);
        return null;
    }

    static boolean sameZone(ZoneId watch, ZoneId reference) {
        if (watch.equals(reference)) return true;
        String canonical = android.icu.util.TimeZone.getCanonicalID(watch.getId());
        return canonical != null && canonical.equals(android.icu.util.TimeZone.getCanonicalID(reference.getId()));
    }

    static String name(Locale locale, ZoneId zone) {
        if ("UTC".equals(zone.getId())) return "UTC";
        String exemplar = TimeZoneNames.getInstance(locale).getExemplarLocationName(zone.getId());
        return exemplar == null || exemplar.isBlank() ? zone.getId() : exemplar;
    }

    static boolean knownActiveBreak(Map<String, ?> values, long now, long end) {
        return Boolean.TRUE.equals(values.get(PauseReminder.BREAK))
            && Long.valueOf(end).equals(values.get(PauseReminder.END)) && end > now
            && values.get(PauseReminder.OWNER) instanceof String owner && !owner.isBlank()
            && values.get(WearActivity.STARTED_AT) instanceof Long start && start > 0 && start <= now
            && end - start <= 30 * 60_000L;
    }

    static Display format(Context context, long end, ZoneId local, ZoneId reference) {
        if (reference == null || sameZone(local, reference)) return null;
        Instant when = Instant.ofEpochMilli(end);
        boolean differentDay = !when.atZone(local).toLocalDate().equals(when.atZone(reference).toLocalDate());
        return new Display(reading(context, when, local, differentDay),
            reading(context, when, reference, differentDay));
    }

    private static String reading(Context context, Instant when, ZoneId zone, boolean showDate) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        java.text.DateFormat clock = DateFormat.getTimeFormat(context);
        clock.setTimeZone(TimeZone.getTimeZone(zone));
        String name = name(locale, zone);
        String secondsOffset = when.atZone(zone).getOffset().getId();
        String offset = "Z".equals(secondsOffset) ? "UTC+00:00" : "UTC" + secondsOffset;
        String time = clock.format(Date.from(when));
        if (!showDate) return context.getString(R.string.break_zone_reading, name, offset, time);
        String date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone).format(when);
        return context.getString(R.string.break_zone_reading_date, name, offset, date, time);
    }
}
