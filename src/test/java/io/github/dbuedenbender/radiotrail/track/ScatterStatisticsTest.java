package io.github.dbuedenbender.radiotrail.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ScatterStatisticsTest {

    private static final double LAT = 50.0;
    private static final double LON = 8.0;
    private static final double M_LAT = 110_540.0;
    private static final double M_LON = 111_320.0 * Math.cos(Math.toRadians(LAT));

    private static Sample at(double north, double east) {
        return new Sample(Instant.EPOCH, TestFixes.at(LAT + north / M_LAT, LON + east / M_LON, 3, Instant.EPOCH),
                0, Double.NaN, -1, Double.NaN);
    }

    @Test
    void lessThanTwoPointsIsInvalid() {
        ScatterStatistics stats = ScatterStatistics.of(List.of(at(0, 0)));
        assertFalse(stats.isValid());
        assertTrue(Double.isNaN(stats.cep50()));
        assertTrue(Double.isNaN(stats.drms2()));
    }

    @Test
    void identicalPointsHaveNoScatter() {
        ScatterStatistics stats = ScatterStatistics.of(List.of(at(0, 0), at(0, 0), at(0, 0)));
        assertTrue(stats.isValid());
        assertEquals(0, stats.cep50(), 1e-6);
        assertEquals(0, stats.drms2(), 1e-6);
    }

    @Test
    void fourPointsOnACircle() {
        ScatterStatistics stats = ScatterStatistics.of(List.of(at(10, 0), at(-10, 0), at(0, 10), at(0, -10)));
        assertEquals(LAT, stats.meanLatitude(), 1e-9);
        assertEquals(LON, stats.meanLongitude(), 1e-9);
        assertEquals(10, stats.cep50(), 0.01);
        assertEquals(20, stats.drms2(), 0.02);
        assertEquals(10, stats.maxRadius(), 0.01);
    }

    @Test
    void cep50IsTheMedianDistance() {
        List<Sample> samples = new ArrayList<>();
        for (int r = 1; r <= 5; r++) {
            samples.add(at(r, 0));
            samples.add(at(-r, 0));
        }
        ScatterStatistics stats = ScatterStatistics.of(samples);
        assertEquals(3, stats.cep50(), 0.01);
        assertEquals(2 * Math.sqrt((1 + 4 + 9 + 16 + 25) / 5.0), stats.drms2(), 0.02);
    }

    @Test
    void localCoordinatesPointNorthAndEast() {
        ScatterStatistics stats = ScatterStatistics.of(List.of(at(10, 0), at(-10, 0), at(0, 20), at(0, -20)));
        assertEquals(10, stats.north()[0], 0.01);
        assertEquals(20, stats.east()[2], 0.01);
    }
}
