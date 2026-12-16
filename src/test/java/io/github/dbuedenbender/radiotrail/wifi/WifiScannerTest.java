package io.github.dbuedenbender.radiotrail.wifi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WifiScannerTest {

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

    // ---------- Helpers for building Information Elements ----------

    private static byte[] ies(byte[]... elements) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] e : elements) {
            out.writeBytes(e);
        }
        return out.toByteArray();
    }

    private static byte[] ie(int id, int... data) {
        byte[] b = new byte[data.length + 2];
        b[0] = (byte) id;
        b[1] = (byte) data.length;
        for (int i = 0; i < data.length; i++) {
            b[i + 2] = (byte) data[i];
        }
        return b;
    }

    /** RSN element with CCMP and the given AKM suites (00-0F-AC:x). */
    private static byte[] rsn(int capabilities, int... akms) {
        int[] d = new int[2 + 4 + 2 + 4 + 2 + 4 * akms.length + 2];
        int p = 0;
        d[p++] = 1;
        d[p++] = 0;
        int[] ccmp = {0x00, 0x0F, 0xAC, 4};
        System.arraycopy(ccmp, 0, d, p, 4);
        p += 4;
        d[p++] = 1;
        d[p++] = 0;
        System.arraycopy(ccmp, 0, d, p, 4);
        p += 4;
        d[p++] = akms.length;
        d[p++] = 0;
        for (int akm : akms) {
            d[p++] = 0x00;
            d[p++] = 0x0F;
            d[p++] = 0xAC;
            d[p++] = akm;
        }
        d[p++] = capabilities & 0xFF;
        d[p] = capabilities >> 8;
        return ie(48, d);
    }

    private static final byte[] WPA1 = ie(221, 0x00, 0x50, 0xF2, 0x01, 1, 0);

    @Nested
    class Frequencies {

        @ParameterizedTest
        @CsvSource({"2412, 1", "2437, 6", "2472, 13", "2484, 14", "5180, 36", "5500, 100", "5825, 165",
            "5955, 1", "6115, 33", "7115, 233", "900, 0"})
        void channelFromFrequency(int frequency, int channel) {
            assertEquals(channel, WifiMath.channel(frequency));
        }

        @ParameterizedTest
        @CsvSource({"2412, 2.4 GHz", "5180, 5 GHz", "5955, 6 GHz"})
        void bandFromFrequency(int frequency, String band) {
            assertEquals(band, WifiMath.band(frequency));
        }

        @Test
        void strongerSignalMeansShorterDistance() {
            assertTrue(WifiMath.estimateDistance(-50, 2412) < WifiMath.estimateDistance(-70, 2412));
        }

        @Test
        void higherFrequencyMeansShorterDistanceAtSameSignal() {
            assertTrue(WifiMath.estimateDistance(-60, 5180) < WifiMath.estimateDistance(-60, 2412));
        }

        @Test
        void distanceIsPlausible() {
            assertEquals(10, WifiMath.estimateDistance(-50, 2412), 3);
        }

        @Test
        void unknownFrequencyHasNoDistance() {
            assertTrue(Double.isNaN(WifiMath.estimateDistance(-50, 0)));
            assertNull(WifiMath.roundedDistance(-50, 0), "not 0 m");
            assertEquals(10, WifiMath.roundedDistance(-50, 2412), 3);
        }

        @Test
        void bandEdges() {
            assertEquals("6 GHz", WifiMath.band(5935));
            assertEquals(2, WifiMath.channel(5935));
            assertEquals("60 GHz", WifiMath.band(58_320));
        }
    }

    @Nested
    class Security {

        private String security(boolean privacy, byte[]... elements) {
            return I18n.t(InfoElements.parse(ies(elements)).security(privacy));
        }

        @Test
        void wpa2Personal() {
            assertEquals("WPA2-Personal", security(true, rsn(0, 2)));
        }

        @Test
        void wpaAndWpa2Mixed() {
            assertEquals("WPA/WPA2-Personal", security(true, rsn(0, 2), WPA1));
        }

        @Test
        void wpa3Personal() {
            assertEquals("WPA3-Personal", security(true, rsn(0xC0, 8)));
        }

        @Test
        void wpa3TransitionMode() {
            assertEquals("WPA2/WPA3-Personal", security(true, rsn(0x80, 2, 8)));
        }

        @Test
        void wpa2Enterprise() {
            assertEquals("WPA2-Enterprise", security(true, rsn(0, 1)));
        }

        @Test
        void enterpriseWithMandatoryManagementFrameProtectionIsWpa3() {
            assertEquals("WPA3-Enterprise", security(true, rsn(0xC0, 5)));
        }

        @Test
        void suiteB() {
            assertEquals("WPA3-Enterprise 192-bit", security(true, rsn(0xC0, 12)));
        }

        @Test
        void enhancedOpen() {
            assertEquals("OWE (Enhanced Open)", security(true, rsn(0xC0, 18)));
        }

        @Test
        void legacyWpa() {
            assertEquals(I18n.t("wifi.sec.wpaLegacy"), security(true, WPA1));
        }

        @Test
        void wep() {
            assertEquals(I18n.t("wifi.sec.wep"), security(true));
        }

        @Test
        void open() {
            assertEquals(I18n.t("wifi.sec.open"), security(false));
        }
    }

    @Nested
    class ChannelWidthAndStandard {

        @Test
        void defaultIs20MHz() {
            assertEquals(20, InfoElements.parse(new byte[0]).channelWidthMHz());
        }

        @Test
        void ht40() {
            InfoElements ie = InfoElements.parse(ies(ie(61, 36, 0x05, 0, 0, 0)));
            assertEquals(40, ie.channelWidthMHz());
            assertEquals("Wi-Fi 4 (n)", I18n.t(ie.standard("5 GHz", 0)));
        }

        @Test
        void ht20WithoutSecondaryChannel() {
            assertEquals(20, InfoElements.parse(ies(ie(61, 36, 0x04, 0))).channelWidthMHz());
        }

        @Test
        void vht80() {
            InfoElements ie = InfoElements.parse(ies(ie(61, 36, 0x05, 0), ie(192, 1, 42, 0)));
            assertEquals(80, ie.channelWidthMHz());
            assertEquals("Wi-Fi 5 (ac)", I18n.t(ie.standard("5 GHz", 0)));
        }

        @Test
        void vht160ViaSecondSegment() {
            assertEquals(160, InfoElements.parse(ies(ie(192, 1, 42, 50))).channelWidthMHz());
        }

        @Test
        void he160On6GHz() {
            // HE Operation with "6 GHz Operation Information" (bit 17), channel width 3 = 160 MHz
            InfoElements ie = InfoElements.parse(ies(ie(255, 36, 0x00, 0x00, 0x02, 0, 0, 0, 37, 0x03, 39, 47, 1)));
            assertEquals(160, ie.channelWidthMHz());
            assertEquals("Wi-Fi 6E (ax)", I18n.t(ie.standard("6 GHz", 0)));
            assertEquals("Wi-Fi 6 (ax)", I18n.t(ie.standard("5 GHz", 0)));
        }

        @Test
        void eht320() {
            InfoElements ie = InfoElements.parse(ies(ie(255, 106, 0x01, 0, 0, 0, 0, 0x04, 31, 63)));
            assertEquals(320, ie.channelWidthMHz());
            assertEquals("Wi-Fi 7 (be)", I18n.t(ie.standard("6 GHz", 0)));
        }

        @Test
        void standardFallsBackToPhyType() {
            assertEquals("802.11g", I18n.t(InfoElements.parse(new byte[0]).standard("2.4 GHz", 6)));
        }
    }

    @Nested
    class NameAndVendor {

        private static byte[] vendor(int oui, int[] head, String name) {
            byte[] text = name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            int[] data = new int[3 + head.length + text.length];
            data[0] = oui >> 16;
            data[1] = oui >> 8 & 0xFF;
            data[2] = oui & 0xFF;
            System.arraycopy(head, 0, data, 3, head.length);
            for (int i = 0; i < text.length; i++) {
                data[3 + head.length + i] = text[i] & 0xFF;
            }
            return ie(221, data);
        }

        private String name(byte[]... elements) {
            return InfoElements.parse(ies(elements)).accessPointName();
        }

        @Test
        void namesOfBusinessAccessPoints() {
            assertEquals("AP-Lager", name(vendor(0x000B86, new int[] {1, 3, 0}, "AP-Lager")), "Aruba");
            assertEquals("Büro 2", name(vendor(0x00156D, new int[] {1}, "Büro 2")), "Ubiquiti");
            assertEquals("AP9", name(vendor(0x004096, new int[] {47}, "AP9\0\0")), "Cisco, padded");
            assertEquals("ap-x", name(vendor(0x00A0F8, new int[] {1, 0, 0, 0, 0, 0, 0, 0, 4}, "ap-xzz")), "Extreme");
            assertEquals("FAP", name(vendor(0x00090F, new int[] {10, 0, 2, 1, 'M', 1, 3}, "FAP")), "Fortinet");
            int[] ccx = new int[30];
            ccx[10] = 'C';
            ccx[11] = '1';
            assertEquals("C1", name(ie(133, ccx)), "Cisco CCX");
        }

        @Test
        void wpsIsTheFallback() {
            byte[] wps = vendor(0x0050F2, new int[] {4, 0x10, 0x23, 0, 2, 'M', '1', 0x10, 0x11, 0, 3}, "Box");
            assertEquals("Box", name(wps));
            assertEquals("AP-1", name(vendor(0x001392, new int[] {3}, "AP-1"), wps));
            assertEquals("M1", name(vendor(0x0050F2, new int[] {4, 0x10, 0x23, 0, 2}, "M1")));
        }

        @Test
        void otherSubtypesBinaryDataAndTruncationGiveNoName() {
            assertNull(name(vendor(0x00156D, new int[] {2}, "x")));
            assertNull(name(vendor(0x00156D, new int[] {1, 0x07, 0xFF}, "x")));
            assertNull(name(vendor(0x0050F2, new int[] {4, 0x10, 0x11, 0, 9}, "Box")));
            assertNull(name(vendor(0x000B86, new int[] {1}, "")));
            assertNull(name(vendor(0x00090F, new int[] {10, 0, 1, 9}, "FAP")));
            assertNull(name(WPA1));
        }

        @Test
        void vendorFromAddress() {
            assertTrue(MacVendors.of("2C:91:AB:00:00:01").startsWith("AVM"));
            assertEquals(MacVendors.of("2C:91:AB:00:00:01"), MacVendors.of("2e:91:ab:00:00:01"), "virtual access point");
            assertNull(MacVendors.of("FC:FF:FF:FF:FF:FF"));
            assertNull(MacVendors.of(""));
        }
    }

    @Nested
    class OtherElements {

        @Test
        void bssLoad() {
            InfoElements ie = InfoElements.parse(ies(ie(11, 7, 0, 128, 0, 0)));
            assertEquals(7, ie.stations);
            assertEquals(50, ie.utilizationPercent());
        }

        @Test
        void country() {
            assertEquals("DE", InfoElements.parse(ies(ie(7, 'D', 'E', ' ', 1, 13, 20))).country);
        }

        @Test
        void roamingAndFineTimingMeasurement() {
            byte[] extendedCapabilities = ie(127, 0, 0, 0x08, 0, 0, 0, 0, 0, 0x40);
            InfoElements ie = InfoElements.parse(ies(ie(70, 0, 0, 0, 0, 0), extendedCapabilities, ie(54, 1, 2, 0)));
            assertEquals("k/v/r", ie.roaming());
            assertTrue(ie.ftmResponder);
        }

        @Test
        void noRoamingSupport() {
            InfoElements ie = InfoElements.parse(new byte[0]);
            assertNull(ie.roaming());
            assertFalse(ie.ftmResponder);
            assertNull(ie.utilizationPercent());
        }

        @Test
        void truncatedElementsAreIgnoredSafely() {
            byte[] broken = {48, 40, 1, 0, 0};
            InfoElements ie = InfoElements.parse(ies(ie(7, 'A', 'T'), broken));
            assertEquals("AT", ie.country);
            assertEquals(I18n.t("wifi.sec.open"), I18n.t(ie.security(false)));
        }

        @Test
        void phyNames() {
            assertEquals("Wi-Fi 6 (ax)", I18n.t(WifiMath.phyName(10)));
            assertEquals(I18n.t("common.unknown"), I18n.t(WifiMath.phyName(42)));
        }
    }
}
