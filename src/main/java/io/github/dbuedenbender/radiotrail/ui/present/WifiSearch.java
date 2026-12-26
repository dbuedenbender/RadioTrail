package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.present.LiveSignal.Trend;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * "Warmer/colder" for finding an access point. Unlike Bluetooth there is only one value per scan, so the trend compares
 * the latest value with those before and follows a movement only after 10 to 20 seconds.
 */
public final class WifiSearch {

    /** Single values vary by a few dB even at rest. */
    static final double TREND_DB = 4;
    /** The latest scan; there is one every 10 s, the access point in use may deliver values in between. */
    private static final Duration RECENT = Duration.ofSeconds(8);
    private static final Duration BEFORE = Duration.ofSeconds(23);
    /** Up to 15 s are normal: a scan every 10 s, read 5 s later. More means that one was missed. */
    private static final long LOST_SECONDS = 20;

    /**
     * @param trend      UNKNOWN until there are enough scans, or if the access point is no longer received
     * @param diffDb     change of the mean, NaN with an unknown trend
     * @param ageSeconds since the latest value
     * @param lost       nothing received in the latest scans
     * @param best       strongest value since the search began, null without one
     * @param bestNow    the laptop is at the best spot: the latest value is the strongest and it is not getting colder
     */
    public record State(Trend trend, double diffDb, long ageSeconds, boolean lost, SignalPoint best, boolean bestNow) {
    }

    private WifiSearch() {
    }

    /** @param signal oldest first, not empty */
    public static State evaluate(List<SignalPoint> signal, Instant searchStart, Instant now) {
        SignalPoint latest = signal.getLast();
        long age = Math.max(0, Duration.between(latest.time(), now).getSeconds());
        SignalPoint best = signal.stream().filter(p -> !p.time().isBefore(searchStart))
                .max(Comparator.comparingInt(SignalPoint::rssi).thenComparing(SignalPoint::time)).orElse(null);
        boolean bestNow = latest.equals(best);
        if (age > LOST_SECONDS) {
            return new State(Trend.UNKNOWN, Double.NaN, age, true, best, false);
        }
        Instant split = latest.time().minus(RECENT);
        // only values since the start, as for the best one
        Instant window = latest.time().minus(BEFORE);
        Instant oldest = window.isBefore(searchStart) ? searchStart : window;
        double recent = signal.stream().filter(p -> p.time().isAfter(split) && !p.time().isBefore(searchStart))
                .mapToInt(SignalPoint::rssi).average().orElse(Double.NaN);
        double before = signal.stream().filter(p -> !p.time().isAfter(split) && !p.time().isBefore(oldest))
                .mapToInt(SignalPoint::rssi).average().orElse(Double.NaN);
        double diff = recent - before;
        Trend trend = Double.isNaN(diff) ? Trend.UNKNOWN : diff >= TREND_DB ? Trend.WARMER
                : diff <= -TREND_DB ? Trend.COLDER : Trend.SAME;
        return new State(trend, diff, age, false, best, bestNow && trend != Trend.COLDER);
    }
}
