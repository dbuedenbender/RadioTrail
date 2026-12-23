package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.track.Sample;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Combines consecutive samples that were taken at the same place, so that a standstill does not clutter the map.
 * A place has the mean of its samples as its value. Can be continued with every new sample.
 */
public final class TrackPlaces {

    /** Places of a running measurement; beyond that the oldest are dropped. */
    private static final int MAX_LIVE_PLACES = 10_000;
    private static final double MIN_MOVE_M = 5.0;
    /** A movement up to this multiple of the threshold only counts once the next sample has not returned. */
    private static final double UNCONFIRMED = 3.0;
    /** A sample whose error radius is below this share of the anchor's determines the position of the place anew. */
    private static final double MORE_PRECISE = 0.5;
    private static final double METERS_PER_DEGREE = 111_195;

    private final TrackColouring colouring;
    private final int maxPlaces;
    private final List<double[]> points = new ArrayList<>();
    private int generation;
    /** Last sample taken over from the history. */
    private Sample last;
    /** Sample that determines the position of the current place: the first or a much more precise one. */
    private Sample anchor;
    private Sample pending;
    private double sum;
    private int known;
    private int count;

    public TrackPlaces(TrackColouring colouring) {
        this(colouring, MAX_LIVE_PLACES);
    }

    TrackPlaces(TrackColouring colouring, int maxPlaces) {
        this.colouring = colouring;
        this.maxPlaces = maxPlaces;
    }

    /** All places of a complete measurement. */
    static List<double[]> of(List<Sample> samples, TrackColouring colouring) {
        TrackPlaces places = new TrackPlaces(colouring, Integer.MAX_VALUE);
        samples.forEach(places::add);
        if (places.pending != null) {
            places.begin(places.pending);
        }
        return places.points;
    }

    /** Places as [lat, lon, value]; NaN if most of the samples have no value. Only the last one can still change. */
    public List<double[]> points() {
        return Collections.unmodifiableList(points);
    }

    /** Changes when the places have not only been continued, i.e. after a reset or when old ones were dropped. */
    public int generation() {
        return generation;
    }

    /** Takes over the samples added since the last call; starts again if the history was reset. */
    public void update(List<Sample> history) {
        int from = history.size();
        while (from > 0 && history.get(from - 1) != last) {
            from--;
        }
        if (from == 0 && last != null) {
            clear();
        }
        for (Sample sample : history.subList(from, history.size())) {
            add(sample);
            last = sample;
        }
    }

    private void clear() {
        points.clear();
        last = null;
        anchor = null;
        pending = null;
        generation++;
    }

    private void add(Sample sample) {
        if (anchor == null) {
            begin(sample);
            return;
        }
        if (pending != null) {
            Sample moved = pending;
            pending = null;
            if (distance(anchor, sample) < threshold(anchor, sample)) {
                // The position returned, so it was noise; the signal was measured here all the same
                count(moved);
            } else {
                begin(moved);
            }
        }
        double distance = distance(anchor, sample);
        double threshold = threshold(anchor, sample);
        if (distance < threshold) {
            if (sample.fix().errorRadiusMeters() < MORE_PRECISE * anchor.fix().errorRadiusMeters()) {
                locate(sample);
            } else {
                count(sample);
            }
        } else if (distance < UNCONFIRMED * threshold) {
            pending = sample;
        } else {
            begin(sample);
        }
    }

    private void begin(Sample sample) {
        if (points.size() >= maxPlaces) {
            // In one block, because the map has to redraw the whole track
            points.subList(0, Math.max(1, maxPlaces / 5)).clear();
            generation++;
        }
        points.add(new double[3]);
        locate(sample);
    }

    /**
     * Sets the position of the current place. If the anchor were kept when a much more precise sample arrives,
     * everything within half the radius of a coarse first fix (easily kilometres) would be one place. The values
     * so far no longer count then, because they can come from anywhere in that radius.
     */
    private void locate(Sample sample) {
        anchor = sample;
        sum = 0;
        known = 0;
        count = 0;
        double[] point = points.getLast();
        point[0] = sample.fix().latitude();
        point[1] = sample.fix().longitude();
        count(sample);
    }

    private void count(Sample sample) {
        double value = colouring.value(sample);
        count++;
        if (!Double.isNaN(value)) {
            sum += value;
            known++;
        }
        points.getLast()[2] = mean(sum, known, count);
    }

    /** Unknown if most values are missing: a short connection must not hide that there was usually none. */
    static double mean(double sum, int known, int count) {
        return known > 0 && 2 * known >= count ? sum / known : Double.NaN;
    }

    private static double threshold(Sample a, Sample b) {
        double uncertainty = 0.5 * (a.fix().errorRadiusMeters() + b.fix().errorRadiusMeters());
        return Double.isNaN(uncertainty) ? MIN_MOVE_M : Math.max(MIN_MOVE_M, uncertainty);
    }

    private static double distance(Sample a, Sample b) {
        Fix from = a.fix();
        Fix to = b.fix();
        double[] offset = offsetMeters(from.latitude(), from.longitude(), to.latitude(), to.longitude());
        return Math.hypot(offset[0], offset[1]);
    }

    /** Offset to the east and north; the flat approximation is sufficient for thresholds and tolerances. */
    static double[] offsetMeters(double fromLat, double fromLon, double lat, double lon) {
        return new double[] {
            (lon - fromLon) * METERS_PER_DEGREE * Math.cos(Math.toRadians((fromLat + lat) / 2)),
            (lat - fromLat) * METERS_PER_DEGREE};
    }
}
