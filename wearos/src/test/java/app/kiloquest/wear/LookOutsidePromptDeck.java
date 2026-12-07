package app.kiloquest.wear;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static app.kiloquest.wear.LookOutsideSession.Task.*;

/** QA-only snapshot of bundled spotting prompts. Supplies no role, light, age or location evidence. */
final class LookOutsidePromptDeck {
    enum Visibility { VERIFIED_DAY, DARK, UNKNOWN }
    enum AgeBand { MINI, EXPLORER, PRO, UNKNOWN }

    // Exact Android catalog behavior for these four IDs: DAY only, and cow excludes PRO.
    private static final List<LookOutsideSession.Task> ORDER = List.of(CLOUDS, BRIDGE, ANIMALS, BOAT);

    static List<LookOutsideSession.Task> snapshot(
            Visibility visibility, AgeBand age, Set<String> availableLocalIds, int variation) {
        if (visibility != Visibility.VERIFIED_DAY || availableLocalIds == null) return List.of();

        var eligible = new ArrayList<LookOutsideSession.Task>();
        for (var task : ORDER) {
            if (task == ANIMALS && age != AgeBand.MINI && age != AgeBand.EXPLORER) continue;
            if (availableLocalIds.contains(task.catalogId())) eligible.add(task);
        }
        if (eligible.isEmpty()) return List.of();

        var selected = new ArrayList<LookOutsideSession.Task>();
        int start = Math.floorMod(variation, eligible.size());
        for (int i = 0; i < Math.min(eligible.size(), 3); i++) {
            selected.add(eligible.get((start + i) % eligible.size()));
        }
        return List.copyOf(selected);
    }

    private LookOutsidePromptDeck() {}
}
