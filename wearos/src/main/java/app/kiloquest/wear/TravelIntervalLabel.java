package app.kiloquest.wear;

/** Pure display mapping; preset validity and timer math stay in PausePlan. */
final class TravelIntervalLabel {
    interface Words {
        String hours(int count);
        String minutes(int count);
        String join(String hours, String minutes);
    }

    static String longDuration(int confirmedMinutes, Words words) {
        if (confirmedMinutes <= 60) return null;
        String hours = words.hours(confirmedMinutes / 60);
        int remainder = confirmedMinutes % 60;
        return remainder == 0 ? hours : words.join(hours, words.minutes(remainder));
    }
}
