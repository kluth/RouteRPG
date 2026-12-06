package app.kiloquest.wear;

import java.util.HashSet;
import java.util.Set;
import static app.kiloquest.wear.LookOutsideSession.Choice.*;
import static app.kiloquest.wear.LookOutsideSession.Evidence.*;
import static app.kiloquest.wear.LookOutsideSession.Role.*;

public final class LookOutsideSessionTest {
    private static int checks;
    public static void main(String[] args) {
        var passenger = obs(PASSENGER, CONFIRMED_LINK, 1);
        var parked = obs(PARKED, LOCAL, 2);
        yes(LookOutsideSession.open(parked, 0).isPresent());
        yes(LookOutsideSession.open(null, 0).isEmpty());
        yes(LookOutsideSession.open(obs(PASSENGER, LOCAL, 1), 0).isEmpty());
        yes(LookOutsideSession.open(obs(PARKED, CONFIRMED_LINK, 1), 0).isEmpty());
        yes(LookOutsideSession.open(obs(DRIVER, LOCAL, 1), 0).isEmpty());
        yes(LookOutsideSession.open(obs(LookOutsideSession.Role.UNKNOWN, CONFIRMED_LINK, 1), 0).isEmpty());
        for (var evidence : new LookOutsideSession.Evidence[]{DISCONNECTED, STALE, LookOutsideSession.Evidence.UNKNOWN}) {
            yes(LookOutsideSession.open(obs(PASSENGER, evidence, 1), 0).isEmpty());
            var invalidated = LookOutsideSession.open(passenger, 0).orElseThrow();
            var card = invalidated.next(passenger).orElseThrow();
            yes(invalidated.respond(card, FOUND, obs(PASSENGER, evidence, 1)).isEmpty());
            yes(invalidated.respond(card, FOUND, passenger).isEmpty());
            yes(invalidated.next(passenger).isEmpty());
        }
        var changed = LookOutsideSession.open(passenger, 0).orElseThrow();
        var pending = changed.next(passenger).orElseThrow();
        yes(changed.respond(pending, SKIP, obs(PASSENGER, CONFIRMED_LINK, 2)).isEmpty());
        yes(changed.respond(pending, SKIP, passenger).isEmpty());
        var role = LookOutsideSession.open(passenger, 0).orElseThrow();
        var roleCard = role.next(passenger).orElseThrow();
        yes(role.respond(roleCard, SKIP, obs(DRIVER, CONFIRMED_LINK, 1)).isEmpty());
        yes(role.respond(roleCard, SKIP, passenger).isEmpty());
        var noOfflineFallback = LookOutsideSession.open(passenger, 0).orElseThrow();
        var offlineCard = noOfflineFallback.next(passenger).orElseThrow();
        yes(noOfflineFallback.respond(offlineCard, FOUND, obs(PASSENGER, LOCAL, 1)).isEmpty());
        yes(noOfflineFallback.next(passenger).isEmpty());

        var session = LookOutsideSession.open(passenger, 0).orElseThrow();
        var sibling = LookOutsideSession.open(passenger, 0).orElseThrow();
        var foreign = sibling.next(passenger).orElseThrow();
        var seen = new HashSet<String>();
        for (int i = 0; i < 3; i++) {
            var card = session.next(passenger).orElseThrow();
            yes(card == session.next(passenger).orElseThrow());
            yes(seen.add(card.task().catalogId()));
            yes(session.respond(foreign, FOUND, passenger).isEmpty());
            yes(session.respond(card, null, passenger).isEmpty());
            var choice = i == 1 ? SKIP : FOUND;
            var result = session.respond(card, choice, passenger).orElseThrow();
            yes(result.task() == card.task() && result.choice() == choice);
            yes(session.respond(card, choice, passenger).isEmpty());
            foreign = card; // A prior card cannot submit to a following card.
        }
        yes(session.next(passenger).isEmpty());
        yes(seen.equals(Set.of("day_clouds", "bridge", "cow")));
        var bounded = LookOutsideSession.open(parked, Integer.MIN_VALUE).orElseThrow();
        yes(bounded.next(parked).orElseThrow().task().catalogId().equals("day_clouds"));
        var rotated = LookOutsideSession.open(parked, -1).orElseThrow();
        var toClose = rotated.next(parked).orElseThrow();
        yes(toClose.task().catalogId().equals("ship"));
        rotated.close();
        yes(rotated.next(parked).isEmpty());
        yes(rotated.respond(toClose, FOUND, parked).isEmpty());
        System.out.println("Passed " + checks + " Kilos Blick session checks");
    }

    private static LookOutsideSession.Observation obs(
            LookOutsideSession.Role role, LookOutsideSession.Evidence evidence, long revision) {
        return new LookOutsideSession.Observation(role, evidence, revision);
    }
    private static void yes(boolean pass) {
        if (!pass) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
}
