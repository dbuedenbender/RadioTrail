package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Device type, beacon flag and calibration from the advertisement content. */
class DeviceKindTest {

    private static Locale original;

    @BeforeAll
    static void english() {
        original = I18n.locale();
        I18n.use(Locale.ENGLISH);
    }

    @AfterAll
    static void restore() {
        I18n.use(original);
    }

    /** AD structure [length][type][data]. */
    private static byte[] ad(int type, int... data) {
        byte[] b = new byte[data.length + 2];
        b[0] = (byte) (data.length + 1);
        b[1] = (byte) type;
        for (int i = 0; i < data.length; i++) {
            b[i + 2] = (byte) data[i];
        }
        return b;
    }

    private static Advertisement parse(byte[]... structures) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] s : structures) {
            out.writeBytes(s);
        }
        return Advertisement.parse(out.toByteArray());
    }

    private static Advertisement service(int uuid) {
        return parse(ad(Advertisement.AD_UUID16_COMPLETE, uuid & 0xFF, uuid >> 8));
    }

    private static String kind(Advertisement a) {
        return a.kind() == null ? null : I18n.t(a.kind());
    }

    @Test
    void appleTypes() {
        assertEquals("Apple AirDrop", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x05))));
        assertEquals("Apple AirPods", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x07))));
        assertEquals("Apple AirPlay", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x09))));
        assertEquals("Apple Handoff", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x0C))));
        assertEquals("Apple Nearby", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x10))));
        assertEquals("Apple", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x01))));
        assertFalse(parse(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0, 0x10)).beacon(), "Nearby is a phone, not a tracker");
    }

    @Test
    void trackersByService() {
        assertEquals("Tile", kind(service(0xFEED)));
        assertEquals("Tile", kind(service(0xFEEC)));
        assertEquals("Samsung SmartTag", kind(service(0xFD5A)));
        assertTrue(service(0xFD59).beacon());
        assertTrue(service(0xFEEC).beacon());
        assertEquals("Google Fast Pair", kind(service(0xFE2C)));
        assertFalse(service(0xFE2C).beacon());
        assertEquals("Exposure Notification (contact tracing)", kind(service(0xFD6F)));
    }

    @Test
    void genericServices() {
        assertEquals("Input device (HID)", kind(service(0x1812)));
        assertEquals("Heart rate monitor", kind(service(0x180D)));
        assertEquals("Environmental sensor", kind(service(0x181A)));
    }

    @Test
    void eddystoneTypeFollowsTheIdentifyingFrame() {
        assertEquals("Eddystone-URL", kind(parse(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x10, 0xEB, 0x01, 'x'))));
        assertEquals("Eddystone-EID", kind(parse(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x30, 0xEB, 1, 2))));
        Advertisement tlm = parse(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x20, 0x00));
        assertEquals("Eddystone-TLM", kind(tlm));
        assertTrue(tlm.beacon());
        assertEquals(Advertisement.DEFAULT_POWER_AT_1M, tlm.powerAt1m(), "TLM carries no calibration");
        Advertisement url = parse(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x10, 0xEE, 0x01, 'x'));
        assertEquals(-18 - 41, url.powerAt1m(), "power at 0 m minus the loss to 1 m");
    }

    @Test
    void altBeaconIsCalibrated() {
        int[] d = new int[26];
        d[0] = 0x18;
        d[1] = 0x01;
        d[2] = 0xBE;
        d[3] = 0xAC;
        d[24] = -65 & 0xFF;
        Advertisement a = parse(ad(Advertisement.AD_MANUFACTURER, d));
        assertEquals("AltBeacon", kind(a));
        assertTrue(a.beacon());
        assertEquals(-65, a.powerAt1m());
    }

    @Test
    void microsoftCdpTypes() {
        assertEquals("Microsoft CDP: Windows laptop", I18n.t(Advertisement.cdpDeviceType(15)));
        assertEquals("Microsoft CDP: iPhone", I18n.t(Advertisement.cdpDeviceType(6)));
        assertEquals("Microsoft CDP", I18n.t(Advertisement.cdpDeviceType(31)));
        assertEquals("Microsoft CDP", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x06, 0x00, 0x01))));
        assertEquals("Microsoft", kind(parse(ad(Advertisement.AD_MANUFACTURER, 0x06, 0x00, 0x09))));
    }

    @Test
    void appearanceCategories() {
        assertEquals("Phone", kind(parse(ad(Advertisement.AD_APPEARANCE, 0x40, 0x00))));
        assertEquals("Watch", kind(parse(ad(Advertisement.AD_APPEARANCE, 0xC0, 0x00))));
        assertEquals("Tag / key finder", kind(parse(ad(Advertisement.AD_APPEARANCE, 0x00, 0x02))));
        assertEquals("Audio device", kind(parse(ad(Advertisement.AD_APPEARANCE, 0x40, 0x08))));
        assertEquals(null, kind(parse(ad(Advertisement.AD_APPEARANCE, 0x00, 0x00))));
    }

    @Test
    void uuid32AndMergeKeepTheCompleteName() {
        Advertisement a = parse(ad(Advertisement.AD_UUID32_COMPLETE, 0x78, 0x56, 0x34, 0x12),
                ad(Advertisement.AD_NAME_COMPLETE, 'L', 'a', 'm', 'p'));
        assertEquals("12345678", a.services());
        Advertisement scanResponse = parse(ad(Advertisement.AD_NAME_SHORT, 'L', 'a'), ad(Advertisement.AD_TX_POWER, 0xF8),
                ad(Advertisement.AD_APPEARANCE, 0x80, 0x00));
        a.merge(scanResponse);
        assertEquals("Lamp", a.name);
        assertEquals(-8, a.txPower);
        assertEquals("Computer", kind(a));
    }

    /** Seen in the field: an iBeacon announcing +11 dBm at 1 m, which put it 10 km away. */
    @Test
    void implausibleCalibrationFallsBackToTheDefault() {
        int[] d = new int[25];
        d[0] = 0x4C;
        d[2] = 0x02;
        d[3] = 0x15;
        d[24] = 11;
        Advertisement a = parse(ad(Advertisement.AD_MANUFACTURER, d));
        assertEquals("iBeacon", kind(a));
        assertEquals(Advertisement.DEFAULT_POWER_AT_1M, a.powerAt1m());
        assertEquals(Advertisement.DEFAULT_POWER_AT_1M,
                parse(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x10, 0x30, 0x01, 'x')).powerAt1m(),
                "Eddystone +48 dBm at 0 m");
    }

    @Test
    void windowsPlaceholderIsNoLevel() {
        assertFalse(BluetoothScanner.measured(BluetoothScanner.RSSI_UNKNOWN));
        assertTrue(BluetoothScanner.measured(-126));
        assertTrue(BluetoothScanner.measured(-40));
    }
}
