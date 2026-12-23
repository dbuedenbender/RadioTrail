package io.github.dbuedenbender.radiotrail.track;

import java.util.List;

/** A complete measurement, e.g. read from an exported file; samples and waypoints oldest first. */
public record Recording(String name, List<Sample> samples, List<Waypoint> waypoints) {

    public Recording {
        samples = List.copyOf(samples);
        waypoints = List.copyOf(waypoints);
    }
}
