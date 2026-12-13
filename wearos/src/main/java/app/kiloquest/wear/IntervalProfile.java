package app.kiloquest.wear;

import java.text.Normalizer;
import java.util.Locale;

record IntervalProfile(String name, int travel, int rest) {
    static final String STORE = "local_interval_profiles";
    static final int CAPACITY = 3;

    static String key(int slot) { return "pair_" + slot; }

    static IntervalProfile checked(String raw, int travel, int rest) {
        if (raw == null || PausePlan.validMinutes(travel, false) != travel
                || PausePlan.validMinutes(rest, true) != rest) return null;
        String name = Normalizer.normalize(raw.strip(), Normalizer.Form.NFC);
        if (name.length() > 20 || name.isEmpty() || name.codePoints().noneMatch(Character::isLetter)
                || name.codePoints().anyMatch(cp -> !Character.isLetterOrDigit(cp)
                    && cp != ' ' && cp != '-'
                    && Character.getType(cp) != Character.NON_SPACING_MARK)) return null;
        return new IntervalProfile(name, travel, rest);
    }

    boolean sameName(IntervalProfile other) {
        return name.toLowerCase(Locale.ROOT).equals(other.name.toLowerCase(Locale.ROOT));
    }

    String encode() { return travel + "|" + rest + "|" + name; }

    static IntervalProfile decode(Object raw) {
        if (!(raw instanceof String text)) return null;
        String[] parts = text.split("\\|", 3);
        if (parts.length != 3) return null;
        try {
            return checked(parts[2], Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
