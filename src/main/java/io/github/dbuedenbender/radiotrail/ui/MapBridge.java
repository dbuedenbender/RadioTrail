package io.github.dbuedenbender.radiotrail.ui;

import java.util.Locale;

/**
 * Escaping and small payload builders between Java and the Leaflet page. Kept separate from
 * {@link MapController} so that injection safety and JSON layout are unit-testable without JavaFX.
 */
final class MapBridge {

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

    /** A track point for Leaflet: [lat, lon, accuracy]. */
    static String trackPoint(double[] point) {
        return String.format(Locale.ROOT, "[%.7f,%.7f,%.1f]", point[0], point[1], point[2]);
    }
}
