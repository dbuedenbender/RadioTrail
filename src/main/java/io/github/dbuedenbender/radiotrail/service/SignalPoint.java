package io.github.dbuedenbender.radiotrail.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Smoothed signal strength of a device or access point at one scan pass. */
public record SignalPoint(Instant time, int rssi) {

    /** Older values say nothing about the present, e.g. those from before a standby. */
    private static final Duration RECENT = Duration.ofSeconds(30);

    /**
     * The latest values up to 30 s before the last one, for a mean that belongs together.
     *
     * @param signal oldest first
     * @param max    maximum number of values
     */
    public static List<SignalPoint> latest(List<SignalPoint> signal, int max) {
        if (signal.isEmpty()) {
            return List.of();
        }
        Instant oldest = signal.getLast().time().minus(RECENT);
        return signal.reversed().stream().limit(max).filter(p -> !p.time().isBefore(oldest)).toList();
    }
}
