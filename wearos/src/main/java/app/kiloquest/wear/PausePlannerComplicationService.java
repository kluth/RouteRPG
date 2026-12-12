package app.kiloquest.wear;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.RemoteException;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.wear.watchface.complications.data.ComplicationData;
import androidx.wear.watchface.complications.data.ComplicationType;
import androidx.wear.watchface.complications.data.PlainComplicationText;
import androidx.wear.watchface.complications.data.ShortTextComplicationData;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService;
import androidx.wear.watchface.complications.datasource.ComplicationRequest;

/** Optional watch-face shortcut. The watch face receives no timer data. */
public class PausePlannerComplicationService extends ComplicationDataSourceService {
    private final int shortText, description, openRequest;
    private final boolean preferActiveCockpit;

    public PausePlannerComplicationService() {
        this(R.string.pause_complication_short, R.string.pause_complication_description, 6029);
    }

    PausePlannerComplicationService(int shortText, int description, int openRequest) {
        this(shortText, description, openRequest, true);
    }

    PausePlannerComplicationService(int shortText, int description, int openRequest, boolean preferActiveCockpit) {
        this.shortText = shortText;
        this.description = description;
        this.openRequest = openRequest;
        this.preferActiveCockpit = preferActiveCockpit;
    }

    @Override public void onComplicationRequest(@NonNull ComplicationRequest request,
            @NonNull ComplicationRequestListener listener) {
        try {
            listener.onComplicationData(shortcut(request.getComplicationType(), true));
        } catch (RemoteException disconnected) {
            // The system can unbind at any time; there is no queued work to retry.
        }
    }

    @Override @Nullable public ComplicationData getPreviewData(@NonNull ComplicationType type) {
        return shortcut(type, false);
    }

    @Nullable private ShortTextComplicationData shortcut(ComplicationType type, boolean tappable) {
        if (type != ComplicationType.SHORT_TEXT) return null;
        var data = new ShortTextComplicationData.Builder(
            new PlainComplicationText.Builder(getString(shortText)).build(),
            new PlainComplicationText.Builder(getString(description)).build());
        if (tappable) {
            var open = new Intent(this, WearActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (preferActiveCockpit) {
                open.putExtra(PausePlannerTile.EXTRA_SHOW_COCKPIT, true);
            } else {
                // A watch face is outside this task; uncover an existing Planner beneath Cockpit.
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            }
            data.setTapAction(PendingIntent.getActivity(this, openRequest, open,
                PendingIntent.FLAG_IMMUTABLE));
        }
        return data.build();
    }
}
