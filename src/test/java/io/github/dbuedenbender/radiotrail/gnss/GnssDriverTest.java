package io.github.dbuedenbender.radiotrail.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

/** Recreates GNSS_EVENT with GNSS_FIXDATA in the x64 layout from gnssdriver.h and checks the parsing. */
class GnssDriverTest {

    private static final int F = GnssDriver.EVENT_DATA_OFFSET;
    private static final int BASIC = F + 32;
    private static final int ACCURACY = F + 80;
    private static final int SATELLITE = F + 144;

    private static ByteBuffer event(int details) {
        ByteBuffer b = ByteBuffer.allocate(GnssDriver.EVENT_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, 528 + 2208);
        b.putInt(8, GnssDriver.EVENT_FIX_AVAILABLE);
        b.putInt(F, 2208);
        b.putInt(F + 20, 1);      // IsFinalFix
        b.putInt(F + 24, 0);      // STATUS_SUCCESS
        b.putInt(F + 28, details);
        b.putInt(BASIC, 48);
        b.putDouble(BASIC + 8, 50.889701);
        b.putDouble(BASIC + 16, 7.872665);
        b.putInt(ACCURACY, 64);
        b.putInt(ACCURACY + 8, 4);
        b.putFloat(ACCURACY + 52, 1.6f);
        b.putFloat(ACCURACY + 56, 0.9f);
        b.putFloat(ACCURACY + 60, 1.3f);
        b.putInt(SATELLITE, 2064);
        return b;
    }

    private static void satellite(ByteBuffer b, int index, int id, boolean used, double elevation, double azimuth,
            double snr) {
        int s = SATELLITE + 16 + index * 32;
        b.putInt(s, id);
        b.putInt(s + 4, used ? 1 : 0);
        b.putDouble(s + 8, elevation);
        b.putDouble(s + 16, azimuth);
        b.putDouble(s + 24, snr);
        b.putInt(SATELLITE + 8, index + 1);
    }

    @Test
    void parsesPositionAccuracyAndSatellites() {
        ByteBuffer b = event(0x7);
        satellite(b, 0, 5, true, 62.0, 141.5, 44.0);
        satellite(b, 1, 70, false, 12.0, 300.0, 0.0);
        satellite(b, 2, 311, true, 35.0, 80.0, 38.5);
        GnssDriver.ParsedFix fix = GnssDriver.parse(b.array());
        assertTrue(fix.isFinal());
        assertEquals(50.889701, fix.latitude(), 1e-9);
        assertEquals(7.872665, fix.longitude(), 1e-9);
        assertEquals(4.0, fix.accuracyMeters());
        assertEquals(0.9, fix.hdop(), 1e-6);
        assertEquals(3, fix.satellites().size());
        Satellite gps = fix.satellites().get(0);
        assertEquals(new Satellite(5, Satellite.GPS, true, 62.0, 141.5, 44.0), gps);
        assertEquals(Satellite.GLONASS, fix.satellites().get(1).constellation());
        assertFalse(fix.satellites().get(1).used());
        assertEquals(Satellite.GALILEO, fix.satellites().get(2).constellation());
    }

    @Test
    void parsesAltitudeMotionAndErrorEllipse() {
        ByteBuffer b = event(0x7);
        b.putDouble(BASIC + 24, 312.5);
        b.putDouble(BASIC + 32, 1.4);
        b.putDouble(BASIC + 40, 270.0);
        b.putInt(ACCURACY + 12, 6);
        b.putInt(ACCURACY + 16, 3);
        b.putInt(ACCURACY + 20, 45);
        FixDetails d = GnssDriver.parse(b.array()).details();
        assertEquals(new FixDetails(null, 312.5, 1.4, 270.0, 6, 3, 45), d);

        // FixTimeStamp: FILETIME directly after FixSessionID, 2026-11-11T09:00:00Z
        b.putLong(F + 12, 116_444_736_000_000_000L + 1_794_387_600L * 10_000_000L + 5_000_000L);
        assertEquals(java.time.Instant.parse("2026-11-11T09:00:00.500Z"), GnssDriver.parse(b.array()).details().time());
        b.putLong(F + 12, 116_444_736_000_000_000L);
        assertNull(GnssDriver.parse(b.array()).details().time(), "1970 is not a measured value");
        b.putLong(F + 12, 0);

        b.putDouble(BASIC + 24, Double.NaN);
        b.putDouble(BASIC + 40, 400.0);
        b.putInt(ACCURACY + 12, 0);
        d = GnssDriver.parse(b.array()).details();
        assertTrue(Double.isNaN(d.altitude()));
        assertTrue(Double.isNaN(d.heading()));
        assertTrue(Double.isNaN(d.errorMajor()));
        assertTrue(Double.isNaN(d.errorAngle()), "no orientation without semi-axis");
    }

