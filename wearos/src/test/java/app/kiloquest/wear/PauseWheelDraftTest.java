package app.kiloquest.wear;

import java.util.OptionalInt;
import static app.kiloquest.wear.PauseWheelDraft.Phase.*;

public final class PauseWheelDraftTest {
    private static int checks;
    public static void main(String[] args) {
        expect(PauseWheelDraft.open(obs(IDLE, 10, 0)).isEmpty());
        expect(PauseWheelDraft.open(obs(IDLE, 10, -1)).isEmpty());
        var idle10 = obs(IDLE, 10, 7);
        var draft = PauseWheelDraft.open(idle10).orElseThrow();
        eq(10, draft.preview(idle10));
        eq(15, draft.rotate(1, idle10));
        eq(20, draft.rotate(Integer.MAX_VALUE, idle10));
        eq(20, draft.rotate(1, idle10)); // No wrap.
        eq(5, draft.rotate(Integer.MIN_VALUE, idle10));
        eq(5, draft.rotate(-1, idle10)); // No wrap.
        eq(5, draft.rotate(0, idle10));
        eq(15, draft.tap(15, idle10));
        absent(draft.tap(25, idle10)); // 25 is a one-off timer, not a savable preset.
        eq(15, draft.preview(idle10));
        eq(15, draft.confirm(idle10));
        absent(draft.confirm(idle10)); // Duplicate tap/queued confirm cannot write twice.
        absent(draft.preview(idle10));
        absent(draft.rotate(1, idle10));
        absent(draft.tap(20, idle10));
        var unchanged = PauseWheelDraft.open(idle10).orElseThrow();
        eq(20, unchanged.tap(20, idle10));
        eq(10, unchanged.tap(10, idle10));
        absent(unchanged.confirm(idle10));
        absent(unchanged.tap(15, idle10));
        var canceled = PauseWheelDraft.open(idle10).orElseThrow();
        eq(15, canceled.tap(15, idle10));
        canceled.cancel();
        absent(canceled.confirm(idle10));
        absent(canceled.preview(idle10));
        for (var phase : new PauseWheelDraft.Phase[]{TRAVEL, BREAK, EXPIRED, UNKNOWN}) {
            expect(PauseWheelDraft.open(obs(phase, 10, 7)).isEmpty());
            var stale = PauseWheelDraft.open(idle10).orElseThrow();
            eq(15, stale.tap(15, idle10));
            absent(stale.rotate(1, obs(phase, 10, 7)));
            absent(stale.confirm(idle10)); // Not resurrected after the bad observation.
        }
        var configChange = PauseWheelDraft.open(idle10).orElseThrow();
        eq(20, configChange.tap(20, idle10));
        absent(configChange.confirm(obs(IDLE, 15, 7)));
        absent(configChange.preview(idle10));
        var resumedOrPhaseChanged = PauseWheelDraft.open(idle10).orElseThrow();
        eq(15, resumedOrPhaseChanged.tap(15, idle10));
        absent(resumedOrPhaseChanged.confirm(obs(IDLE, 10, 8)));
        absent(resumedOrPhaseChanged.confirm(idle10));
        expect(PauseWheelDraft.open(obs(IDLE, 25, 7)).isEmpty());
        expect(PauseWheelDraft.open(null).isEmpty());
        expect(PauseWheelDraft.open(obs(null, 10, 7)).isEmpty());
        var missing = PauseWheelDraft.open(idle10).orElseThrow();
        absent(missing.tap(15, null));
        absent(missing.confirm(idle10));
        System.out.println("Passed " + checks + " Pausenrad draft checks");
    }

    private static PauseWheelDraft.Observation obs(PauseWheelDraft.Phase phase, int minutes, long revision) {
        return new PauseWheelDraft.Observation(phase, minutes, revision);
    }
    private static void eq(int n, OptionalInt value) { expect(value.orElseThrow() == n); }
    private static void absent(OptionalInt value) { expect(value.isEmpty()); }
    private static void expect(boolean pass) {
        if (!pass) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
}
