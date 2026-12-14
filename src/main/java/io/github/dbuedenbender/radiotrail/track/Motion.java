package io.github.dbuedenbender.radiotrail.track;

import java.util.Collections;
import java.util.List;

/** Motion data calculated from the sequence of positions. */
public final class Motion {

    private final double speedKmh;
    private final double headingDegrees;
    private final double distanceMeters;
    private final List<double[]> track;

    Motion(double speedKmh, double headingDegrees, double distanceMeters, List<double[]> track) {
        this.speedKmh = speedKmh;
        this.headingDegrees = headingDegrees;
        this.distanceMeters = distanceMeters;
        this.track = Collections.unmodifiableList(track);
    }

    /** Speed in km/h, NaN while it cannot be calculated yet. */
    public double speedKmh() { return speedKmh; }

    /** Heading in degrees (0 = north, clockwise), NaN while no motion has been detected. */
    public double headingDegrees() { return headingDegrees; }

    public double distanceMeters() { return distanceMeters; }

    /** Track points as [lat, lon, accuracy in m]. */
    public List<double[]> track() { return track; }
}
