package io.github.dbuedenbender.radiotrail.track;

import java.time.Instant;

/**
 * A place marked by the user while measuring; {@code note} is never null but may be empty.
 *
 * @param timeKnown false if the opened file has no time for this waypoint and the import filled in a substitute
 */
public record Waypoint(Instant time, double latitude, double longitude, double accuracyMeters, String note,
        boolean timeKnown) {

    public Waypoint {
        note = note == null ? "" : note.strip();
    }

    public Waypoint(Instant time, double latitude, double longitude, double accuracyMeters, String note) {
        this(time, latitude, longitude, accuracyMeters, note, true);
    }
}
