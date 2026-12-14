package io.github.dbuedenbender.radiotrail.time;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Clock that follows the timestamps of the GNSS fixes and keeps running on the monotonic system clock between fixes.
 * <p>
 * Every timestamp arrives late by an unknown, varying latency (chip, driver, Windows). The delay is never
 * negative, so the fix with the smallest delay within the last minute is taken as the best reference. A fixed
 * residual offset remains; without a pulse per second (PPS) it cannot be determined.
 * <p>
 * A single timestamp that is ahead of time (e.g. before the leap second correction) would look like the fix with
 * the smallest delay. Therefore only fixes whose offset is at most {@link #MAX_SPREAD} above the median count.
 * Thread-safe.
 */
public final class GnssClock {

    /** About one minute at one fix per second. */
    static final int WINDOW = 60;
    /** How long the clock is still considered synchronized after the last fix. */
    static final Duration HOLDOVER = Duration.ofMinutes(5);
    /** Largest plausible difference between delays; anything more counts as an outlier. */
    static final Duration MAX_SPREAD = Duration.ofMillis(500);

    private record Sample(long offsetNanos, long arrivalNanos) {
    }

    private final Deque<Sample> samples = new ArrayDeque<>();
    private Instant lastFix;

    /**
     * @param gnssTime     timestamp of the fix (UTC)
     * @param arrivalNanos {@link System#nanoTime()} when the fix arrived
     */
    public synchronized void update(Instant gnssTime, long arrivalNanos) {
        samples.addLast(new Sample(epochNanos(gnssTime) - arrivalNanos, arrivalNanos));
        while (samples.size() > WINDOW) {
            samples.removeFirst();
        }
        lastFix = gnssTime;
    }

    /**
     * GNSS time at the instant {@code nanos} ({@link System#nanoTime()}).
     *
     * @return null as long as no fix has arrived or the last one is too old
     */
    public synchronized Instant now(long nanos) {
        if (samples.isEmpty() || nanos - samples.getLast().arrivalNanos() > HOLDOVER.toNanos()) {
            return null;
        }
        long[] offsets = samples.stream().mapToLong(Sample::offsetNanos).sorted().toArray();
        long limit = offsets[(offsets.length - 1) / 2] + MAX_SPREAD.toNanos();
        long best = Long.MIN_VALUE;
        for (long offset : offsets) {
            if (offset <= limit) {
                best = Math.max(best, offset);
            }
        }
        long epochNanos = best + nanos;
        return Instant.ofEpochSecond(Math.floorDiv(epochNanos, 1_000_000_000L), Math.floorMod(epochNanos, 1_000_000_000L));
    }

    /** Timestamp of the last fix, null before the first one. */
    public synchronized Instant lastFix() {
        return lastFix;
    }

    private static long epochNanos(Instant t) {
        return t.getEpochSecond() * 1_000_000_000L + t.getNano();
    }
}
