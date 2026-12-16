package io.github.dbuedenbender.radiotrail.location;

import java.time.Instant;

/** Test data: creates {@link Fix} objects (constructors are package-private). */
public final class TestFixes {

    private TestFixes() {
    }

    public static Fix at(double latitude, double longitude, double accuracy, Instant timestamp) {
        return new Fix(latitude, longitude, accuracy, Double.NaN, Double.NaN, timestamp);
    }

    public static Fix full(double latitude, double longitude, double accuracy, double altitude, double altitudeError,
            Instant timestamp, AltitudeReference reference, double speedMps, double heading, PositionSource source,
            double pdop, double hdop, double vdop) {
        return new Fix(latitude, longitude, accuracy, altitude, altitudeError, timestamp, reference,
                speedMps, heading, source, pdop, hdop, vdop);
    }

    public static Fix withAllDops(double pdop, double hdop, double vdop, double gdop, double tdop) {
        return new Fix(50, 8, 4, Double.NaN, Double.NaN, Instant.EPOCH, AltitudeReference.GEOID, Double.NaN, Double.NaN,
                PositionSource.SATELLITE, pdop, hdop, vdop, gdop, tdop);
    }

    /** Satellite fix with typical values. */
    public static Fix satellite(double latitude, double longitude, Instant timestamp) {
        return full(latitude, longitude, 4, 300.5, 8, timestamp, AltitudeReference.GEOID, 1.5, 45,
                PositionSource.SATELLITE, 2.0, 1.6, 1.2);
    }
}
