package app.kiloquest.wear;

/** Explicit color pairs for the optional, display-only cockpit reading mode. */
final class CockpitContrastPalette {
    static final int PAPER = 0xff000000;
    static final int INK = 0xffffffff;
    static final int TRACK = 0xff767676;

    static final String STORE = "watch_cockpit_appearance";
    static final String KEY = "high_contrast";

    static boolean enabled(Object value) { return Boolean.TRUE.equals(value); }

    static int timerInk(boolean highContrast, int defaultColor) {
        return highContrast ? INK : defaultColor;
    }

    private CockpitContrastPalette() {}
}
