package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** Origin of a position (Windows.Devices.Geolocation.PositionSource). */
public enum PositionSource {
    CELLULAR, SATELLITE, WIFI, IP_ADDRESS, UNKNOWN, DEFAULT, OBFUSCATED;

    /** Value of the WinRT enumeration, null if unknown. */
    static PositionSource fromWinRt(int value) {
        return value >= 0 && value < values().length ? values()[value] : null;
    }

    public Text label() {
        return Text.of("source." + name());
    }
}
