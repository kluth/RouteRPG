package app.kiloquest.wear;

import android.content.Context;
import android.os.PowerManager;

/** Point-in-time OS setting; independent of charge, notification delivery or app behavior. */
enum PowerSaverSnapshot {
    ON, OFF, UNKNOWN;

    static PowerSaverSnapshot read(Context context) {
        try {
            PowerManager power = context.getSystemService(PowerManager.class);
            if (power == null) return UNKNOWN;
            return power.isPowerSaveMode() ? ON : OFF;
        } catch (SecurityException | IllegalStateException unavailable) {
            return UNKNOWN;
        }
    }
}
