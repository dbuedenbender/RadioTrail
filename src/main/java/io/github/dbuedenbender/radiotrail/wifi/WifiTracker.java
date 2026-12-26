package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Follows the access points over the scans by their BSSID. Thread-safe. */
final class WifiTracker {

    /** Several scans, one every 10 s: weak access points are often missed two or three times in a row. */
    static final Duration VISIBLE_FOR = Duration.ofMinutes(1);
    static final Duration KEEP_FOR = Duration.ofHours(1);
    /** Signals averaged for the distance, so that it does not jump with every scan. */
    private static final int DISTANCE_POINTS = 3;

    private static final class Entry {
        private final int number;
        private final Instant firstSeen;
        private final Deque<SignalPoint> signal = new ArrayDeque<>();
        private AccessPoint latest;
        private Instant lastSeen;

        Entry(int number, Instant firstSeen) {
            this.number = number;
            this.firstSeen = firstSeen;
        }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private int lastNumber;

    /** Entries that Windows only repeats from an earlier scan do not count as received again. */
    synchronized void update(Instant time, List<AccessPoint> accessPoints) {
        for (AccessPoint ap : accessPoints) {
            Instant received = ap.received() == null ? time : ap.received();
            Entry entry = entries.computeIfAbsent(ap.bssid(), k -> new Entry(++lastNumber, received));
            entry.latest = ap;
            if (entry.lastSeen == null || received.isAfter(entry.lastSeen)) {
                entry.lastSeen = received;
                entry.signal.addLast(new SignalPoint(received, ap.rssi()));
            }
        }
        Instant oldest = time.minus(KEEP_FOR);
        entries.values().removeIf(e -> e.lastSeen.isBefore(oldest));
        for (Entry entry : entries.values()) {
            while (entry.signal.getFirst().time().isBefore(oldest)) {
                entry.signal.removeFirst();
            }
        }
    }

    /** Access points of the last hour, in the order in which they appeared. */
    synchronized List<WifiContact> contacts(Instant now) {
        return entries.values().stream().map(e -> new WifiContact(e.number, e.latest,
                !e.lastSeen.isBefore(now.minus(VISIBLE_FOR)), e.firstSeen, e.lastSeen, distance(e),
                new ArrayList<>(e.signal))).toList();
    }

    private static double distance(Entry entry) {
        double mean = SignalPoint.latest(new ArrayList<>(entry.signal), DISTANCE_POINTS).stream()
                .mapToInt(SignalPoint::rssi).average().orElse(Double.NaN);
        return Double.isNaN(mean) ? Double.NaN
                : WifiMath.estimateDistance((int) Math.round(mean), entry.latest.frequencyMHz());
    }
}
