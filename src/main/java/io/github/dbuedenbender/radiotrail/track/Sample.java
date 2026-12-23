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

    /** The same values with another time. */
    Sample at(Instant time) {
        Fix f = fix;
        Fix moved = Fix.of(f.latitude(), f.longitude(), f.errorRadiusMeters(), f.altitude(), f.altitudeErrorMeters(),
                time, f.altitudeReference(), f.speedMps(), f.headingDegrees(), f.positionSource(),
                f.pdop(), f.hdop(), f.vdop(), f.gdop(), f.tdop());
        return new Sample(time, moved, distanceMeters, speedKmh, wifiAccessPoints, wifiRssi, timeKnown);
    }

    /** Time of measurement according to the sensor, otherwise time of reception. */
    public Instant time() {
        return fix.timestamp() != null ? fix.timestamp() : receivedAt;
    }
}
