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

    Fix(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp) {
        this(latitude, longitude, errorRadiusMeters, altitude, altitudeErrorMeters, timestamp,
                AltitudeReference.ELLIPSOID, Double.NaN, Double.NaN, null, Double.NaN, Double.NaN, Double.NaN);
    }

    Fix(double latitude, double longitude, double errorRadiusMeters,
            double altitude, double altitudeErrorMeters, Instant timestamp,
            AltitudeReference altitudeReference, double speedMps, double headingDegrees, PositionSource positionSource,
            double pdop, double hdop, double vdop) {
        this.timestamp = timestamp;
        this.altitudeReference = altitudeReference;
        this.speedMps = speedMps;
        this.headingDegrees = headingDegrees;
        this.positionSource = positionSource;
        this.pdop = pdop;
        this.hdop = hdop;
        this.vdop = vdop;
        this.latitude = latitude;
        this.longitude = longitude;
        this.errorRadiusMeters = errorRadiusMeters;
        this.altitude = altitude;
        this.altitudeErrorMeters = altitudeErrorMeters;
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
}
