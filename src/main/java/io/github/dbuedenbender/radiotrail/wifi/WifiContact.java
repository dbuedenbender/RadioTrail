package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;

import java.time.Instant;
import java.util.List;

/**
 * An access point followed over several scans.
 *
 * @param number         stays the same for the BSSID until the program ends; starts at 1
 * @param accessPoint    values of the latest scan that contained it
 * @param visible        seen recently; single scans often miss an access point
 * @param distanceMeters rough estimate from the mean of the latest signals, NaN if unknown
 * @param signal         signal of each scan of the last hour, oldest first
 */
public record WifiContact(int number, AccessPoint accessPoint, boolean visible, Instant firstSeen, Instant lastSeen,
        double distanceMeters, List<SignalPoint> signal) {

    public WifiContact {
        signal = List.copyOf(signal);
    }
}
