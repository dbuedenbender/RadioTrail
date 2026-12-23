package io.github.dbuedenbender.radiotrail.events;

import java.util.prefs.Preferences;

/** Which events are reported. {@code accuracyLimitMeters}: a worse accuracy is reported. */
public record EventSettings(boolean fixLost, boolean accuracy, double accuracyLimitMeters, boolean wifiChange) {

    public static final EventSettings DEFAULT = new EventSettings(true, false, 10, false);
    public static final double MIN_ACCURACY_LIMIT_METERS = 1;
    public static final double MAX_ACCURACY_LIMIT_METERS = 10_000;

    private static final String PREF_FIX_LOST = "fixLost";
    private static final String PREF_ACCURACY = "accuracy";
    private static final String PREF_ACCURACY_LIMIT = "accuracyLimitMeters";
    private static final String PREF_WIFI_CHANGE = "wifiChange";

    /** Brings the limit into the allowed range; the default replaces a value that is not a number. */
    EventSettings validated() {
        double limit = Double.isFinite(accuracyLimitMeters)
                ? Math.clamp(accuracyLimitMeters, MIN_ACCURACY_LIMIT_METERS, MAX_ACCURACY_LIMIT_METERS)
                : DEFAULT.accuracyLimitMeters;
        return new EventSettings(fixLost, accuracy, limit, wifiChange);
    }

    static EventSettings load(Preferences preferences) {
        return new EventSettings(
                preferences.getBoolean(PREF_FIX_LOST, DEFAULT.fixLost),
                preferences.getBoolean(PREF_ACCURACY, DEFAULT.accuracy),
                preferences.getDouble(PREF_ACCURACY_LIMIT, DEFAULT.accuracyLimitMeters),
                preferences.getBoolean(PREF_WIFI_CHANGE, DEFAULT.wifiChange)).validated();
    }

    void save(Preferences preferences) {
        preferences.putBoolean(PREF_FIX_LOST, fixLost);
        preferences.putBoolean(PREF_ACCURACY, accuracy);
        preferences.putDouble(PREF_ACCURACY_LIMIT, accuracyLimitMeters);
        preferences.putBoolean(PREF_WIFI_CHANGE, wifiChange);
    }
}
