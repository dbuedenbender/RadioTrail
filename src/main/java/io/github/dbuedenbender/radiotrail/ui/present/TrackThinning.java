package io.github.dbuedenbender.radiotrail.ui.present;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Reduces a long track to a number of points that the map can draw. Like Douglas-Peucker, but a point is also kept
 * where the colour changes.
 */
final class TrackThinning {

    /** Tolerances of the first attempt; doubled until the track is short enough. */
    private static final double TOLERANCE_M = 1.0;
    private static final double TOLERANCE_SCALE = 0.05;
    /** The track is divided into blocks, because the effort can grow with the square of the length. */
    private static final int BLOCK = 1000;

    private TrackThinning() {
    }

    /**
     * @param points [lat, lon, value]; the value belongs to the line that ends at the point
     * @param scale  position of a value on the colour scale (range of about 1)
     * @return at most {@code max} points, each with the mean value of the line it stands for
     */
    static List<double[]> thin(List<double[]> points, DoubleUnaryOperator scale, int max) {
        if (points.size() <= max) {
            return points;
        }
        double[] scaled = points.stream().mapToDouble(p -> scale.applyAsDouble(p[2])).toArray();
        int block = Math.max(BLOCK, 4 * (points.size() / max));
        List<double[]> result = points;
        for (double factor = 1; result.size() > max; factor *= 2) {
            result = pass(points, scaled, factor, block);
        }
        return result;
    }

    private static List<double[]> pass(List<double[]> points, double[] scaled, double factor, int block) {
        List<double[]> result = new ArrayList<>();
        result.add(points.getFirst());
        Deque<int[]> open = new ArrayDeque<>();
        int last = points.size() - 1;
        for (int start = 0; start < last; start += block) {
            open.push(new int[] {start, Math.min(last, start + block)});
            while (!open.isEmpty()) {
                int[] line = open.pop();
                int split = split(points, scaled, line[0], line[1], factor);
                if (split < 0) {
                    result.add(end(points, line[0], line[1]));
                } else {
                    open.push(new int[] {split, line[1]});
                    open.push(new int[] {line[0], split});
                }
            }
        }
        return result;
    }

    /**
     * Point at which the line between two points has to be divided, -1 if it represents all points in between: the
     * point farthest from the line or, if the colour deviates more, the point where it changes most.
     */
    private static int split(List<double[]> points, double[] scaled, int from, int to, double factor) {
        if (to - from < 2) {
            return -1;
        }
        double mean = 0;
        for (int i = from + 1; i <= to; i++) {
            mean += scaled[i] / (to - from);
        }
        double[] start = points.get(from);
        double[] end = points.get(to);
        double[] line = TrackPlaces.offsetMeters(start[0], start[1], end[0], end[1]);
        double worstShape = 0;
        double worstColour = 0;
        double sum = 0;
        double largestSum = 0;
        int farthest = from + 1;
        int change = from + 1;
        for (int i = from + 1; i < to; i++) {
            double[] p = points.get(i);
            double distance = distanceToLine(TrackPlaces.offsetMeters(start[0], start[1], p[0], p[1]), line);
            if (distance > worstShape) {
                worstShape = distance;
                farthest = i;
            }
            worstColour = Math.max(worstColour, Math.abs(scaled[i] - mean));
            // The sum of the deviations is largest where values above the mean end and those below begin
            sum += scaled[i] - mean;
            if (Math.abs(sum) > largestSum) {
                largestSum = Math.abs(sum);
                change = i;
            }
        }
        double shape = worstShape / (TOLERANCE_M * factor);
        double colour = Math.max(worstColour, Math.abs(scaled[to] - mean)) / (TOLERANCE_SCALE * factor);
        if (Math.max(shape, colour) <= 1) {
            return -1;
        }
        return shape >= colour ? farthest : change;
    }

    private static double distanceToLine(double[] point, double[] line) {
        double square = line[0] * line[0] + line[1] * line[1];
        double share = square == 0 ? 0 : Math.clamp((point[0] * line[0] + point[1] * line[1]) / square, 0.0, 1.0);
        return Math.hypot(point[0] - share * line[0], point[1] - share * line[1]);
    }

    private static double[] end(List<double[]> points, int from, int to) {
        double sum = 0;
        int known = 0;
        for (double[] p : points.subList(from + 1, to + 1)) {
            if (!Double.isNaN(p[2])) {
                sum += p[2];
                known++;
            }
        }
        double[] end = points.get(to);
        return new double[] {end[0], end[1], TrackPlaces.mean(sum, known, to - from)};
    }
}
