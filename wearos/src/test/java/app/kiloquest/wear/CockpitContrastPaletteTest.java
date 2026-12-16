package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitContrastPaletteTest {
    @Test public void whiteTitleBodyAndTimeHaveAtLeastSevenToOneAgainstBlack() {
        assertTrue(ratio(CockpitContrastPalette.INK, CockpitContrastPalette.PAPER) >= 7.0);
    }

    @Test public void trackAndForegroundBothRetainNonTextContrast() {
        assertTrue(ratio(CockpitContrastPalette.TRACK, CockpitContrastPalette.PAPER) >= 3.0);
        assertTrue(ratio(CockpitContrastPalette.INK, CockpitContrastPalette.TRACK) >= 3.0);
    }

    @Test public void onlyExplicitChoiceOverridesEveryPhaseColorAndDefaultRestores() {
        assertTrue(CockpitContrastPalette.enabled(true));
        assertFalse(CockpitContrastPalette.enabled(null));
        assertFalse(CockpitContrastPalette.enabled("true"));
        assertFalse(CockpitContrastPalette.enabled(false));
        for (int phase : new int[]{0xffaabbcc, 0xffffce82, 0xff76ead3}) {
            assertEquals(CockpitContrastPalette.INK, CockpitContrastPalette.timerInk(true, phase));
            assertEquals(phase, CockpitContrastPalette.timerInk(false, phase));
        }
    }

    private static double ratio(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x,y) + 0.05) / (Math.min(x,y) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear((color >> 16) & 255)
            + 0.7152 * linear((color >> 8) & 255) + 0.0722 * linear(color & 255);
    }

    private static double linear(int value) {
        double s = value / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
