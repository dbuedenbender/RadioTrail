package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.track.Waypoint;
import io.github.dbuedenbender.radiotrail.ui.present.RecordingTrack;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Escaping and small payload builders between Java and the Leaflet page. Kept separate from
 * {@link MapController} so that injection safety and JSON layout are unit-testable without JavaFX.
 */
final class MapBridge {

    /** Longer notes are cut off in the tooltip. */
    private static final int MAX_NOTE_LENGTH = 300;

    private MapBridge() {
    }

    /** Escapes text for a single-quoted JavaScript string literal. */
    static String literal(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r")
                .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + "'";
    }

    /** Device names and labels come from foreign radio packets and must not inject HTML. */
    static String html(String text) {
        return text.replace('\n', ' ').replace('\r', ' ').replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("&lt;br&gt;", "<br>");
    }

    /** Escaped HTML tooltip as a JavaScript string literal. */
    static String tooltip(String text) {
        return literal(html(text));
    }

    /** A sighting point for Leaflet: [lat, lon, flagged, tooltip]. */
    static String sightingPoint(double latitude, double longitude, boolean flagged, String text) {
        return String.format(Locale.ROOT, "[%.7f,%.7f,%s,%s]", latitude, longitude,
                flagged ? "true" : "false", tooltip(text));
    }

    /** A track point for Leaflet: [lat, lon, value], the value is the accuracy or the signal. */
    static String trackPoint(double[] point) {
        return String.format(Locale.ROOT, "[%.7f,%.7f,%s]", point[0], point[1], number(point[2]));
    }

    static String trackPoints(List<double[]> points) {
        return points.stream().map(MapBridge::trackPoint).collect(Collectors.joining(",", "[", "]"));
    }

    /** Number with one decimal place, null if unknown. */
    static String number(double value) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.1f", value) : "null";
    }

    /** Waypoints for Leaflet: [lat, lon, tooltip]. */
    static String waypoints(List<Waypoint> waypoints) {
        return waypoints.stream().map(MapBridge::waypoint).collect(Collectors.joining(",", "[", "]"));
    }

    private static String waypoint(Waypoint p) {
        String note = p.note().isEmpty() ? I18n.t("waypoint.unnamed") : p.note();
        if (note.length() > MAX_NOTE_LENGTH) {
            // not between the two halves of a surrogate pair
            int end = Character.isHighSurrogate(note.charAt(MAX_NOTE_LENGTH - 1)) ? MAX_NOTE_LENGTH - 1 : MAX_NOTE_LENGTH;
            note = note.substring(0, end) + "…";
        }
        return String.format(Locale.ROOT, "[%.7f,%.7f,%s]", p.latitude(), p.longitude(),
                literal(plain(note) + (p.timeKnown() ? "<br>" + plain(Ui.dateTime(p.time(), "fmt.dateTime")) : "")));
    }

    /** Escapes text completely; unlike {@link #html}, a line break marker in it is text as well. */
    private static String plain(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('\n', ' ').replace('\r', ' ');
    }

    /** [[south, west], [north, east]] for Leaflet, null without a position. */
    static String bounds(RecordingTrack.Bounds bounds) {
        return bounds == null ? "null" : String.format(Locale.ROOT, "[[%.7f,%.7f],[%.7f,%.7f]]",
                bounds.south(), bounds.west(), bounds.north(), bounds.east());
    }
}
