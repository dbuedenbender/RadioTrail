package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementSummary.Range;
import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/** Display values for the analysis: statistics, comparison of two measurements and chart points. */
public final class MeasurementPresenter {

    /** More points are not visible in a chart but slow it down. */
    static final int MAX_POINTS = 600;
    private static final int MAX_TICKS = 10;

    /**
     * Values that only the running measurement has.
     *
     * @param distanceMeters since the last reset, even if the oldest samples have already been dropped
     */
    public record Live(Instant startedAt, Duration runtime, Duration firstFix, Duration firstSatelliteFix,
            double distanceMeters) {
    }

    /** Which side is better; NONE if that cannot be said. */
    public enum Better {
        A, B, EQUAL, NONE
    }

    /**
     * Row of the comparison.
     *
     * @param key        text key of the label
     * @param difference states in words which side is better, empty for {@link Better#NONE}
     */
    public record Row(String key, String a, String b, Better better, String difference) {
    }

    private MeasurementPresenter() {
    }

    /** @param live null for an opened recording */
    public static List<Map.Entry<String, String>> statistics(MeasurementSummary m, Live live) {
        List<Map.Entry<String, String>> rows = new ArrayList<>();
        if (live != null) {
            rows.add(Map.entry("stats.start", Ui.dateTime(live.startedAt(), "fmt.dateTime")));
            rows.add(Map.entry("stats.runtime", Ui.duration(live.runtime())));
            rows.add(Map.entry("stats.firstFix", Ui.duration(live.firstFix())));
            rows.add(Map.entry("stats.ttff", live.firstSatelliteFix() == null ? I18n.t("stats.noSatFix")
                    : Ui.duration(live.firstSatelliteFix())));
            rows.add(Map.entry("stats.points", Integer.toString(m.samples())));
        } else {
            rows.add(Map.entry("stats.firstPoint", start(m)));
            rows.add(Map.entry("stats.duration", Ui.duration(m.duration())));
            rows.add(Map.entry("stats.pointsInFile", Integer.toString(m.samples())));
        }
        rows.add(Map.entry("stats.waypoints", Integer.toString(m.waypoints())));
        if (m.samples() == 0) {
            return rows;
        }
        rows.add(Map.entry("stats.sources", sources(m)));
        rows.add(Map.entry("stats.accuracy", range(m.accuracy(), "m")));
        rows.add(Map.entry("stats.hdop", range(m.hdop(), "")));
        rows.add(Map.entry("stats.pdop", range(m.pdop(), "")));
        rows.add(Map.entry("stats.altitude", range(m.altitude(), "m")));
        rows.add(live != null ? Map.entry("stats.distanceSinceReset", distance(live.distanceMeters()))
                : Map.entry("stats.distance", distance(m.distanceMeters())));
        rows.add(Map.entry("stats.speed", speed(m)));
        rows.add(Map.entry("stats.wifi", range(m.wifiRssi(), "dBm")));
        return rows;
    }

    /** Always the same rows in the same order, unknown values as "-". */
    public static List<Row> comparison(MeasurementSummary a, MeasurementSummary b) {
        boolean scatterComparable = a.stationary() && b.stationary();
        return List.of(
                row("stats.firstPoint", start(a), start(b)),
                row("compare.duration", Ui.duration(a.duration()), Ui.duration(b.duration())),
                row("compare.points", Integer.toString(a.samples()), Integer.toString(b.samples())),
                row("compare.accuracy", range(a.accuracy(), "m"), range(b.accuracy(), "m"),
                        a.accuracy().average(), b.accuracy().average(), true, "m"),
                scatter("compare.cep50", a.cep50(), b.cep50(), scatterComparable),
                scatter("compare.drms2", a.drms2(), b.drms2(), scatterComparable),
                row("compare.hdop", range(a.hdop(), ""), range(b.hdop(), ""),
                        a.hdop().average(), b.hdop().average(), true, ""),
                row("compare.altitude", range(a.altitude(), "m"), range(b.altitude(), "m")),
                row("compare.altitudeReference", altitudeReferences(a), altitudeReferences(b)),
                row("compare.distance", distance(a.distanceMeters()), distance(b.distanceMeters())),
                row("compare.speed", speed(a), speed(b)),
                row("compare.wifi", range(a.wifiRssi(), "dBm"), range(b.wifiRssi(), "dBm"),
                        a.wifiRssi().average(), b.wifiRssi().average(), false, "dB"),
                row("compare.accessPoints", range(a.accessPoints(), ""), range(b.accessPoints(), "")));
    }

    private static Row row(String key, String a, String b) {
        return new Row(key, a, b, Better.NONE, "");
    }

    private static Row scatter(String key, double a, double b, boolean comparable) {
        String textA = radius(a);
        String textB = radius(b);
        return comparable ? row(key, textA, textB, a, b, true, "m") : row(key, textA, textB);
    }

    private static String radius(double meters) {
        return meters >= 1000 ? distance(meters) : withUnit(number(meters), "m");
    }

