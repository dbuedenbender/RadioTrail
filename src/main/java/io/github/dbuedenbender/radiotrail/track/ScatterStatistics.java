package io.github.dbuedenbender.radiotrail.track;

import java.util.Arrays;
import java.util.List;

/**
 * Scatter of positions around their mean in a local east/north coordinate system (meters).
 *
 * @param east   offset of each point from the mean towards the east
 * @param north  offset of each point from the mean towards the north
 * @param cep50  radius containing 50 % of the points (median of the distances)
 * @param drms2  2DRMS: twice the root mean square of the distances (approx. 95 %)
 */
public record ScatterStatistics(int count, double meanLatitude, double meanLongitude,
        double cep50, double drms2, double maxRadius, double[] east, double[] north) {

    public ScatterStatistics {
        east = east.clone();
        north = north.clone();
    }

    @Override
    public double[] east() {
        return east.clone();
    }

    @Override
    public double[] north() {
        return north.clone();
    }

    private static final double METERS_PER_DEG_LAT = 110_540.0;
    private static final double METERS_PER_DEG_LON = 111_320.0;

    public boolean isValid() {
        return count >= 2;
    }

    /** Calculates the scatter; with fewer than two points all metrics are NaN. */
    public static ScatterStatistics of(List<Sample> samples) {
        int n = samples.size();
        if (n < 2) {
            return new ScatterStatistics(n, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    new double[0], new double[0]);
        }
        double meanLat = samples.stream().mapToDouble(s -> s.fix().latitude()).average().orElse(0);
        double meanLon = samples.stream().mapToDouble(s -> s.fix().longitude()).average().orElse(0);
        double cosLat = Math.cos(Math.toRadians(meanLat));
        double[] x = new double[n];
        double[] y = new double[n];
        double[] r = new double[n];
        double sumR2 = 0;
        double maxR = 0;
        for (int i = 0; i < n; i++) {
            x[i] = (samples.get(i).fix().longitude() - meanLon) * METERS_PER_DEG_LON * cosLat;
            y[i] = (samples.get(i).fix().latitude() - meanLat) * METERS_PER_DEG_LAT;
            r[i] = Math.hypot(x[i], y[i]);
            sumR2 += r[i] * r[i];
            maxR = Math.max(maxR, r[i]);
        }
        Arrays.sort(r);
        double cep50 = n % 2 == 1 ? r[n / 2] : (r[n / 2 - 1] + r[n / 2]) / 2;
        return new ScatterStatistics(n, meanLat, meanLon, cep50, 2 * Math.sqrt(sumR2 / n), maxR, x, y);
    }
}
