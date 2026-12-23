package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ReadingsTest {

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

    /** Readings in the test language so that the expectations can be written readably. */
    private static Map<String, String> en(Map<Text, Text> values) {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        values.forEach((k, v) -> result.put(I18n.t(k), I18n.t(v)));
        return result;
    }

    private static byte[] bytes(int... values) {
        byte[] b = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            b[i] = (byte) values[i];
        }
        return b;
    }

    private static Advertisement manufacturer(int company, int... data) {
        Advertisement ad = new Advertisement();
        int[] d = new int[data.length + 2];
        d[0] = company & 0xFF;
        d[1] = company >> 8;
        System.arraycopy(data, 0, d, 2, data.length);
        ad.add(Advertisement.AD_MANUFACTURER, bytes(d));
        return ad;
    }

    private static Advertisement serviceData(int uuid, int... data) {
        Advertisement ad = new Advertisement();
        int[] d = new int[data.length + 2];
        d[0] = uuid & 0xFF;
        d[1] = uuid >> 8;
        System.arraycopy(data, 0, d, 2, data.length);
        ad.add(Advertisement.AD_SERVICE_DATA16, bytes(d));
        return ad;
    }

    @Test
    void iBeaconIdentity() {
        int[] d = new int[23];
        d[0] = 0x02;
        d[1] = 0x15;
        for (int i = 0; i < 16; i++) {
            d[2 + i] = 0xA0 + i;
        }
        d[18] = 0x01; // Major 300
        d[19] = 0x2C;
        d[20] = 0x00; // Minor 7
        d[21] = 0x07;
        d[22] = -59;
        Map<String, String> r = en(Readings.of(manufacturer(Advertisement.COMPANY_APPLE, d)));
        assertEquals("iBeacon", r.get("Format"));
        assertEquals("a0a1a2a3-a4a5-a6a7-a8a9-aaabacadaeaf", r.get("UUID"));
        assertEquals("300", r.get("Major"));
        assertEquals("7", r.get("Minor"));
        assertEquals("-59 dBm", r.get("Level at 1 m"));
    }

    /** Seen in the field: an iBeacon reporting +11 dBm at 1 m. The identity stays, the level is left out. */
    @Test
    void implausibleBeaconCalibrationIsNotShown() {
        int[] d = new int[23];
        d[0] = 0x02;
        d[1] = 0x15;
        d[19] = 1;
        d[22] = 11;
        Map<String, String> r = en(Readings.of(manufacturer(Advertisement.COMPANY_APPLE, d)));
        assertEquals("1", r.get("Major"));
        assertFalse(r.containsKey("Level at 1 m"));
    }

    @Test
    void eddystoneUrlAndTlmAreKeptSideBySide() {
        Advertisement ad = serviceData(0xFEAA, 0x10, 0xEB, 0x01, 'g', 'o', 'o', 'g', 'l', 'e', 0x07);
        ad.merge(serviceData(0xFEAA, 0x20, 0x00, 0x0B, 0xB8, 0x19, 0x80, 0, 0, 0, 100, 0, 0, 0x0E, 0x10));
        Map<String, String> r = en(Readings.of(ad));
        assertEquals("https://www.google.com", r.get("URL"));
        assertEquals("3.000 V", r.get("Battery voltage"));
        assertEquals("25.5 °C", r.get("Temperature"));
        assertEquals("100", r.get("Packets sent"));
        assertEquals("0 h 6 min", r.get("Uptime"));
    }

    @Test
    void eddystoneUrlWithInvalidByteIsDropped() {
        assertNull(Readings.eddystoneUrl(bytes(0x10, 0xEB, 0x03, 'a', 0x01, 0x1F)));
        assertEquals("http://x.de", Readings.eddystoneUrl(bytes(0x10, 0xEB, 0x02, 'x', '.', 'd', 'e')));
    }

    @Test
    void ruuviRawV2OfficialTestVector() {
        Map<String, String> r = en(Readings.of(manufacturer(Readings.COMPANY_RUUVI,
                0x05, 0x12, 0xFC, 0x53, 0x94, 0xC3, 0x7C, 0x00, 0x04, 0xFF, 0xFC, 0x04, 0x0C, 0xAC, 0x36, 0x42,
                0x00, 0xCD, 0xCB, 0xB8, 0x33, 0x4C, 0x88, 0x4F)));
        assertEquals("Ruuvi RAWv2", r.get("Format"));
        assertEquals("24.30 °C", r.get("Temperature"));
        assertEquals("53.5 %", r.get("Humidity"));
        assertEquals("1000.4 hPa", r.get("Air pressure"));
        assertEquals("2.977 V", r.get("Battery voltage"));
    }

    @Test
    void bthomeV2TemperatureHumidityBattery() {
        // 0x40 = v2 unencrypted; battery 97 %, 25.06 °C, 50.55 %
        Map<String, String> r = en(Readings.of(serviceData(Readings.SERVICE_BTHOME,
                0x40, 0x01, 0x61, 0x02, 0xCA, 0x09, 0x03, 0xBF, 0x13)));
        assertEquals("BTHome v2", r.get("Format"));
        assertEquals("97 %", r.get("Battery"));
        assertEquals("25.06 °C", r.get("Temperature"));
        assertEquals("50.55 %", r.get("Humidity"));
    }

    /** Values after objects that are not displayed themselves must not be lost. */
    @Test
    void bthomeContinuesAfterObjectsOfAllSizes() {
        Map<String, String> r = en(Readings.of(serviceData(Readings.SERVICE_BTHOME, 0x40,
                0x0A, 0x13, 0x8A, 0x14, 0x21, 0x01, 0x3E, 1, 2, 3, 4, 0x3F, 0x02, 0x0C,
                0x53, 0x02, 'h', 'i', 0x5C, 0x9C, 0xFF, 0xFF, 0xFF, 0x57, 0xEA)));
        assertEquals("1346.067 kWh", r.get("Energy"));
        assertEquals("yes", r.get("Motion detected"));
        assertEquals("-1.00 W", r.get("Power"));
        assertEquals("-22 °C", r.get("Temperature"));
    }

    @Test
    void bthomeTruncatedTextIsIgnored() {
        assertEquals(1, Readings.of(serviceData(Readings.SERVICE_BTHOME, 0x40, 0x53)).size());
        assertEquals(1, Readings.of(serviceData(Readings.SERVICE_BTHOME, 0x40, 0x53, 0x05, 'h')).size());
    }

    @Test
    void bthomeStopsAtUnknownObject() {
        Map<String, String> r = en(Readings.of(serviceData(Readings.SERVICE_BTHOME, 0x40, 0x01, 0x50, 0xEE, 0x01, 0x02, 0x03)));
        assertEquals("80 %", r.get("Battery"));
        assertEquals(2, r.size());
    }

    @Test
    void encryptedBthomeIsOnlyFlagged() {
        Map<String, String> r = en(Readings.of(serviceData(Readings.SERVICE_BTHOME, 0x41, 0x01, 0x50)));
        assertEquals("yes", r.get("Encrypted"));
        assertFalse(r.containsKey("Battery"));
    }

    @Test
    void xiaomiAtcAndPvvxFormats() {
        Map<String, String> atc = en(Readings.of(serviceData(Readings.SERVICE_ENVIRONMENT,
                0xA4, 0xC1, 0x38, 0x00, 0x00, 0x01, 0x00, 0xD7, 45, 88, 0x0B, 0xB8, 7)));
        assertEquals("ATC1441", atc.get("Format"));
        assertEquals("21.5 °C", atc.get("Temperature"));
        assertEquals("45 %", atc.get("Humidity"));
        assertEquals("88 %", atc.get("Battery"));

        Map<String, String> pvvx = en(Readings.of(serviceData(Readings.SERVICE_ENVIRONMENT,
                1, 0, 0, 0x38, 0xC1, 0xA4, 0x66, 0x08, 0x3A, 0x13, 0xB8, 0x0B, 90, 1, 0)));
        assertEquals("pvvx", pvvx.get("Format"));
        assertEquals("21.50 °C", pvvx.get("Temperature"));
        assertEquals("49.22 %", pvvx.get("Humidity"));
        assertEquals("90 %", pvvx.get("Battery"));
    }

    @Test
    void summaryJoinsValues() {
        assertNull(Readings.summary(Map.of()));
        assertEquals("Battery 50 %", I18n.t(Readings.summary(Map.of(Text.literal("Battery"), Text.literal("50 %")))));
    }

    @Test
    void microsoftCdpDeviceType() {
        assertEquals("Microsoft CDP: Windows desktop", I18n.t(manufacturer(Advertisement.COMPANY_MICROSOFT, 0x01, 0x29, 0x00).kind()));
        assertEquals("Microsoft CDP: iPhone", I18n.t(manufacturer(Advertisement.COMPANY_MICROSOFT, 0x01, 0x26).kind()));
        assertEquals("Microsoft CDP", I18n.t(manufacturer(Advertisement.COMPANY_MICROSOFT, 0x01, 0x3F).kind()));
    }

    @Test
    void gattUuidNamesAndPnpId() {
        byte[] battery = GattReader.guid16(0x180F).getByteArray(0, 16);
        assertEquals("Battery", GattCodec.uuidName(battery));
        byte[] custom = battery.clone();
        custom[15] = 0x00;
        assertEquals("0000180f-0000-1000-8000-00805f9b3400", GattCodec.uuidName(custom));
        assertEquals("Apple, product 0x1234, version 0x0100",
                I18n.t(GattCodec.pnpId(bytes(0x01, 0x4C, 0x00, 0x34, 0x12, 0x00, 0x01))));
    }

    @Test
    void stableAddressOnlyForPublicAndStaticRandom() {
        assertTrue(device(0x001122334455L, false).stableAddress());
        assertTrue(device(0xC475A5EA6088L, true).stableAddress());
        assertFalse(device(0x4B62FB612402L, true).stableAddress());
        assertFalse(device(0, false).stableAddress());
    }

    private static BleDevice device(long address, boolean random) {
        return new BleDevice(BluetoothScanner.mac(address), address, random, Text.literal(""), null, null, false, null, -60, null, 1,
                false, null, Map.of(), 1, java.time.Instant.now(), java.time.Instant.now());
    }

    private static Map<String, String> bthome(int... objects) {
        int[] d = new int[objects.length + 1];
        d[0] = 0x40;
        System.arraycopy(objects, 0, d, 1, objects.length);
        return en(Readings.of(serviceData(Readings.SERVICE_BTHOME, d)));
    }

    /** One object per call: several IDs share a label (e.g. two temperature resolutions). */
    @Test
    void bthomeValuesUseTheirScale() {
        assertEquals("22.5 °C", bthome(0x45, 0xE1, 0x00).get("Temperature"));
        assertEquals("-3.5 °C", bthome(0x58, 0xF6).get("Temperature"));
        assertEquals("55 %", bthome(0x2E, 55).get("Humidity"));
        assertEquals("1008.83 hPa", bthome(0x04, 0x13, 0x8A, 0x01).get("Air pressure"));
        assertEquals("100 lx", bthome(0x05, 0x10, 0x27, 0x00).get("Illuminance"));
        assertEquals("10.00 °C", bthome(0x08, 0xE8, 0x03).get("Dew point"));
        assertEquals("3.000 V", bthome(0x0C, 0xB8, 0x0B).get("Battery voltage"));
        assertEquals("23.0 V", bthome(0x4A, 0xE6, 0x00).get("Battery voltage"));
        assertEquals("800 ppm", bthome(0x12, 0x20, 0x03).get("CO₂"));
        assertEquals("100 µg/m³", bthome(0x13, 0x64, 0x00).get("VOC"));
        assertEquals("12 µg/m³", bthome(0x0D, 0x0C, 0x00).get("Particulates PM2.5"));
        assertEquals("20 µg/m³", bthome(0x0E, 0x14, 0x00).get("Particulates PM10"));
        assertEquals("25.00 %", bthome(0x14, 0xC4, 0x09).get("Soil moisture"));
        assertEquals("40 %", bthome(0x2F, 40).get("Soil moisture"));
        assertEquals("1000.000 kWh", bthome(0x4D, 0x40, 0x42, 0x0F, 0x00).get("Energy"));
        assertEquals("100.00 W", bthome(0x0B, 0x10, 0x27, 0x00).get("Power"));
        assertEquals("1.000 A", bthome(0x43, 0xE8, 0x03).get("Current"));
        assertEquals("-1.000 A", bthome(0x5D, 0x18, 0xFC).get("Current"));
        assertEquals("4.5", bthome(0x46, 0x2D).get("UV index"));
    }

    @Test
    void bthomeBinarySensors() {
        Map<String, String> r = bthome(0x2D, 1, 0x1A, 0, 0x11, 1, 0x15, 1);
        assertEquals("open", r.get("Window"));
        assertEquals("closed", r.get("Door"));
        assertEquals("open", r.get("Opening"));
        assertEquals("yes", r.get("Battery low"));
    }

    @Test
    void ruuviRawV1OfficialTestVectorAndNegativeTemperature() {
        Map<String, String> r = en(Readings.of(manufacturer(Readings.COMPANY_RUUVI,
                0x03, 0x29, 0x1A, 0x1E, 0xCE, 0x1E, 0xFC, 0x18, 0xF9, 0x42, 0x02, 0xCA, 0x0B, 0x53)));
        assertEquals("Ruuvi RAWv1", r.get("Format"));
        assertEquals("20.5 %", r.get("Humidity"));
        assertEquals("26.30 °C", r.get("Temperature"));
        assertEquals("1027.7 hPa", r.get("Air pressure"));
        assertEquals("2.899 V", r.get("Battery voltage"));
        Map<String, String> cold = en(Readings.of(manufacturer(Readings.COMPANY_RUUVI,
                0x03, 0x29, 0x81, 0x32, 0xCE, 0x1E, 0, 0, 0, 0, 0, 0, 0x0B, 0x53)));
        assertEquals("-1.50 °C", cold.get("Temperature"));
    }

    @Test
    void ruuviRawV2MissingValuesAreLeftOut() {
        int[] d = new int[24];
        d[0] = 0x05;
        d[1] = 0x80; // temperature 0x8000 = not available
        d[3] = 0xFF;
        d[4] = 0xFF;
        d[5] = 0xFF;
        d[6] = 0xFF;
        d[13] = 0xFF;
        d[14] = 0xE0;
        Map<String, String> r = en(Readings.of(manufacturer(Readings.COMPANY_RUUVI, d)));
        assertEquals(Map.of("Format", "Ruuvi RAWv2"), r);
    }

    @Test
    void eddystoneUidAndAltBeacon() {
        int[] uid = new int[18];
        uid[0] = 0x00;
        uid[1] = 0xEE;
        for (int i = 0; i < 16; i++) {
            uid[2 + i] = i;
        }
        Map<String, String> r = en(Readings.of(serviceData(0xFEAA, uid)));
        assertEquals("00010203040506070809", r.get("Namespace"));
        assertEquals("0A0B0C0D0E0F", r.get("Instance"));

        int[] alt = new int[24];
        alt[0] = 0xBE;
        alt[1] = 0xAC;
        alt[18] = 0x00;
        alt[19] = 0x02;
        alt[20] = 0x00;
        alt[21] = 0x03;
        alt[22] = -60;
        Map<String, String> a = en(Readings.of(manufacturer(0x0118, alt)));
        assertEquals("AltBeacon", a.get("Format"));
        assertEquals("2", a.get("Major"));
        assertEquals("3", a.get("Minor"));
        assertEquals("-60 dBm", a.get("Level at 1 m"));
    }

    @Test
    void batteryServiceAndUnknownEddystoneFrame() {
        assertEquals("64 %", en(Readings.of(serviceData(Readings.SERVICE_BATTERY, 64))).get("Battery"));
        assertTrue(Readings.of(serviceData(0xFEAA, 0x30, 0, 0)).isEmpty());
    }
}
