package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.ScatterStatistics;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Key figures of a measurement, independent of the language. Takes noticeable time for very long recordings.
 *
 * @param start            time of the first sample, null if there is none or the file contains no times
 * @param duration         from the first to the last sample, null as for {@code start}
 * @param sources          number of samples per known position source
 * @param distanceMeters   distance covered from the first to the last sample, NaN without samples
 * @param movingAverageKmh average of the speeds from {@value #MOVING_KMH} km/h, NaN if there are none
 * @param stationary       almost no distance covered, so that the scatter describes the receiver and not the way
 */
public record MeasurementSummary(Instant start, Duration duration, int samples, int waypoints,
        Map<PositionSource, Integer> sources, Range accuracy, Range hdop, Range pdop, Range altitude,
        Set<AltitudeReference> altitudeReferences, Range wifiRssi, Range accessPoints, double cep50, double drms2,
        double distanceMeters, double movingAverageKmh, double maxSpeedKmh, boolean stationary) {

    static final double MOVING_KMH = 1.0;
    /** A few metres of distance can come from corrections of the position alone. */
    public static final double STATIONARY_METERS = 20.0;

    /** Average, minimum and maximum of the known values; all NaN if there are none. */
    public record Range(double average, double min, double max) {

        static Range of(List<Sample> samples, ToDoubleFunction<Sample> value) {
            var s = samples.stream().mapToDouble(value).filter(Double::isFinite).summaryStatistics();
            return s.getCount() == 0 ? new Range(Double.NaN, Double.NaN, Double.NaN)
                    : new Range(s.getAverage(), s.getMin(), s.getMax());
        }

        public boolean known() {
            return !Double.isNaN(average);
        }
    }

    public MeasurementSummary {
        sources = Collections.unmodifiableMap(new EnumMap<>(sources));
        altitudeReferences = Set.copyOf(altitudeReferences);
    }

    /** @param live the running measurement, whose reception times are always known */
    public static MeasurementSummary of(Recording recording, boolean live) {
        List<Sample> samples = recording.samples();
        boolean timed = !samples.isEmpty() && (live || hasTimes(samples));
        Map<PositionSource, Integer> sources = new EnumMap<>(PositionSource.class);
        Set<AltitudeReference> references = EnumSet.noneOf(AltitudeReference.class);
        for (Sample s : samples) {
            if (s.fix().positionSource() != null) {
                sources.merge(s.fix().positionSource(), 1, Integer::sum);
            }
            if (s.fix().hasAltitude() && s.fix().altitudeReference() != null) {
                references.add(s.fix().altitudeReference());
            }
        }
        ScatterStatistics scatter = ScatterStatistics.of(samples);
        double distance = distance(samples);
        return new MeasurementSummary(
                timed ? samples.getFirst().receivedAt() : null,
                timed ? Duration.between(samples.getFirst().receivedAt(), samples.getLast().receivedAt()) : null,
                samples.size(), recording.waypoints().size(), sources,
                Range.of(samples, s -> s.fix().errorRadiusMeters()),
                Range.of(samples, s -> s.fix().hdop()),
                Range.of(samples, s -> s.fix().pdop()),
                Range.of(samples, s -> s.fix().altitude()), references,
                Range.of(samples, Sample::wifiRssi),
                Range.of(samples, s -> s.wifiAccessPoints() < 0 ? Double.NaN : s.wifiAccessPoints()),
                scatter.cep50(), scatter.drms2(), distance,
                Range.of(samples, s -> s.speedKmh() >= MOVING_KMH ? s.speedKmh() : Double.NaN).average(),
                Range.of(samples, Sample::speedKmh).max(),
                distance <= STATIONARY_METERS);
    }

    /** The samples count the distance from the last reset on, which can be long before the first of them. */
    private static double distance(List<Sample> samples) {
        double distance = samples.isEmpty() ? Double.NaN
                : samples.getLast().distanceMeters() - samples.getFirst().distanceMeters();
        return distance < 0 ? Double.NaN : distance;
    }

    /** False for files without any time; the import then gives all samples the same one. */
    public static boolean hasTimes(List<Sample> samples) {
        return samples.stream().anyMatch(s -> s.fix().timestamp() != null);
    }
}