    private static Row row(String key, String textA, String textB, double a, double b, boolean lowerIsBetter,
            String unit) {
        if (Double.isNaN(a) || Double.isNaN(b)) {
            return row(key, textA, textB);
        }
        // rounded like the displayed values, so that the difference matches them
        long tenths = Math.round(b * 10) - Math.round(a * 10);
        if (tenths == 0) {
            return new Row(key, textA, textB, Better.EQUAL, I18n.t("compare.equal"));
        }
        Better better = tenths < 0 == lowerIsBetter ? Better.B : Better.A;
        return new Row(key, textA, textB, better,
                I18n.t("compare.better", better.name(), withUnit(number(Math.abs(tenths) / 10.0), unit)));
    }

    private static String start(MeasurementSummary m) {
        return m.start() == null && m.samples() > 0 ? I18n.t("common.unknown") : Ui.dateTime(m.start(), "fmt.dateTime");
    }

    private static String sources(MeasurementSummary m) {
        Map<String, Integer> byName = new TreeMap<>();
        m.sources().forEach((source, count) -> byName.merge(I18n.t(source.label()), count, Integer::sum));
        int unknown = m.samples() - m.sources().values().stream().mapToInt(Integer::intValue).sum();
        if (unknown > 0) {
            byName.merge(I18n.t("common.unknown"), unknown, Integer::sum);
        }
        return byName.entrySet().stream()
                .map(e -> I18n.format("%s %.0f %%", e.getKey(), 100.0 * e.getValue() / m.samples()))
                .collect(Collectors.joining("  ·  "));
    }

    private static String altitudeReferences(MeasurementSummary m) {
        return m.altitudeReferences().isEmpty() ? "-" : m.altitudeReferences().stream().sorted()
                .map(r -> I18n.t(r.label())).collect(Collectors.joining(", "));
    }

    static String range(Range r, String unit) {
        return !r.known() ? "-"
                : withUnit(number(r.average()) + " / " + number(r.min()) + " / " + number(r.max()), unit);
    }

    private static String speed(MeasurementSummary m) {
        return Double.isNaN(m.maxSpeedKmh()) ? "-"
                : withUnit(number(m.movingAverageKmh()) + " / " + number(m.maxSpeedKmh()), "km/h");
    }

    static String distance(double meters) {
        return Double.isNaN(meters) ? "-"
                : meters < 1000 ? I18n.format("%.0f m", meters) : I18n.format("%.2f km", meters / 1000);
    }

    private static String number(double value) {
        return Double.isNaN(value) ? "-" : I18n.format("%.1f", value);
    }

    private static String withUnit(String text, String unit) {
        return unit.isEmpty() || "-".equals(text) ? text : text + " " + unit;
    }

    /**
     * Thinned out {x, y} points of a chart. Samples without a value are left out before thinning, so that rare values
     * do not disappear; the last value is always included.
     */
    public static List<double[]> points(List<Sample> samples, ToDoubleFunction<Sample> x, ToDoubleFunction<Sample> y) {
        long known = samples.stream().mapToDouble(y).filter(Double::isFinite).count();
        long stride = Math.max(1, Math.ceilDiv(known, (long) MAX_POINTS));
        List<double[]> result = new ArrayList<>();
        long index = 0;
        for (Sample s : samples) {
            double value = y.applyAsDouble(s);
            if (Double.isFinite(value)) {
                if (index % stride == 0 || index == known - 1) {
                    result.add(new double[] {x.applyAsDouble(s), value});
                }
                index++;
            }
        }
        return result;
    }

    /** Points over the minutes since the first sample; empty for a file without times. */
    public static List<double[]> elapsed(List<Sample> samples, boolean live, ToDoubleFunction<Sample> y) {
        if (samples.isEmpty() || !live && !MeasurementSummary.hasTimes(samples)) {
            return List.of();
        }
        return points(samples, minutesSince(samples.getFirst().receivedAt()), y);
    }

    public static ToDoubleFunction<Sample> minutesSince(Instant start) {
        return s -> minutes(Duration.between(start, s.receivedAt()));
    }

    /** Distance from the first sample on. */
    public static ToDoubleFunction<Sample> metersSinceFirst(List<Sample> samples) {
        double start = samples.isEmpty() ? 0 : samples.getFirst().distanceMeters();
        return s -> s.distanceMeters() - start;
    }

    public static double minutes(Duration duration) {
        return duration.toMillis() / 60_000.0;
    }

    /** Every n-th sample, at most {@code max}. */
    public static int stride(int samples, int max) {
        return Math.max(1, Math.ceilDiv(samples, max));
    }

    public static List<Sample> everyNth(List<Sample> samples, int stride) {
        if (stride == 1) {
            return samples;
        }
        List<Sample> result = new ArrayList<>(samples.size() / stride + 1);
        for (int i = 0; i < samples.size(); i += stride) {
            result.add(samples.get(i));
        }
        return result;
    }

    /** Round distance of the axis ticks for a range from 0 to {@code upper}. */
    public static double tickUnit(double upper) {
        double raw = upper / MAX_TICKS;
        double power = Math.pow(10, Math.floor(Math.log10(raw)));
        for (double factor : new double[] {1, 2, 5}) {
            if (factor * power >= raw) {
                return factor * power;
            }
        }
        return 10 * power;
    }
}
