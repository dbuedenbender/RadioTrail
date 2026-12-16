package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.ui.widgets.Ui;
import io.github.dbuedenbender.radiotrail.ui.present.PositionTexts;
import io.github.dbuedenbender.radiotrail.ui.widgets.Styles;
import io.github.dbuedenbender.radiotrail.ui.widgets.DopScale;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.TestMotions;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FormattingTest {

    private final Locale original = I18n.locale();

    @BeforeEach
    void german() {
        I18n.use(Locale.GERMAN);
    }

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private static Fix withSpeedAndHeading(double speedMps, double heading) {
        return TestFixes.full(50, 8, 4, Double.NaN, Double.NaN, Instant.EPOCH, AltitudeReference.UNSPECIFIED,
                speedMps, heading, PositionSource.SATELLITE, Double.NaN, Double.NaN, Double.NaN);
    }

    @Test
    void distance() {
        assertEquals("-", PositionTexts.formatDistance(null));
        assertEquals("523 m", PositionTexts.formatDistance(TestMotions.of(0, 0, 523.4)));
        assertEquals("1,53 km", PositionTexts.formatDistance(TestMotions.of(0, 0, 1534)));
        I18n.use(Locale.ENGLISH);
        assertEquals("1.53 km", PositionTexts.formatDistance(TestMotions.of(0, 0, 1534)));
    }

    @Test
    void speedPrefersTheSensor() {
        assertEquals("7,2 km/h (Sensor)", PositionTexts.formatSpeed(withSpeedAndHeading(2, 0), null));
        assertEquals("4,5 km/h (berechnet)",
                PositionTexts.formatSpeed(TestFixes.at(50, 8, 4, Instant.EPOCH), TestMotions.of(4.5, 0, 0)));
        assertEquals("-", PositionTexts.formatSpeed(null, null));
        I18n.use(Locale.ENGLISH);
        assertEquals("7.2 km/h (sensor)", PositionTexts.formatSpeed(withSpeedAndHeading(2, 0), null));
    }

    @ParameterizedTest
    @CsvSource({"0, N", "44, NO", "90, O", "135, SO", "180, S", "225, SW", "270, W", "315, NW", "350, N"})
    void headingShowsCompassDirection(double degrees, String direction) {
        String text = PositionTexts.formatHeading(withSpeedAndHeading(1, degrees), null);
        assertEquals(String.format("%.0f° %s (Sensor)", degrees, direction), text);
    }

    @Test
    void headingDirectionsAreTranslated() {
        I18n.use(Locale.ENGLISH);
        assertEquals("90° E (sensor)", PositionTexts.formatHeading(withSpeedAndHeading(1, 90), null));
        assertEquals("135° SE (calculated)",
                PositionTexts.formatHeading(TestFixes.at(50, 8, 4, Instant.EPOCH), TestMotions.of(1, 135, 0)));
    }

    @Test
    void dop() {
        Fix fix = TestFixes.full(50, 8, 4, Double.NaN, Double.NaN, Instant.EPOCH, AltitudeReference.UNSPECIFIED,
                Double.NaN, Double.NaN, PositionSource.SATELLITE, 2.04, 1.5, Double.NaN);
        assertEquals("P 2,0 / H 1,5 / V -", PositionTexts.formatDop(fix));
        assertEquals("-", PositionTexts.formatDop(TestFixes.at(50, 8, 4, Instant.EPOCH)));
        assertEquals("-", PositionTexts.formatDop(null));
        assertEquals("P 1,0 / H 0,8 / V 0,7 / G 1,2 / T 0,6",
                PositionTexts.formatDop(TestFixes.withAllDops(1, 0.8, 0.7, 1.2, 0.6)));
        assertEquals(2.04, PositionTexts.qualityDop(fix));
    }

    @Test
    void qualityDopFallsBackToHdop() {
        Fix fix = TestFixes.full(50, 8, 4, Double.NaN, Double.NaN, Instant.EPOCH, AltitudeReference.UNSPECIFIED,
                Double.NaN, Double.NaN, PositionSource.SATELLITE, Double.NaN, 1.7, 1.1);
        assertEquals(1.7, PositionTexts.qualityDop(fix));
        assertTrue(Double.isNaN(PositionTexts.qualityDop(null)));
    }

    @Test
    void altitude() {
        assertEquals("nicht verfügbar", PositionTexts.formatAltitude(TestFixes.at(50, 8, 4, Instant.EPOCH)));
        assertEquals("300,5 m ± 8 m (Geoid (NN))", PositionTexts.formatAltitude(TestFixes.satellite(50, 8, Instant.EPOCH)));
        Fix noError = TestFixes.full(50, 8, 4, 120.25, Double.NaN, Instant.EPOCH, AltitudeReference.ELLIPSOID,
                Double.NaN, Double.NaN, null, Double.NaN, Double.NaN, Double.NaN);
        assertEquals("120,3 m (WGS84-Ellipsoid)", PositionTexts.formatAltitude(noError));
    }

    @Test
    void timestampShowsAgeOnlyWhenOlderThanOneSecond() {
        assertEquals("-", PositionTexts.formatTimestamp(null, Instant.now()));
        String fresh = PositionTexts.formatTimestamp(TestFixes.at(50, 8, 4, Instant.now()), Instant.now());
        assertFalse(fresh.contains("vor"), fresh);
        assertTrue(fresh.contains("(UTC"), fresh);
        String old = PositionTexts.formatTimestamp(TestFixes.at(50, 8, 4, Instant.now().minusSeconds(30)), Instant.now());
        assertTrue(old.matches(".*, vor 3\\d s"), old);
    }

    @Test
    void durations() {
        assertEquals("-", Ui.duration(null));
        assertEquals("12,3 s", Ui.duration(Duration.ofMillis(12_340)));
        assertEquals("2 min 05 s", Ui.duration(Duration.ofSeconds(125)));
        assertEquals("2 h 05 min 03 s", Ui.duration(Duration.ofSeconds(2 * 3600 + 5 * 60 + 3)));
    }

    @Test
    void sourceColours() {
        assertEquals("satellite", Styles.sourceKind(PositionSource.SATELLITE));
        assertEquals("wifi", Styles.sourceKind(PositionSource.WIFI));
        assertEquals("other", Styles.sourceKind(PositionSource.IP_ADDRESS));
        assertEquals("other", Styles.sourceKind(null));
    }

    @Test
    void dopScaleIsLogarithmic() {
        assertEquals(1.0, DopScale.position(1), 1e-9);
        assertEquals(1.0, DopScale.position(0.5), 1e-9);
        assertEquals(0.0, DopScale.position(20), 1e-9);
        assertEquals(0.0, DopScale.position(99), 1e-9);
        assertEquals(0.46, DopScale.position(5), 0.01);
        assertTrue(DopScale.position(2) > DopScale.position(3));
    }
}