    @Test
    void orbitFollowsSystemAndBeidouNumber() {
        assertEquals(Orbit.MEO, Orbit.of(new Satellite(5, Satellite.GPS, true, 40, 100, 42)));
        assertEquals(Orbit.GEO, Orbit.of(new Satellite(528, Satellite.SBAS, false, 0, 101, 0)));
        assertEquals(Orbit.GEO, Orbit.of(new Satellite(202, Satellite.BEIDOU, false, 1, 105, 0)));
        assertEquals(Orbit.IGSO, Orbit.of(new Satellite(208, Satellite.BEIDOU, false, 2, 70, 0)));
        assertEquals(Orbit.MEO, Orbit.of(new Satellite(423, Satellite.BEIDOU, true, 27, 51, 25)));
        assertEquals(Orbit.UNKNOWN, Orbit.of(new Satellite(256, Satellite.BEIDOU, false, 18, 83, 0)));
        assertEquals(Orbit.UNKNOWN, Orbit.of(new Satellite(194, Satellite.QZSS, false, 18, 83, 0)));
    }

    @Test
    void detailBitsDecideWhatIsRead() {
        ByteBuffer b = event(0x4);
        satellite(b, 0, 5, true, 62.0, 141.5, 44.0);
        GnssDriver.ParsedFix fix = GnssDriver.parse(b.array());
        assertTrue(Double.isNaN(fix.latitude()));
        assertTrue(Double.isNaN(fix.hdop()));
        assertEquals(1, fix.satellites().size());
    }

    @Test
    void invalidAnglesAndCountsAreTamed() {
        ByteBuffer b = event(0x7);
        satellite(b, 0, 9, false, -5.0, Double.NaN, Double.POSITIVE_INFINITY);
        b.putInt(SATELLITE + 8, 1000); // nonsensical count is capped at 64
        GnssDriver.ParsedFix fix = GnssDriver.parse(b.array());
        assertEquals(64, fix.satellites().size());
        Satellite s = fix.satellites().get(0);
        assertTrue(Double.isNaN(s.elevation()));
        assertFalse(s.hasPosition());
        assertEquals(0.0, s.snr());
    }

    /** The driver reports 0/0 also for satellites it already receives (seen with G29, SNR 25). */
    @Test
    void zeroElevationAndAzimuthIsNoPositionEvenWithSignal() {
        assertFalse(new Satellite(29, Satellite.GPS, false, 0, 0, 25).hasPosition());
        assertFalse(new Satellite(29, Satellite.GPS, false, 0, 0, 0).hasPosition());
        assertTrue(new Satellite(29, Satellite.GPS, false, 0, 1, 25).hasPosition(), "on the horizon in the north-east");
        assertTrue(new Satellite(29, Satellite.GPS, false, 5, 0, 25).hasPosition(), "low in the north");
    }

    @Test
    void otherEventsAreIgnored() {
        ByteBuffer b = event(0x7);
        b.putInt(8, 3); // GNSS_Event_Error
        assertNull(GnssDriver.parse(b.array()));
        assertNull(GnssDriver.parse(new byte[100]));
    }

    @Test
    void failedFixKeepsSatellites() {
        ByteBuffer b = event(0x7);
        b.putInt(F + 24, 0xC0000001); // error status: position invalid
        satellite(b, 0, 5, false, 62.0, 141.5, 21.0);
        GnssDriver.ParsedFix fix = GnssDriver.parse(b.array());
        assertTrue(Double.isNaN(fix.latitude()));
        assertEquals(1, fix.satellites().size());
    }

    @Test
    void constellationsByNumber() {
        assertEquals(Satellite.GPS, Satellite.constellationOf(32));
        assertEquals(Satellite.SBAS, Satellite.constellationOf(33));
        assertEquals(Satellite.SBAS, Satellite.constellationOf(123));
        assertEquals(Satellite.GLONASS, Satellite.constellationOf(65));
        assertEquals(Satellite.QZSS, Satellite.constellationOf(194));
        assertEquals(Satellite.BEIDOU, Satellite.constellationOf(205));
        assertEquals(Satellite.BEIDOU, Satellite.constellationOf(420));
        assertEquals(Satellite.GALILEO, Satellite.constellationOf(336));
        assertEquals(Satellite.NAVIC, Satellite.constellationOf(514));
        assertEquals(Satellite.OTHER, Satellite.constellationOf(519));
        assertEquals(Satellite.SBAS, Satellite.constellationOf(520));
        assertEquals(Satellite.SBAS, Satellite.constellationOf(558));
        assertEquals(Satellite.OTHER, Satellite.constellationOf(559));
        assertEquals(Satellite.OTHER, Satellite.constellationOf(0));
    }

    @Test
    void sessionParamSizeMatchesSdk() {
        // 6 ULONG + Reserved[9] + FixLevelOfDetails + Union[268] + Unused[256]
        assertEquals(6 * 4 + 9 * 4 + 4 + 268 + 256, GnssDriver.FIXSESSION_PARAM_SIZE);
    }
}
