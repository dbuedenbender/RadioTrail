package io.github.dbuedenbender.radiotrail.gnss;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers the recent history per satellite (for trend and SNR statistics) and collects in which
 * sky cells satellites were received (obstruction profile). Thread-safe.
 */
public final class SatelliteTracker {

    public enum Trend {
        RISING, SETTING, STEADY, UNKNOWN
    }

    /**
     * Metrics of a satellite over the time window.
     *
     * @param trend   change of elevation above the horizon
     * @param meanSnr mean of the values with signal in dB-Hz, NaN without signal
     * @param minSnr  smallest value with signal in dB-Hz, NaN without signal
     */
    public record Stats(Trend trend, double meanSnr, double minSnr) {

        public static final Stats NONE = new Stats(Trend.UNKNOWN, Double.NaN, Double.NaN);
    }

    /** A sky cell: how often a satellite was there and how often it was received at the time. */
    public record Cell(int observed, int received) {

        /** Share of observations with signal, NaN without observation. */
        public double share() {
            return observed == 0 ? Double.NaN : (double) received / observed;
        }
    }

    public static final int AZIMUTH_STEP = 15;
    public static final int ELEVATION_STEP = 10;
    private static final int AZIMUTH_CELLS = 360 / AZIMUTH_STEP;
    private static final int ELEVATION_CELLS = 90 / ELEVATION_STEP;

    static final Duration WINDOW = Duration.ofMinutes(10);
    /** Spacing of the stored points; the driver data arrives about once per second. */
    static final Duration SPACING = Duration.ofSeconds(5);
    /** The elevation change is only meaningful from this time span on. */
    static final Duration TREND_SPAN = Duration.ofMinutes(2);
    static final double TREND_DEGREES = 1.0;

    private record Point(Instant time, double elevation, double snr) {
    }

    private final Map<Integer, Deque<Point>> points = new HashMap<>();
    private final int[][][] mask = new int[AZIMUTH_CELLS][ELEVATION_CELLS][2];

    public synchronized void add(Instant time, List<Satellite> satellites) {
        for (Satellite s : satellites) {
            Deque<Point> list = points.computeIfAbsent(s.id(), k -> new ArrayDeque<>());
            if (list.isEmpty() || !time.isBefore(list.getLast().time().plus(SPACING))) {
                // el=0/az=0 is the driver's "position unknown" placeholder and must not count for the trend
                list.addLast(new Point(time, s.hasPosition() ? s.elevation() : Double.NaN, s.snr()));
            }
            if (s.hasPosition()) {
                int azimuth = (int) (s.azimuth() / AZIMUTH_STEP) % AZIMUTH_CELLS;
                int elevation = Math.min(ELEVATION_CELLS - 1, (int) (s.elevation() / ELEVATION_STEP));
                mask[azimuth][elevation][0]++;
                if (s.snr() > 0) {
                    mask[azimuth][elevation][1]++;
                }
            }
        }
        Instant oldest = time.minus(WINDOW);
        for (Deque<Point> list : points.values()) {
            while (!list.isEmpty() && list.getFirst().time().isBefore(oldest)) {
                list.removeFirst();
            }
        }
        points.values().removeIf(Deque::isEmpty);
    }

    /** Metrics per satellite number over the last ten minutes. */
    public synchronized Map<Integer, Stats> stats() {
        Map<Integer, Stats> result = new HashMap<>();
        points.forEach((id, list) -> result.put(id, stats(list)));
        return result;
    }

    private static Stats stats(Deque<Point> list) {
        double sum = 0;
        double min = Double.NaN;
        int n = 0;
        List<Point> positions = new ArrayList<>();
        for (Point p : list) {
            if (p.snr() > 0) {
                sum += p.snr();
                min = Double.isNaN(min) ? p.snr() : Math.min(min, p.snr());
                n++;
            }
            if (!Double.isNaN(p.elevation())) {
                positions.add(p);
            }
        }
        return new Stats(trend(positions), n == 0 ? Double.NaN : sum / n, min);
    }

    /**
     * Direction over the last {@link #TREND_SPAN}, not over the whole window: a satellite that passed its highest
     * point a few minutes ago is setting now, even if it is still higher than ten minutes ago.
     */
    private static Trend trend(List<Point> positions) {
        if (positions.isEmpty()) {
            return Trend.UNKNOWN;
        }
        Point last = positions.getLast();
        Instant limit = last.time().minus(TREND_SPAN);
        Point reference = null;
        for (Point p : positions) {
            if (!p.time().isAfter(limit)) {
                reference = p;
            }
        }
        if (reference == null) {
            return Trend.UNKNOWN;
        }
        double diff = last.elevation() - reference.elevation();
        return diff >= TREND_DEGREES ? Trend.RISING : diff <= -TREND_DEGREES ? Trend.SETTING : Trend.STEADY;
    }

    /**
     * Obstruction profile: [azimuth in {@link #AZIMUTH_STEP}-degree cells][elevation in {@link #ELEVATION_STEP}-degree cells].
     */
    public synchronized Cell[][] mask() {
        Cell[][] result = new Cell[AZIMUTH_CELLS][ELEVATION_CELLS];
        for (int a = 0; a < AZIMUTH_CELLS; a++) {
            for (int e = 0; e < ELEVATION_CELLS; e++) {
                result[a][e] = new Cell(mask[a][e][0], mask[a][e][1]);
            }
        }
        return result;
    }

    /** Discards the obstruction profile, e.g. after a change of location. */
    public synchronized void resetMask() {
        for (int[][] column : mask) {
            for (int[] cell : column) {
                cell[0] = 0;
                cell[1] = 0;
            }
        }
    }
}
