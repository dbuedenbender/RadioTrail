package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService.RssiSample;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Evaluation of the live signal for tracking down a BLE device ("warmer/colder"): mean of the last
 * seconds, trend compared with the seconds before, distance, packet rate and the points for the chart.
 * Pure calculation logic without display.
 */
public final class LiveSignal {

    public enum Trend {
        WARMER, COLDER, SAME, UNKNOWN
    }

    /**
     * @param rssi        mean of the last 2 s in dBm, NaN if nothing arrived
     * @param trend       comparison of the last 3 s with the 3 s before
     * @param diffDb      difference of these two means
     * @param distance    estimated distance for the mean in m, NaN without signal
     * @param perSecond   packets per second (mean of the last 10 s)
     * @param lostSeconds seconds since the last packet if none is arriving; -1 = never one, null = running
     */
    public record State(double rssi, Trend trend, double diffDb, double distance, double perSecond, Long lostSeconds) {
    }

    /** A single value in the chart: seconds before now (negative) and RSSI. */
    public record Point(double seconds, int rssi) {
    }

    /** From this change of the mean on, the signal counts as stronger or weaker. */
    static final double TREND_DB = 3.0;
    private static final double PATH_LOSS_TIMES_TEN = 25;
    /** Width of the smoothing kernel: about 1.5 s has full effect, after 3 s the influence is almost gone. */
    static final double SIGMA_SECONDS = 1.5;
    /** Grid spacing of the smoothed curve. */
    static final double STEP_SECONDS = 0.25;
    /** Further than this many kernel widths from the nearest reading: gap instead of invented values. */
    private static final double MAX_GAP_SIGMAS = 2.0;
    /** Outlier limit of the robustness weights (Tukey biweight), in multiples of the mean deviation. */
    private static final double ROBUST_C = 6.0;

    private LiveSignal() {
    }

    /**
     * @param deviceRssi     smoothed RSSI from the device list
     * @param deviceDistance distance estimate from the device list (for the same calibration)
     */
    public static State evaluate(List<RssiSample> samples, Instant now, double deviceRssi, double deviceDistance) {
        double recent = mean(samples, now, 0, 2);
        double perSecond = samples.stream().filter(s -> s.time().isAfter(now.minusSeconds(10))).count() / 10.0;
        if (Double.isNaN(recent)) {
            RssiSample last = samples.isEmpty() ? null : samples.get(samples.size() - 1);
            long lost = last == null ? -1 : Duration.between(last.time(), now).getSeconds();
            return new State(Double.NaN, Trend.UNKNOWN, Double.NaN, Double.NaN, perSecond, lost);
        }
        double now3 = mean(samples, now, 0, 3);
        double before = mean(samples, now, 3, 6);
        Trend trend = Trend.UNKNOWN;
        double diff = Double.NaN;
        if (!Double.isNaN(before)) {
            diff = now3 - before;
            trend = diff >= TREND_DB ? Trend.WARMER : diff <= -TREND_DB ? Trend.COLDER : Trend.SAME;
        }
        return new State(recent, trend, diff, distance(recent, deviceRssi, deviceDistance), perSecond, null);
    }

    /** Single values of the last {@code windowSeconds}, oldest first. */
    public static List<Point> points(List<RssiSample> samples, Instant now, long windowSeconds) {
        List<Point> points = new ArrayList<>();
        for (RssiSample s : samples) {
            double seconds = seconds(s, now);
            if (seconds >= -windowSeconds && seconds <= 0) {
                points.add(new Point(seconds, s.rssi()));
            }
        }
        return points;
    }

    /**
     * Smoothed curve of the last {@code windowSeconds} on a grid of {@link #STEP_SECONDS}: time-weighted
     * mean with a Gaussian kernel, independent of the packet rate. A second pass down-weights values that lie far
     * off the curve; single drops caused by shadowing thus barely pull it down.
     *
     * @return {seconds before now, dBm}; dBm is NaN where nothing was received for too long (gap)
     */
    public static List<double[]> smoothed(List<RssiSample> samples, Instant now, long windowSeconds) {
        // also values shortly before the window, so the curve is not one-sided at the left edge
        double reach = 3 * SIGMA_SECONDS;
        List<Point> points = points(samples, now, (long) Math.ceil(windowSeconds + reach));
        int n = points.size();
        double[] t = new double[n];
        double[] v = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = points.get(i).seconds();
            v[i] = points.get(i).rssi();
        }
        double[] robust = new double[n];
        java.util.Arrays.fill(robust, 1.0);
        if (n >= 3) {
            double[] residual = new double[n];
            for (int i = 0; i < n; i++) {
                residual[i] = Math.abs(v[i] - kernelMean(t, v, robust, t[i])[0]);
            }
            double scale = median(residual);
            if (scale > 0) {
                for (int i = 0; i < n; i++) {
                    double u = residual[i] / (ROBUST_C * scale);
                    robust[i] = u >= 1 ? 0 : (1 - u * u) * (1 - u * u);
                }
            }
        }
        List<double[]> curve = new ArrayList<>();
        int steps = (int) Math.round(windowSeconds / STEP_SECONDS);
        for (int k = -steps; k <= 0; k++) {
            double at = k * STEP_SECONDS;
            double[] mean = kernelMean(t, v, robust, at);
            curve.add(new double[] {at, mean[1] < MAX_GAP_SIGMAS * SIGMA_SECONDS ? mean[0] : Double.NaN});
        }
        return curve;
    }

    /** @return {weighted mean around {@code at} (NaN without values), distance to the nearest reading in s} */
    private static double[] kernelMean(double[] t, double[] v, double[] robust, double at) {
        double sum = 0;
        double weights = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < t.length; i++) {
            double d = t[i] - at;
            nearest = Math.min(nearest, Math.abs(d));
            if (Math.abs(d) > 3 * SIGMA_SECONDS) {
                continue;
            }
            double w = Math.exp(-0.5 * (d / SIGMA_SECONDS) * (d / SIGMA_SECONDS)) * robust[i];
            sum += w * v[i];
            weights += w;
        }
        return new double[] {weights > 1e-9 ? sum / weights : Double.NaN, nearest};
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
    }

    private static double seconds(RssiSample s, Instant now) {
        return -Duration.between(s.time(), now).toMillis() / 1000.0;
    }

    /**
     * Distance for the current mean with the same calibration as in the table:
     * the estimate d = 10^((P1m - RSSI) / 25) is solved for P1m and recalculated with the live RSSI.
     */
    static double distance(double rssi, double deviceRssi, double deviceDistance) {
        double p1m = deviceRssi + PATH_LOSS_TIMES_TEN * Math.log10(Math.max(1e-6, deviceDistance));
        return Math.pow(10, (p1m - rssi) / PATH_LOSS_TIMES_TEN);
    }

    /** Mean of the values that arrived between {@code fromSeconds} and {@code toSeconds} before {@code now}. */
    static double mean(List<RssiSample> samples, Instant now, int fromSeconds, int toSeconds) {
        Instant newest = now.minusSeconds(fromSeconds);
        Instant oldest = now.minusSeconds(toSeconds);
        double sum = 0;
        int n = 0;
        for (RssiSample s : samples) {
            if (!s.time().isBefore(oldest) && s.time().isBefore(newest.plusMillis(1))) {
                sum += s.rssi();
                n++;
            }
        }
        return n == 0 ? Double.NaN : sum / n;
    }
}
