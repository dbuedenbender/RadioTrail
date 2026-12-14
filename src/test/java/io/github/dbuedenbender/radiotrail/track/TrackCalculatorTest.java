package io.github.dbuedenbender.radiotrail.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.time.Instant;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrackCalculatorTest {

    private static final long SECOND = 1_000_000_000L;
    private static final double LAT = 50.878;
    private static final double LON = 8.050;
    /** Meters per degree of latitude (spherical model, as in TrackCalculator). */
    private static final double M_PER_DEG = Math.PI * 6_371_008.8 / 180;

    private TrackCalculator calculator;
    private int second;

    @BeforeEach
    void setUp() {
        calculator = new TrackCalculator();
        second = 0;
    }

    /** Fix {@code north}/{@code east} meters from the starting point, each one second after the previous one. */
    private Motion step(double north, double east, double accuracy) {
        second++;
        Fix fix = TestFixes.at(LAT + north / M_PER_DEG,
                LON + east / (M_PER_DEG * Math.cos(Math.toRadians(LAT))), accuracy, Instant.ofEpochSecond(second));
        return calculator.update(fix, second * SECOND);
    }

    @Nested
    class Geometry {

        @Test
        void oneDegreeOfLatitude() {
            assertEquals(111_195, TrackCalculator.distance(50, 8, 51, 8), 50);
        }

        @Test
        void oneDegreeOfLongitudeAtTheEquator() {
            assertEquals(111_195, TrackCalculator.distance(0, 8, 0, 9), 50);
        }

        @Test
        void samePointHasNoDistance() {
            assertEquals(0, TrackCalculator.distance(LAT, LON, LAT, LON), 1e-9);
        }

        @ParameterizedTest
        @CsvSource({"51, 8, 0", "50, 8.01, 90", "49, 8, 180", "50, 7.99, 270"})
        void bearingToCardinalDirections(double lat, double lon, double expected) {
            assertEquals(expected, TrackCalculator.bearing(50, 8, lat, lon), 0.1);
        }
    }

    @Test
    void firstFixStartsTheTrack() {
        Motion m = step(0, 0, 4);

        assertEquals(0, m.distanceMeters());
        assertEquals(1, m.track().size());
        assertTrue(Double.isNaN(m.speedKmh()));
        assertTrue(Double.isNaN(m.headingDegrees()));
    }

    @Test
    void jitterWhileStandingStillIsNotCountedAsDistance() {
        Random random = new Random(42);
        Motion m = step(0, 0, 3);
        for (int i = 0; i < 300; i++) {
            m = step(random.nextGaussian() * 1.2, random.nextGaussian() * 1.2, 3);
        }
        assertEquals(0, m.distanceMeters(), "distance while standing still");
        assertEquals(0, m.speedKmh(), "speed while standing still");
        assertEquals(1, m.track().size());
    }

    @Test
    void walkingIsMeasured() {
        Random random = new Random(7);
        Motion m = step(0, 0, 3);
        for (int i = 1; i <= 60; i++) {
            m = step(i * 1.4 + random.nextGaussian() * 0.5, random.nextGaussian() * 0.5, 3);
        }
        assertEquals(84, m.distanceMeters(), 12, "distance after 60 s at 1.4 m/s");
        assertEquals(5.0, m.speedKmh(), 2.0, "walking speed");
        assertEquals(0, Math.min(m.headingDegrees(), 360 - m.headingDegrees()), 10, "heading north");
    }

    @Test
    void speedAfterStandstillCountsOnlyTheMovement() {
        for (int i = 0; i < 300; i++) {
            step(0, 0, 3);
        }
        step(6, 0, 3);
        Motion m = step(12, 0, 3);
        assertEquals(12, m.distanceMeters(), 0.5);
        // 12 m in the 2 s since the last stationary fix, not spread over the 5 minute standstill
        assertEquals(12.0 / 2 * 3.6, m.speedKmh(), 0.5);
    }

    /**
     * Poor accuracy (threshold 30 m) and walking pace: the averaged anchor must not follow the walker forever,
     * the distance must not lose the part it followed, and the speed must not be overestimated.
     */
    @Test
    void slowWalkFromStandstillWithPoorAccuracy() {
        for (int i = 0; i < 300; i++) {
            step(0, 0, 30);
        }
        Motion m = null;
        double walked = 0;
        for (int i = 1; i <= 120 && (m == null || m.distanceMeters() == 0); i++) {
            walked = i * 1.4;
            m = step(walked, 0, 30);
        }
        assertTrue(m.distanceMeters() > 0, "movement confirmed");
        assertEquals(walked, m.distanceMeters(), 1.0, "distance from the start, not from the averaged anchor");
        assertEquals(1.4 * 3.6, m.speedKmh(), 0.5);
    }

    /** A longer slow walk with poor accuracy: every track point gets the walking speed, and no distance is lost. */
    @Test
    void slowWalkWithPoorAccuracyIsTracked() {
        Motion m = step(0, 0, 30);
        int points = 1;
        for (int i = 1; i <= 300; i++) {
            m = step(i * 1.4, 0, 30);
            if (m.track().size() > points) {
                points = m.track().size();
                assertEquals(1.4 * 3.6, m.speedKmh(), 1.0, "speed at the track point after " + i + " s");
            }
        }
        assertTrue(points > 3, "several track points");
        double lastPoint = m.track().get(m.track().size() - 1)[0];
        assertEquals((lastPoint - LAT) * M_PER_DEG, m.distanceMeters(), 1.0, "distance up to the last track point");
    }

    /** The poller delivers the same fix again while no new one is available; it must not pull the anchor again. */
    @Test
    void repeatedFixDoesNotPullTheAnchor() {
        step(0, 0, 10);
        second++;
        Fix outlier = TestFixes.at(LAT + 4 / M_PER_DEG, LON, 10, Instant.ofEpochSecond(second));
        for (int i = 0; i < 50; i++) {
            calculator.update(outlier, (second + i) * SECOND);
        }
        second += 50;
        // a fix 9 m south of the start is still within 10 m of the anchor: the anchor stayed near the start
        Motion m = step(-6, 0, 10);
        assertEquals(0, m.distanceMeters());
        m = step(-6, 0, 10);
        assertEquals(0, m.distanceMeters(), "no movement detected");
    }

    @Test
    void movementNeedsConfirmationBySecondFix() {
        step(0, 0, 3);
        Motion afterFirst = step(10, 0, 3);
        assertEquals(0, afterFirst.distanceMeters(), "a single jump does not count yet");

        Motion afterSecond = step(12, 0, 3);
        assertEquals(12, afterSecond.distanceMeters(), 0.5);
        assertEquals(2, afterSecond.track().size());
    }

    @Test
    void singleOutlierIsIgnored() {
        step(0, 0, 3);
        step(30, 0, 3);
        Motion m = step(0.5, 0, 3);
        m = step(0, 0.5, 3);
        assertEquals(0, m.distanceMeters());
    }

    @Test
    void jumpsInOppositeDirectionsAreNotConfirmed() {
        step(0, 0, 3);
        step(10, 0, 3);
        Motion m = step(-10, 0, 3);
        assertEquals(0, m.distanceMeters());
    }

    @Test
    void sameFixDeliveredTwiceDoesNotConfirmItself() {
        step(0, 0, 3);
        Fix jump = TestFixes.at(LAT + 20 / M_PER_DEG, LON, 3, Instant.ofEpochSecond(99));
        calculator.update(jump, 2 * SECOND);
        Motion m = calculator.update(jump, 3 * SECOND);
        assertEquals(0, m.distanceMeters());
    }

    @Test
    void poorAccuracyRaisesTheThreshold() {
        step(0, 0, 60);
        step(20, 0, 60);
        Motion m = step(22, 0, 60);
        assertEquals(0, m.distanceMeters(), "20 m movement at +-60 m accuracy is noise");
    }

    @Test
    void resetClearsEverything() {
        step(0, 0, 3);
        step(10, 0, 3);
        step(12, 0, 3);
        Motion m = calculator.reset();

        assertEquals(0, m.distanceMeters());
        assertTrue(m.track().isEmpty());
        assertTrue(Double.isNaN(m.speedKmh()));
        assertTrue(Double.isNaN(m.headingDegrees()));
    }

    @Test
    void trackKeepsAccuracyOfEachPoint() {
        step(0, 0, 3);
        step(10, 0, 4);
        Motion m = step(12, 0, 6);
        assertEquals(6, m.track().get(1)[2]);
    }

    @Test
    void trackIsLimited() {
        step(0, 0, 3);
        Motion m = null;
        for (int i = 1; i <= 10_500; i++) {
            step(i * 10 - 2, 0, 3);
            m = step(i * 10, 0, 3);
        }
        assertTrue(m.track().size() <= 10_000, "track size " + m.track().size());
        assertTrue(m.track().size() > 8_000);
    }

    @Test
    void trackOfASnapshotCannotBeModified() {
        Motion m = step(0, 0, 3);
        assertThrows(UnsupportedOperationException.class, () -> m.track().clear());
    }
}
