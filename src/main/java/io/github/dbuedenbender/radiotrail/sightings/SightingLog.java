package io.github.dbuedenbender.radiotrail.sightings;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects sightings per identifier; thread-safe. Positions less accurate than {@value #MAX_ACCURACY_M} m are not
 * used.
 */
public final class SightingLog {

    static final double MAX_ACCURACY_M = 200;
    private static final int MAX_ENTRIES = 2_000;

    private final Map<String, Sighting> entries = new LinkedHashMap<>();

    /** Copy of all sightings in the order in which they were first seen. */
    public synchronized List<Sighting> all() {
        return new ArrayList<>(entries.values());
    }

    public synchronized int size() {
        return entries.size();
    }

    /** Is this position usable for a sighting? */
    public static boolean usable(Fix fix) {
        return fix != null && fix.errorRadiusMeters() <= MAX_ACCURACY_M;
    }

    /** Records an observation; new identifiers only up to the maximum count. The position must be {@link #usable}. */
    public synchronized void record(String key, Text label, Text kind, boolean flagged, double signal, Fix fix,
            Instant time) {
        Sighting old = entries.get(key);
        if (old == null) {
            if (entries.size() < MAX_ENTRIES) {
                entries.put(key, new Sighting(key, label, kind, flagged, signal, fix.latitude(), fix.longitude(),
                        fix.errorRadiusMeters(), time, time, time));
            }
        } else {
            entries.put(key, old.update(label, kind, flagged, signal, fix.latitude(), fix.longitude(),
                    fix.errorRadiusMeters(), time));
        }
    }

    /** Restores saved sightings (after a restart). */
    public synchronized void restore(Collection<Sighting> restored) {
        restored.forEach(s -> entries.put(s.key(), s));
    }

    public synchronized void clear() {
        entries.clear();
    }
}
