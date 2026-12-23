package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;

import java.util.ArrayList;
import java.util.List;

/**
 * An opened recording prepared for the map. Takes a moment for large files, so not on the FX thread.
 *
 * @param points    track as [lat, lon, value], value NaN if unknown
 * @param waypoints waypoints to show, evenly selected if there are too many
 * @param bounds    area with everything in the recording, null if it is empty
 */
public record RecordingTrack(List<double[]> points, List<Waypoint> waypoints, Bounds bounds) {

    public record Bounds(double south, double west, double north, double east) {
    }

    static final int MAX_POINTS = 5000;
    static final int MAX_WAYPOINTS = 2000;

    public RecordingTrack {
        points = List.copyOf(points);
        waypoints = List.copyOf(waypoints);
    }

    public static RecordingTrack of(Recording recording, TrackColouring colouring) {
        List<double[]> places = TrackPlaces.of(recording.samples(), colouring);
        return new RecordingTrack(TrackThinning.thin(places, colouring::scale, MAX_POINTS),
                select(recording.waypoints(), MAX_WAYPOINTS), bounds(recording));
    }

    /** Only the course of a recording, for a line in one colour. */
    public static List<double[]> course(Recording recording) {
        return TrackThinning.thin(TrackPlaces.of(recording.samples(), TrackColouring.ACCURACY), value -> 0, MAX_POINTS);
    }

    static <T> List<T> select(List<T> all, int max) {
        if (all.size() <= max) {
            return all;
        }
        List<T> selected = new ArrayList<>(max);
        for (int i = 0; i < max; i++) {
            selected.add(all.get((int) ((long) i * (all.size() - 1) / (max - 1))));
        }
        return selected;
    }

    static Bounds bounds(Recording recording) {
        double[] bounds = {90, 180, -90, -180};
        for (Sample s : recording.samples()) {
            extend(bounds, s.fix().latitude(), s.fix().longitude());
        }
        for (Waypoint p : recording.waypoints()) {
            extend(bounds, p.latitude(), p.longitude());
        }
        return bounds[0] > bounds[2] ? null : new Bounds(bounds[0], bounds[1], bounds[2], bounds[3]);
    }

    private static void extend(double[] bounds, double latitude, double longitude) {
        bounds[0] = Math.min(bounds[0], latitude);
        bounds[1] = Math.min(bounds[1], longitude);
        bounds[2] = Math.max(bounds[2], latitude);
        bounds[3] = Math.max(bounds[3], longitude);
    }
}
