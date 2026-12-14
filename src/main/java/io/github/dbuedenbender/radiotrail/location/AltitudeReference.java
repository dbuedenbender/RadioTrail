package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** Altitude reference system (Windows.Devices.Geolocation.AltitudeReferenceSystem). */
public enum AltitudeReference {
    UNSPECIFIED, TERRAIN, ELLIPSOID, GEOID, SURFACE;

    static AltitudeReference fromWinRt(int value) {
        return value >= 0 && value < values().length ? values()[value] : UNSPECIFIED;
    }

    public Text label() {
        return Text.of("altref." + name());
    }
}
