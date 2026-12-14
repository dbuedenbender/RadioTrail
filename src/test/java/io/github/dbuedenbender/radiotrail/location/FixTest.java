package io.github.dbuedenbender.radiotrail.location;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class FixTest {

    @Test
    void shortConstructorUsesEllipsoidAndLeavesOptionalValuesEmpty() {
        Fix fix = new Fix(50.1, 8.2, 5, 301.0, 9, Instant.EPOCH);

        assertEquals(50.1, fix.latitude());
        assertEquals(8.2, fix.longitude());
        assertEquals(5, fix.errorRadiusMeters());
        assertEquals(AltitudeReference.ELLIPSOID, fix.altitudeReference());
        assertNull(fix.positionSource());
        assertTrue(Double.isNaN(fix.speedMps()));
        assertTrue(Double.isNaN(fix.headingDegrees()));
        assertTrue(Double.isNaN(fix.pdop()));
        assertTrue(fix.hasAltitude());
    }

    @Test
    void altitudeIsOptional() {
        assertFalse(TestFixes.at(50, 8, 5, Instant.EPOCH).hasAltitude());
    }

    @Test
    void fullConstructorKeepsAllValues() {
        Instant t = Instant.parse("2026-10-28T08:00:00Z");
        Fix fix = TestFixes.full(1, 2, 3, 4, 5, t, AltitudeReference.GEOID, 6, 7, PositionSource.WIFI, 8, 9, 10);

        assertEquals(t, fix.timestamp());
        assertEquals(4, fix.altitude());
        assertEquals(5, fix.altitudeErrorMeters());
        assertEquals(AltitudeReference.GEOID, fix.altitudeReference());
        assertEquals(6, fix.speedMps());
        assertEquals(7, fix.headingDegrees());
        assertEquals(PositionSource.WIFI, fix.positionSource());
        assertEquals(8, fix.pdop());
        assertEquals(9, fix.hdop());
        assertEquals(10, fix.vdop());
    }
}
