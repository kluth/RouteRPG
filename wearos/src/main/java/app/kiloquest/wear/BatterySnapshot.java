package app.kiloquest.wear;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

/** Point-in-time OS data. No receiver is registered and the low flag is not inferred. */
record BatterySnapshot(Integer percent, Boolean systemLow) {
    static BatterySnapshot read(Context context) {
        try {
            return decode(context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        } catch (SecurityException unavailable) {
            return new BatterySnapshot(null, null);
        }
    }

    static BatterySnapshot decode(Intent intent) {
        if (intent == null || !Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            return new BatterySnapshot(null, null);
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        Integer percent = scale > 0 && level >= 0 && level <= scale
            ? (int) (100L * level / scale) : null;
        var extras = intent.getExtras();
        Object low = extras == null ? null : extras.get(BatteryManager.EXTRA_BATTERY_LOW);
        return new BatterySnapshot(percent, low instanceof Boolean value ? value : null);
    }
}
