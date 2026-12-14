package io.github.dbuedenbender.radiotrail.sightings;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.io.Serializable;
import java.time.Instant;

/**
 * Sighting of a radio source (Bluetooth device, cell): the position where its signal was strongest.
 * The source itself is not exactly there, but is usually nearby or in that direction.
 *
 * @param key            unique identifier (BLE address, cell key)
 * @param kind           type or radio technology, null if unknown
 * @param flagged        highlighted: beacon/tracker, or was the serving cell
 * @param bestSignal     strongest signal in dBm
 * @param accuracyMeters accuracy of the position at the time of the best signal
 */
public record Sighting(
        String key,
        Text label,
        Text kind,
        boolean flagged,
        double bestSignal,
        double latitude,
        double longitude,
        double accuracyMeters,
        Instant bestTime,
        Instant firstSeen,
        Instant lastSeen) implements Serializable {

    /**
     * Applies a new observation. A stronger signal (or an equally strong one with a more accurate position)
     * moves the sighting; the highlight stays once it has applied.
     */
    Sighting update(Text newLabel, Text newKind, boolean newFlagged, double signal, double lat, double lon,
            double accuracy, Instant now) {
        boolean better = signal > bestSignal || (signal == bestSignal && accuracy < accuracyMeters);
        Text k = newKind != null ? newKind : kind;
        boolean f = flagged || newFlagged;
        return better
                ? new Sighting(key, newLabel, k, f, signal, lat, lon, accuracy, now, firstSeen, now)
                : new Sighting(key, newLabel, k, f, bestSignal, latitude, longitude, accuracyMeters, bestTime, firstSeen,
                        now);
    }
}
