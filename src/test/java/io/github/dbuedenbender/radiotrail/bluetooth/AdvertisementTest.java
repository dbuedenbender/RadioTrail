package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AdvertisementTest {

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

    private static byte[] packet(byte[]... structures) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] s : structures) {
            out.writeBytes(s);
        }
        return out.toByteArray();
    }

    private static int[] iBeacon(int measuredPower) {
        int[] d = new int[2 + 2 + 16 + 2 + 2 + 1];
        d[0] = 0x4C; // Apple
        d[1] = 0x00;
        d[2] = 0x02;
        d[3] = 0x15;
        d[d.length - 1] = measuredPower & 0xFF;
        return d;
    }

    @Test
    void parsesNameTxPowerAndServices() {
        Advertisement a = Advertisement.parse(packet(
                ad(Advertisement.AD_FLAGS, 0x06),
                ad(Advertisement.AD_NAME_COMPLETE, 'S', 'e', 'n', 's', 'o', 'r'),
                ad(Advertisement.AD_TX_POWER, 0xF4),
                ad(Advertisement.AD_UUID16_COMPLETE, 0x0F, 0x18, 0x34, 0x12)));
        assertEquals("Sensor", a.name);
        assertEquals(-12, a.txPower);
        assertEquals("Battery, 1234", a.services());
        assertNull(a.manufacturer());
    }

    @Test
    void completeNameWinsOverShortName() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_NAME_SHORT, 'A', 'B')));
        a.merge(Advertisement.parse(packet(ad(Advertisement.AD_NAME_COMPLETE, 'A', 'B', 'C'))));
        a.merge(Advertisement.parse(packet(ad(Advertisement.AD_NAME_SHORT, 'X'))));
        assertEquals("ABC", a.name);
    }

    @Test
    void truncatedStructureIsIgnored() {
        byte[] raw = packet(ad(Advertisement.AD_NAME_COMPLETE, 'O', 'K'), new byte[] {9, (byte) 0xFF, 0x4C});
        Advertisement a = Advertisement.parse(raw);
        assertEquals("OK", a.name);
        assertTrue(a.manufacturerData.isEmpty());
    }

    @Test
    void uuid128IsWrittenInTextOrder() {
        int[] bytes = new int[16];
        for (int i = 0; i < 16; i++) {
            bytes[i] = i; // little endian: 00 01 … 0f
        }
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_UUID128_COMPLETE, bytes)));
        assertEquals("0f0e0d0c-0b0a-0908-0706-050403020100", a.services());
    }

    @Test
    void detectsIBeaconWithCalibratedPower() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_MANUFACTURER, iBeacon(-65))));
        assertEquals("iBeacon", I18n.t(a.kind()));
        assertTrue(a.beacon());
        assertEquals("Apple", a.manufacturer());
        assertEquals(-65, a.powerAt1m());
    }

    @Test
    void detectsAppleFindMy() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_MANUFACTURER, 0x4C, 0x00, 0x12, 0x19, 0x00)));
        assertEquals("Apple Find My", I18n.t(a.kind()));
        assertTrue(a.beacon());
        assertEquals(Advertisement.DEFAULT_POWER_AT_1M, a.powerAt1m());
    }

    @Test
    void detectsEddystoneUidAndConvertsPowerAt0m() {
        Advertisement a = Advertisement.parse(packet(
                ad(Advertisement.AD_UUID16_COMPLETE, 0xAA, 0xFE),
                ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x00, 0xEC)));
        assertEquals("Eddystone-UID", I18n.t(a.kind()));
        assertTrue(a.beacon());
        assertEquals(-20 - 41, a.powerAt1m());
    }

    @Test
    void eddystoneTlmFrameKeepsUidTypeAndCalibration() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x00, 0xEC)));
        a.merge(Advertisement.parse(packet(ad(Advertisement.AD_SERVICE_DATA16, 0xAA, 0xFE, 0x20, 0x00, 0x0B, 0xB8))));
        assertEquals("Eddystone-UID", I18n.t(a.kind()));
        assertEquals(-20 - 41, a.powerAt1m());
    }

    @Test
    void detectsMicrosoftSwiftPair() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_MANUFACTURER, 0x06, 0x00, 0x03, 0x00, 0x80)));
        assertEquals("Microsoft Swift Pair", I18n.t(a.kind()));
        assertFalse(a.beacon());
        assertEquals("Microsoft", a.manufacturer());
    }

    @Test
    void unknownCompanyIsShownAsHex() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_MANUFACTURER, 0x34, 0x12, 0x01)));
        assertEquals("0x1234", a.manufacturer());
        assertNull(a.kind());
    }

    @Test
    void appearanceGivesCategory() {
        Advertisement a = Advertisement.parse(packet(ad(Advertisement.AD_APPEARANCE, 0xC1, 0x03))); // 0x03C1 = Keyboard
        assertEquals("Input device (HID)", I18n.t(a.kind()));
    }

    @Test
    void distanceFollowsLogDistanceModel() {
        assertEquals(1.0, Advertisement.estimateDistance(-59, -59), 1e-9);
        assertEquals(10.0, Advertisement.estimateDistance(-84, -59), 1e-9);
    }

    @Test
    void formatsAddressAndType() {
        assertEquals("C4:75:A5:EA:60:88", BluetoothScanner.mac(0xC475A5EA6088L));
        assertEquals("public", I18n.t(BluetoothScanner.addressType(0, 0x001122334455L)));
        assertEquals("random (static)", I18n.t(BluetoothScanner.addressType(1, 0xC475A5EA6088L)));
        assertEquals("random (private, rotating)", I18n.t(BluetoothScanner.addressType(1, 0x4B62FB612402L)));
        assertEquals("random (non-resolvable)", I18n.t(BluetoothScanner.addressType(1, 0x2BA90A3E3F95L)));
        assertEquals("anonymous", I18n.t(BluetoothScanner.addressType(1, 0)));
    }

    @Test
    void classOfDeviceGivesMajorClass() {
        assertEquals("Audio/video", I18n.t(ClassicBluetooth.deviceClass(0x240404)));
        assertEquals("Phone", I18n.t(ClassicBluetooth.deviceClass(0x5A020C)));
        assertEquals("unknown", I18n.t(ClassicBluetooth.deviceClass(0x1F00)));
    }
}
