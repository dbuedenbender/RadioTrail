package io.github.dbuedenbender.radiotrail.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.gnss.SatelliteTracker.Cell;
import io.github.dbuedenbender.radiotrail.gnss.SatelliteTracker.Stats;
import io.github.dbuedenbender.radiotrail.gnss.SatelliteTracker.Trend;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SatelliteTrackerTest {

    private static final Instant START = Instant.parse("2026-11-11T09:00:00Z");

    private static Satellite sat(int id, double elevation, double azimuth, double snr) {
        return new Satellite(id, Satellite.constellationOf(id), snr > 0, elevation, azimuth, snr);
    }

    @Test
    void trendNeedsTwoMinutesAndOneDegree() {
        SatelliteTracker tracker = new SatelliteTracker();
        tracker.add(START, List.of(sat(5, 40, 100, 30), sat(6, 40, 100, 30), sat(7, 40.2, 100, 30)));
        tracker.add(START.plusSeconds(60), List.of(sat(5, 41, 100, 30)));
        assertEquals(Trend.UNKNOWN, tracker.stats().get(5).trend(), "one minute is not enough");

        tracker.add(START.plusSeconds(180), List.of(sat(5, 42, 100, 30), sat(6, 38.5, 100, 30), sat(7, 40.6, 100, 30)));
        assertEquals(Trend.RISING, tracker.stats().get(5).trend());
        assertEquals(Trend.SETTING, tracker.stats().get(6).trend());
        assertEquals(Trend.STEADY, tracker.stats().get(7).trend());
    }

    /** Past its highest point the satellite is setting, although it is still higher than ten minutes ago. */
    @Test
    void trendFollowsTheLastTwoMinutesAroundTheHighestPoint() {
        SatelliteTracker tracker = new SatelliteTracker();
        double[] elevations = {70, 74, 77, 78, 77, 75, 73};
        for (int i = 0; i < elevations.length; i++) {
            tracker.add(START.plusSeconds(60L * i), List.of(sat(5, elevations[i], 100, 30)));
        }
        assertEquals(Trend.SETTING, tracker.stats().get(5).trend());
    }

    @Test
    void snrStatisticsIgnoreSamplesWithoutSignal() {
        SatelliteTracker tracker = new SatelliteTracker();
        tracker.add(START, List.of(sat(5, 40, 100, 30), sat(9, 40, 100, 0)));
        tracker.add(START.plusSeconds(10), List.of(sat(5, 40, 100, 0)));
        tracker.add(START.plusSeconds(20), List.of(sat(5, 40, 100, 20)));
        Stats stats = tracker.stats().get(5);
        assertEquals(25, stats.meanSnr(), 1e-9);
        assertEquals(20, stats.minSnr(), 1e-9);
        assertTrue(Double.isNaN(tracker.stats().get(9).meanSnr()));
    }

    @Test
    void pointsAreThinnedAndExpire() {
        SatelliteTracker tracker = new SatelliteTracker();
        tracker.add(START, List.of(sat(5, 40, 100, 10)));
        tracker.add(START.plusSeconds(1), List.of(sat(5, 40, 100, 50)));
        assertEquals(10, tracker.stats().get(5).meanSnr(), 1e-9, "values on a 5 s grid");

        tracker.add(START.plusSeconds(11 * 60), List.of(sat(6, 40, 100, 30)));
        assertFalse(tracker.stats().containsKey(5), "forgotten after 10 minutes without a report");
    }

    @Test
    void maskCountsObservationsPerSkyCell() {
        SatelliteTracker tracker = new SatelliteTracker();
        tracker.add(START, List.of(sat(5, 45, 100, 30), sat(6, 49, 104, 0), sat(7, 90, 359.9, 30),
                sat(8, Double.NaN, 10, 30)));
        Cell[][] mask = tracker.mask();
        assertEquals(new Cell(2, 1), mask[6][4]);
        assertEquals(0.5, mask[6][4].share(), 1e-9);
        assertEquals(new Cell(1, 1), mask[23][8], "zenith lands in the top cell");
        assertEquals(new Cell(0, 0), mask[0][0], "no count without position");
        assertTrue(Double.isNaN(mask[0][0].share()));

        tracker.resetMask();
        assertEquals(new Cell(0, 0), tracker.mask()[6][4]);
    }
}
