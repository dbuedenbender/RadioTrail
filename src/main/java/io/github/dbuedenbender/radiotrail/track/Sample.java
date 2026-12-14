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
 */
public record Sample(Instant receivedAt, Fix fix, double distanceMeters, double speedKmh,
        int wifiAccessPoints, double wifiRssi) implements java.io.Serializable {

    /** Time of measurement according to the sensor, otherwise time of reception. */
    public Instant time() {
        return fix.timestamp() != null ? fix.timestamp() : receivedAt;
    }
}
