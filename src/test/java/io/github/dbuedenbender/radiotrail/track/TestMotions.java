package io.github.dbuedenbender.radiotrail.track;

import java.util.ArrayList;

/** Test data: creates {@link Motion} objects (the constructor is package-private). */
public final class TestMotions {

    private TestMotions() {
    }

    public static Motion of(double speedKmh, double headingDegrees, double distanceMeters) {
        return new Motion(speedKmh, headingDegrees, distanceMeters, new ArrayList<>());
    }
}
