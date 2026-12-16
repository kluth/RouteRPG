package app.kiloquest.wear;
import static org.junit.Assert.*;
import java.util.Locale;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.junit.Test;

public final class TravelIntervalLabelTest {
    @Test public void actualDeAndEnResourcesFormNaturalHoursAndMinutesAtBoundaries() throws Exception {
        check("de", Locale.GERMAN, "Fahrt: 1 Stunde und 5 Minuten", "Fahrt: 1 Stunde und 45 Minuten", "Fahrt: 2 Stunden");
        check("en", Locale.ENGLISH, "Travel: 1 hour and 5 minutes", "Travel: 1 hour and 45 minutes", "Travel: 2 hours");
    }

    @Test public void formatterDoesNotAddPresetsOrModifyTimerMath() {
        assertArrayEquals(new int[]{45, 60, 90, 120}, PausePlan.options(false));
        assertEquals(90, PausePlan.validMinutes(65, false));
        assertEquals(90, PausePlan.validMinutes(105, false));
        assertEquals(7_201_000, PausePlan.deadline(1_000, 120, false));
    }

    private static void check(String lang, Locale locale, String at65, String at105, String at120) throws Exception {
        Path path = Path.of("strings-" + lang + ".xml");
        if (!Files.isRegularFile(path)) path = Path.of("wearos").resolve(path);
        var xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(path.toFile());
        TravelIntervalLabel.Words words = new TravelIntervalLabel.Words() {
            public String hours(int count) { return quantity("timer_spoken_hours", count); }
            public String minutes(int count) { return quantity("timer_spoken_minutes", count); }
            public String join(String h, String m) { return String.format(locale, entry("string", "timer_spoken_join").getTextContent(), h, m); }
            private String quantity(String id, int value) {
                var entries = entry("plurals", id).getElementsByTagName("item");
                for (int i = 0; i < entries.getLength(); i++) {
                    var item = (Element) entries.item(i);
                    if (item.getAttribute("quantity").equals(value == 1 ? "one" : "other"))
                        return String.format(locale, item.getTextContent(), value);
                }
                throw new AssertionError(id);
            }
            private Element entry(String tag, String id) {
                var nodes = xml.getElementsByTagName(tag);
                for (int i = 0; i < nodes.getLength(); i++) {
                    var node = (Element) nodes.item(i);
                    if (node.getAttribute("name").equals(id)) return node;
                }
                throw new AssertionError(id);
            }
        };
        var strings = xml.getElementsByTagName("string");
        String prefix = null;
        for (int i = 0; i < strings.getLength(); i++) {
            var node = (Element) strings.item(i);
            if ("travel_length_long".equals(node.getAttribute("name"))) prefix = node.getTextContent();
        }
        assertNotNull(prefix);
        assertNull(TravelIntervalLabel.longDuration(45, words));
        assertNull(TravelIntervalLabel.longDuration(60, words));
        assertEquals(at65, String.format(locale, prefix, TravelIntervalLabel.longDuration(65, words)));
        assertEquals(at105, String.format(locale, prefix, TravelIntervalLabel.longDuration(105, words)));
        assertEquals(at120, String.format(locale, prefix, TravelIntervalLabel.longDuration(120, words)));
    }
}
