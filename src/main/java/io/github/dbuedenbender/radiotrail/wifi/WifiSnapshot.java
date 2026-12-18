package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.List;

/** Result of a Wi-Fi scan. {@code error} is null if everything worked. */
public record WifiSnapshot(Instant time, String adapter, WifiConnection connection,
        List<AccessPoint> accessPoints, Text error) {

    public WifiSnapshot {
        accessPoints = List.copyOf(accessPoints);
    }

    static WifiSnapshot error(Text message) {
        return new WifiSnapshot(Instant.now(), null, null, List.of(), message);
    }
}
