package io.github.dbuedenbender.radiotrail.location;

import java.time.Instant;

/** Position with metadata as delivered by the Windows location APIs. Missing values are NaN or null. */
public final class Fix implements java.io.Serializable {

    private static final long serialVersionUID = 1L;
    private final double latitude;
    private final double longitude;
    private final double errorRadiusMeters;
    private final double altitude;
    private final double altitudeErrorMeters;
    private final Instant timestamp;
    private final AltitudeReference altitudeReference;
    private final double speedMps;
    private final double headingDegrees;
    private final PositionSource positionSource;
    private final double pdop;
    private final double hdop;
    private final double vdop;
    private final double gdop;
    private final double tdop;

    Fix(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp) {
        this(latitude, longitude, errorRadiusMeters, altitude, altitudeErrorMeters, timestamp,
                AltitudeReference.ELLIPSOID, Double.NaN, Double.NaN, null, Double.NaN, Double.NaN, Double.NaN);
    }

    Fix(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp,
            AltitudeReference altitudeReference, double speedMps, double headingDegrees, PositionSource positionSource,
            double pdop, double hdop, double vdop) {
        this(latitude, longitude, errorRadiusMeters, altitude, altitudeErrorMeters, timestamp, altitudeReference,
                speedMps, headingDegrees, positionSource, pdop, hdop, vdop, Double.NaN, Double.NaN);
    }

    Fix(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp,
            AltitudeReference altitudeReference, double speedMps, double headingDegrees, PositionSource positionSource,
            double pdop, double hdop, double vdop, double gdop, double tdop) {
        this.timestamp = timestamp;
        this.altitudeReference = altitudeReference;
        this.speedMps = speedMps;
        this.headingDegrees = headingDegrees;
        this.positionSource = positionSource;
        this.pdop = pdop;
        this.hdop = hdop;
        this.vdop = vdop;
        this.gdop = gdop;
        this.tdop = tdop;
        this.latitude = latitude;
        this.longitude = longitude;
        this.errorRadiusMeters = errorRadiusMeters;
        this.altitude = altitude;
        this.altitudeErrorMeters = altitudeErrorMeters;
    }

    /** Creates a fix from stored values, e.g. when restoring a session backup. */
    public static Fix of(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp,
            AltitudeReference altitudeReference, double speedMps, double headingDegrees, PositionSource positionSource,
            double pdop, double hdop, double vdop, double gdop, double tdop) {
        return new Fix(latitude, longitude, errorRadiusMeters, altitude, altitudeErrorMeters, timestamp,
                altitudeReference, speedMps, headingDegrees, positionSource, pdop, hdop, vdop, gdop, tdop);
    }

    public double latitude() { return latitude; }
    public double longitude() { return longitude; }
    public double errorRadiusMeters() { return errorRadiusMeters; }

    /** Altitude in meters relative to {@link #altitudeReference()}, NaN if not available. */
    public double altitude() { return altitude; }

    /** Altitude accuracy in meters, NaN if not available. */
    public double altitudeErrorMeters() { return altitudeErrorMeters; }

    public boolean hasAltitude() { return !Double.isNaN(altitude); }

    /** Time at which the report was created (UTC), null if not available. */
    public Instant timestamp() { return timestamp; }

    /** Altitude reference system. */
    public AltitudeReference altitudeReference() { return altitudeReference; }

    /** Speed from the sensor in m/s, NaN if not provided. */
    public double speedMps() { return speedMps; }

    /** Heading from the sensor in degrees, NaN if not provided. */
    public double headingDegrees() { return headingDegrees; }

    /** Position source, null if unknown (Win32 Location API). */
    public PositionSource positionSource() { return positionSource; }

    public double pdop() { return pdop; }
    public double hdop() { return hdop; }
    public double vdop() { return vdop; }

    /** Geometric DOP (position and time), NaN before Windows build 20348 or if the receiver does not report it. */
    public double gdop() { return gdop; }

    /** Time DOP, NaN as for {@link #gdop()}. */
    public double tdop() { return tdop; }
}
