package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.location.Fix;

import java.time.Instant;

/**
 * A recorded sample.
 *
 * @param receivedAt     time of reception in the app
 * @param fix            position with metadata
 * @param distanceMeters distance covered up to this point
 * @param speedKmh       speed (from the sensor, otherwise calculated), NaN if unknown
 * @param wifiAccessPoints number of visible Wi-Fi access points, -1 if unknown
 * @param wifiRssi       RSSI of the Wi-Fi connection in dBm, NaN if not connected
 * @param timeKnown      false if the opened file has no time for this point and the import filled in a substitute
 */
public record Sample(Instant receivedAt, Fix fix, double distanceMeters, double speedKmh,
        int wifiAccessPoints, double wifiRssi, boolean timeKnown) implements java.io.Serializable {

    public Sample(Instant receivedAt, Fix fix, double distanceMeters, double speedKmh, int wifiAccessPoints,
            double wifiRssi) {
        this(receivedAt, fix, distanceMeters, speedKmh, wifiAccessPoints, wifiRssi, true);
    }

    /** Time of measurement according to the sensor, otherwise time of reception. */
    public Instant time() {
        return fix.timestamp() != null ? fix.timestamp() : receivedAt;
    }
}
