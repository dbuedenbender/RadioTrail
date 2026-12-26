package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** How well a network protects what is sent, in the terms a user needs. */
public enum SecurityLevel {
    /** Everybody nearby can read along. */
    OPEN,
    /** WEP or the first WPA: encrypted, but broken. */
    OUTDATED,
    /** WPA2, WPA3 or OWE. */
    SECURE;

    /** @param security as in {@link AccessPoint#security()} */
    public static SecurityLevel of(Text security) {
        return switch (security.key()) {
            case "wifi.sec.open" -> OPEN;
            case "wifi.sec.wep", "wifi.sec.wpaLegacy" -> OUTDATED;
            case null, default -> SECURE;
        };
    }
}
