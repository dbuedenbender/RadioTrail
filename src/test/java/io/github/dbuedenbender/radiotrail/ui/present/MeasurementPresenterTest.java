package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter.Better;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementPresenter.Row;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MeasurementPresenterTest {

    private static final Instant T = Instant.parse("2026-12-16T10:00:00Z");
    private static final double NAN = Double.NaN;
    private final Locale original = I18n.locale();

    @BeforeEach
    void english() {
        I18n.use(Locale.ENGLISH);
    }

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private static Sample sample(int second, double accuracy, double rssi, double distance) {
        Instant time = T.plusSeconds(second);
        return new Sample(time, TestFixes.at(50 + second * 1e-5, 8, accuracy, time), distance, NAN, -1, rssi);
    }

    private static MeasurementSummary summary(Sample... samples) {
        return MeasurementSummary.of(new Recording("x", List.of(samples), List.of()), false);
    }

    private static Map<String, Row> compare(MeasurementSummary a, MeasurementSummary b) {
        return MeasurementPresenter.comparison(a, b).stream().collect(Collectors.toMap(Row::key, r -> r));
    }

    @Test
    void summarizesOnlyKnownValues() {
        MeasurementSummary m = summary(sample(0, 4, -50, 0), sample(60, NAN, NAN, 5), sample(90, 8, -70, 9));
        assertEquals(new MeasurementSummary.Range(6, 4, 8), m.accuracy());
        assertEquals(new MeasurementSummary.Range(-60, -70, -50), m.wifiRssi());
        assertFalse(m.hdop().known());
        assertFalse(m.accessPoints().known());
        assertEquals(T, m.start());
        assertEquals(Duration.ofSeconds(90), m.duration());
        assertTrue(m.stationary());
    }

    @Test
    void lowerAccuracyAndHigherSignalAreBetter() {
        Map<String, Row> rows = compare(summary(sample(0, 4, -70, 0), sample(1, 4, -70, 0)),
                summary(sample(0, 5.5, -60, 0), sample(1, 5.5, -60, 0)));
        assertEquals(Better.A, rows.get("compare.accuracy").better());
        assertEquals("A better by 1.5 m", rows.get("compare.accuracy").difference());
        assertEquals(Better.B, rows.get("compare.wifi").better());
        assertEquals("B better by 10.0 dB", rows.get("compare.wifi").difference());
        assertEquals(Better.EQUAL, rows.get("compare.cep50").better());
        assertEquals(Better.NONE, rows.get("compare.hdop").better());
        assertEquals("", rows.get("compare.hdop").difference());
    }

    @Test
    void scatterIsNotRatedIfOneMeasurementMoved() {
        MeasurementSummary still = summary(sample(0, 4, NAN, 0), sample(1, 4, NAN, 0));
        Row row = compare(still, summary(sample(0, 4, NAN, 0), sample(100, 4, NAN, 111))).get("compare.cep50");
        assertEquals(Better.NONE, row.better());
        assertFalse(row.b().equals("-"));
    }

    @Test
    void differenceMatchesTheDisplayedValues() {
        Row row = compare(summary(sample(0, 4.04, NAN, 0)), summary(sample(0, 3.96, NAN, 0))).get("compare.accuracy");
        assertEquals(Better.EQUAL, row.better());
        assertEquals("equal", row.difference());
    }

    @Test
    void nothingShowsNaN() {
        Fix bare = Fix.of(50, 8, NAN, NAN, NAN, null, null, NAN, NAN, null, NAN, NAN, NAN, NAN, NAN);
        MeasurementSummary empty = MeasurementSummary.of(new Recording("w", List.of(),
                List.of(new Waypoint(T, 50, 8, NAN, "n"))), false);
        MeasurementSummary unknown = summary(new Sample(T, bare, 0, NAN, -1, NAN));
        assertNull(unknown.start());
        assertNotNull(MeasurementSummary.of(new Recording("l", List.of(new Sample(T, bare, 0, NAN, -1, NAN)),
                List.of()), true).start());
        for (MeasurementSummary m : List.of(empty, unknown)) {
            String text = MeasurementPresenter.statistics(m, null).toString() + MeasurementPresenter.comparison(m, m)
                    + MeasurementPresenter.statistics(m, new MeasurementPresenter.Live(null, null, null, null, NAN));
            assertFalse(text.contains("NaN") || text.contains("null"), text);
        }
    }

    @Test
    void openedRecordingHasNoRowsOfTheRunningMeasurement() {
        MeasurementSummary m = summary(sample(0, 4, -50, 0), sample(60, 4, -50, 0));
        Map<String, String> rows = MeasurementPresenter.statistics(m, null).stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        assertFalse(rows.containsKey("stats.ttff") || rows.containsKey("stats.runtime"));
        assertEquals("1 min 00 s", rows.get("stats.duration"));
        assertEquals("unknown 100 %", rows.get("stats.sources"));
        assertEquals("-50.0 / -50.0 / -50.0 dBm", rows.get("stats.wifi"));
    }

    @Test
    void distanceBeforeTheFirstPointDoesNotCount() {
        MeasurementSummary m = summary(sample(0, 4, NAN, 5000), sample(60, 4, NAN, 5012));
        assertEquals(12, m.distanceMeters());
        assertTrue(m.stationary());
        assertEquals("12 m", compare(m, m).get("compare.distance").a());
        assertEquals("12 m", value(m, null, "stats.distance"));
        assertEquals("5.01 km", value(m, new MeasurementPresenter.Live(T, null, null, null, 5012), "stats.distanceSinceReset"));

        List<Sample> samples = List.of(sample(0, 4, NAN, 5000), sample(60, 4, NAN, 5012));
        assertEquals(12, MeasurementPresenter.metersSinceFirst(samples).applyAsDouble(samples.getLast()));
    }

    @Test
    void decreasingDistanceIsUnknown() {
        MeasurementSummary joined = summary(sample(0, 4, NAN, 5000), sample(60, 4, NAN, 10));
        assertEquals("-", value(joined, null, "stats.distance"));
        assertFalse(joined.stationary());
    }

    @Test
    void appStartAndFirstPointAreDifferentRows() {
        MeasurementSummary m = summary(sample(3600, 4, NAN, 0));
        MeasurementPresenter.Live live = new MeasurementPresenter.Live(T, null, null, null, 0);
        assertFalse(value(m, live, "stats.start").equals(value(m, null, "stats.firstPoint")));
        assertEquals(value(m, null, "stats.firstPoint"), compare(m, m).get("stats.firstPoint").a());
        assertNull(value(m, null, "stats.start"));
    }

    private static String value(MeasurementSummary m, MeasurementPresenter.Live live, String key) {
        return MeasurementPresenter.statistics(m, live).stream().filter(e -> e.getKey().equals(key))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    @Test
    void chartPointsAreThinnedOutWithoutLosingRareValuesOrTheEnd() {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            samples.add(sample(i, 5, i % 1000 == 7 ? -50 : NAN, 0));
        }
        assertEquals(10, MeasurementPresenter.elapsed(samples, false, Sample::wifiRssi).size());
        List<double[]> accuracy = MeasurementPresenter.elapsed(samples, false, s -> s.fix().errorRadiusMeters());
        assertTrue(accuracy.size() <= MeasurementPresenter.MAX_POINTS + 1, "points: " + accuracy.size());
        assertEquals(9_999 / 60.0, accuracy.getLast()[0], 1e-9);
        assertEquals(0, accuracy.getFirst()[0]);
    }

    @Test
    void thinsOutSamples() {
        assertEquals(1, MeasurementPresenter.stride(0, 100));
        assertEquals(1, MeasurementPresenter.stride(100, 100));
        assertEquals(2, MeasurementPresenter.stride(101, 100));
        List<Sample> samples = List.of(sample(0, 1, 0, 0), sample(1, 1, 0, 0), sample(2, 1, 0, 0));
        assertEquals(List.of(samples.get(0), samples.get(2)), MeasurementPresenter.everyNth(samples, 2));
    }

    @Test
    void ticksAreRoundAndFew() {
        assertEquals(0.1, MeasurementPresenter.tickUnit(1), 1e-9);
        assertEquals(2, MeasurementPresenter.tickUnit(11), 1e-9);
        assertEquals(500, MeasurementPresenter.tickUnit(4200), 1e-9);
    }
}
