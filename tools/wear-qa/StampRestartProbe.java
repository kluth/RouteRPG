package app.kiloquest.wear;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** Native Android smoke test: deliberately not packaged in any Kilo Quest application. */
public final class StampRestartProbe extends Instrumentation {
    private static final String QA_PACKAGE = "app.kiloquest.wear.stamp.qa";
    private static final TravelStampJournal.Stamp FIXTURE = new TravelStampJournal.Stamp(
            UUID.fromString("5b1e2bfc-a2dd-44ad-8121-b24977856102"), 1_767_225_600_000L);
    private String phase;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        phase = arguments == null ? null : arguments.getString("phase");
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context context = getTargetContext();
            check(QA_PACKAGE.equals(context.getPackageName()), "isolated package required");
            check(Build.VERSION.SDK_INT == 30, "exactly API 30 required");
            TravelStampAtomicStorage store = TravelStampAtomicStorage.open(context);

            if ("write".equals(phase)) {
                check(store.read().isEmpty(), "expected a fresh disposable QA install");
                TravelStampJournal.Storage lostAck = new TravelStampJournal.Storage() {
                    @Override public List<TravelStampJournal.Stamp> read() throws IOException {
                        return store.read();
                    }
                    @Override public boolean replace(List<TravelStampJournal.Stamp> next)
                            throws IOException {
                        if (!store.replace(next)) throw new AssertionError("real write failed");
                        throw new IOException("synthetic: response lost after successful replace");
                    }
                };
                TravelStampJournal.Result uncertain = new TravelStampJournal(lostAck).save(FIXTURE);
                check(uncertain.status() == TravelStampJournal.Status.NOT_CONFIRMED,
                        "injected acknowledgement loss was treated as success");
            } else if ("retry".equals(phase)) {
                check(store.read().equals(List.of(FIXTURE)), "restarted store has wrong snapshot");
                TravelStampJournal.Result retry = new TravelStampJournal(store).save(FIXTURE);
                check(retry.status() == TravelStampJournal.Status.ALREADY_SAVED,
                        "same request did not reconcile after restart");
                check(FIXTURE.equals(retry.stamp()), "retry returned different UUID or time");
                check(store.read().equals(List.of(FIXTURE)), "retry duplicated or changed the stamp");
            } else {
                throw new AssertionError("phase must be write or retry");
            }

            result.putString("stream", "\nPASS " + phase + "\n");
            finish(Activity.RESULT_OK, result);
        } catch (AssertionError | Exception error) {
            result.putString("stream", "\nFAIL " + error.toString() + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
