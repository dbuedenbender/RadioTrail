package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Content of a BLE advertisement (AD structures according to the Bluetooth Core Spec Supplement, Part A).
 * Several packets of the same device (advertisement and scan response) are combined with {@link #merge}.
 */
final class Advertisement {

    static final int AD_FLAGS = 0x01;
    static final int AD_UUID16_INCOMPLETE = 0x02;
    static final int AD_UUID16_COMPLETE = 0x03;
    static final int AD_UUID32_INCOMPLETE = 0x04;
    static final int AD_UUID32_COMPLETE = 0x05;
    static final int AD_UUID128_INCOMPLETE = 0x06;
    static final int AD_UUID128_COMPLETE = 0x07;
    static final int AD_NAME_SHORT = 0x08;
    static final int AD_NAME_COMPLETE = 0x09;
    static final int AD_TX_POWER = 0x0A;
    static final int AD_SERVICE_DATA16 = 0x16;
    static final int AD_APPEARANCE = 0x19;
    static final int AD_MANUFACTURER = 0xFF;

    static final int COMPANY_MICROSOFT = 0x0006;
    static final int COMPANY_APPLE = 0x004C;

    /** Assumptions for the distance estimate: typical level at 1 m, path loss exponent 2.5 (indoors). */
    static final int DEFAULT_POWER_AT_1M = -59;
    private static final int LOSS_0M_TO_1M = 41;
    private static final double PATH_LOSS_EXPONENT = 2.5;

    private static final Map<Integer, String> COMPANIES = Map.ofEntries(
            Map.entry(0x0001, "Nokia"),
            Map.entry(0x0002, "Intel"),
            Map.entry(0x0006, "Microsoft"),
            Map.entry(0x000A, "Qualcomm (CSR)"),
            Map.entry(0x000D, "Texas Instruments"),
            Map.entry(0x000F, "Broadcom"),
            Map.entry(0x001D, "Qualcomm"),
            Map.entry(0x0040, "Epson"),
            Map.entry(0x0046, "MediaTek"),
            Map.entry(0x004C, "Apple"),
            Map.entry(0x0059, "Nordic Semiconductor"),
            Map.entry(0x005D, "Realtek"),
            Map.entry(0x0065, "HP"),
            Map.entry(0x0075, "Samsung"),
            Map.entry(0x0078, "Nike"),
            Map.entry(0x0087, "Garmin"),
            Map.entry(0x009E, "Bose"),
            Map.entry(0x00C4, "LG Electronics"),
            Map.entry(0x00E0, "Google"),
            Map.entry(0x012D, "Sony"),
            Map.entry(0x0131, "Cypress"),
            Map.entry(0x0157, "Huami (Amazfit)"),
            Map.entry(0x0171, "Amazon"),
            Map.entry(0x02E5, "Espressif"),
            Map.entry(0x038F, "Xiaomi"),
            Map.entry(0x0499, "Ruuvi"),
            Map.entry(0x04A5, "FiiO"),
            Map.entry(0x05A7, "Sonos"));

    private static final Map<Integer, String> SERVICES = Map.ofEntries(
            Map.entry(0x1802, "Immediate Alert"),
            Map.entry(0x1803, "Link Loss"),
            Map.entry(0x1809, "Thermometer"),
            Map.entry(0x180A, "Device Info"),
            Map.entry(0x180D, "Heart Rate"),
            Map.entry(0x180F, "Battery"),
            Map.entry(0x1812, "HID"),
            Map.entry(0x1816, "Cycling"),
            Map.entry(0x181A, "Environment"),
            Map.entry(0x1826, "Fitness Machine"),
            Map.entry(0x184E, "LE Audio"),
            Map.entry(0xFD5A, "SmartTag"),
            Map.entry(0xFD6F, "Exposure Notification"),
            Map.entry(0xFE2C, "Fast Pair"),
            Map.entry(0xFEAA, "Eddystone"),
            Map.entry(0xFEED, "Tile"));

    String name;
    boolean completeName;
    Integer txPower;
    Integer appearance;
    final Map<Integer, byte[]> manufacturerData = new LinkedHashMap<>();
    final Map<Integer, byte[]> serviceData = new LinkedHashMap<>();
    final Set<String> serviceUuids = new LinkedHashSet<>();
    /** Eddystone alternates between UID, URL and TLM frames; the latest one per frame type. */
    final Map<Integer, byte[]> eddystoneFrames = new LinkedHashMap<>();

    static final int SERVICE_EDDYSTONE = 0xFEAA;
    static final int EDDYSTONE_UID = 0x00;
    static final int EDDYSTONE_URL = 0x10;
    static final int EDDYSTONE_TLM = 0x20;
    static final int EDDYSTONE_EID = 0x30;

    /** Splits the raw data of a packet: sequence of [length][type][data]. */
    static Advertisement parse(byte[] raw) {
        Advertisement ad = new Advertisement();
        int i = 0;
        while (i < raw.length) {
            int len = raw[i] & 0xFF;
            if (len == 0 || i + 1 + len > raw.length) {
                break;
            }
            byte[] data = new byte[len - 1];
            System.arraycopy(raw, i + 2, data, 0, len - 1);
            ad.add(raw[i + 1] & 0xFF, data);
            i += 1 + len;
        }
        return ad;
    }

    void add(int type, byte[] d) {
        switch (type) {
            case AD_NAME_SHORT, AD_NAME_COMPLETE -> {
                String text = new String(d, StandardCharsets.UTF_8).replace("\0", "").trim();
                if (!text.isEmpty() && (type == AD_NAME_COMPLETE || !completeName)) {
                    name = text;
                    completeName = type == AD_NAME_COMPLETE;
                }
            }
            case AD_TX_POWER -> {
                if (d.length >= 1) {
                    txPower = (int) d[0];
                }
            }
            case AD_APPEARANCE -> {
                if (d.length >= 2) {
                    appearance = u16(d, 0);
                }
            }
            case AD_UUID16_INCOMPLETE, AD_UUID16_COMPLETE -> {
                for (int p = 0; p + 2 <= d.length; p += 2) {
                    serviceUuids.add(uuid16(u16(d, p)));
                }
            }
            case AD_UUID32_INCOMPLETE, AD_UUID32_COMPLETE -> {
                for (int p = 0; p + 4 <= d.length; p += 4) {
                    serviceUuids.add(I18n.format("%08X", u16(d, p) | (long) u16(d, p + 2) << 16));
                }
            }
            case AD_UUID128_INCOMPLETE, AD_UUID128_COMPLETE -> {
                for (int p = 0; p + 16 <= d.length; p += 16) {
                    serviceUuids.add(uuid128(d, p));
                }
            }
            case AD_SERVICE_DATA16 -> {
                if (d.length >= 2) {
                    int uuid = u16(d, 0);
                    byte[] data = copy(d, 2);
                    serviceData.put(uuid, data);
                    serviceUuids.add(uuid16(uuid));
                    if (uuid == SERVICE_EDDYSTONE && data.length >= 1) {
                        eddystoneFrames.put(data[0] & 0xF0, data);
                    }
                }
            }
            case AD_MANUFACTURER -> {
                if (d.length >= 2) {
                    manufacturerData.put(u16(d, 0), copy(d, 2));
                }
            }
            default -> {
            }
        }
    }

    /** Takes over all data of another packet; newer values replace older ones. */
    void merge(Advertisement other) {
        if (other.name != null && (other.completeName || !completeName)) {
            name = other.name;
            completeName = other.completeName;
        }
        if (other.txPower != null) {
            txPower = other.txPower;
        }
        if (other.appearance != null) {
            appearance = other.appearance;
        }
        manufacturerData.putAll(other.manufacturerData);
        serviceData.putAll(other.serviceData);
        serviceUuids.addAll(other.serviceUuids);
        eddystoneFrames.putAll(other.eddystoneFrames);
    }

    /** Manufacturer from the manufacturer data, null if none is sent. */
    String manufacturer() {
        return manufacturerData.isEmpty() ? null : company(manufacturerData.keySet().iterator().next());
    }

    static String company(int id) {
        String name = COMPANIES.get(id);
        return name != null ? name : I18n.format("0x%04X", id);
    }

    /** Detected device type, null if nothing known is sent. */
    Text kind() {
        byte[] apple = manufacturerData.get(COMPANY_APPLE);
        if (apple != null && apple.length >= 1) {
            if (isIBeacon(apple)) {
                return Text.literal("iBeacon");
            }
            return switch (apple[0] & 0xFF) {
                case 0x05 -> Text.literal("Apple AirDrop");
                case 0x07 -> Text.literal("Apple AirPods");
                case 0x09 -> Text.literal("Apple AirPlay");
                case 0x0C -> Text.literal("Apple Handoff");
                case 0x10 -> Text.literal("Apple Nearby");
                case 0x12 -> Text.literal("Apple Find My");
                default -> Text.literal("Apple");
            };
        }
        if (altBeacon() != null) {
            return Text.literal("AltBeacon");
        }
        if (!eddystoneFrames.isEmpty()) {
            // Beacons alternate frames; the type follows the identifying frame, not the latest one
            if (eddystoneFrames.containsKey(EDDYSTONE_UID)) {
                return Text.literal("Eddystone-UID");
            }
            if (eddystoneFrames.containsKey(EDDYSTONE_URL)) {
                return Text.literal("Eddystone-URL");
            }
            if (eddystoneFrames.containsKey(EDDYSTONE_EID)) {
                return Text.literal("Eddystone-EID");
            }
            return Text.literal(eddystoneFrames.containsKey(EDDYSTONE_TLM) ? "Eddystone-TLM" : "Eddystone");
        }
        if (hasService(0xFD6F)) {
            return Text.of("ble.kind.exposure");
        }
        if (hasService(0xFEED) || hasService(0xFEEC)) {
            return Text.literal("Tile");
        }
        if (hasService(0xFD5A) || hasService(0xFD59)) {
            return Text.literal("Samsung SmartTag");
        }
        if (hasService(0xFE2C)) {
            return Text.literal("Google Fast Pair");
        }
        byte[] microsoft = manufacturerData.get(COMPANY_MICROSOFT);
        if (microsoft != null && microsoft.length >= 1) {
            return switch (microsoft[0] & 0xFF) {
                case 0x01 -> microsoft.length >= 2 ? cdpDeviceType(microsoft[1] & 0x1F) : Text.literal("Microsoft CDP");
                case 0x03 -> Text.literal("Microsoft Swift Pair");
                default -> Text.literal("Microsoft");
            };
        }
        if (hasService(0x1812)) {
            return Text.of("ble.kind.hid");
        }
        if (hasService(0x180D)) {
            return Text.of("ble.kind.heartRate");
        }
        if (hasService(0x181A)) {
            return Text.of("ble.kind.sensor");
        }
        return appearance == null ? null : appearanceName(appearance >> 6);
    }

    /** Beacon or tracker that transmits for location or item identification. */
    boolean beacon() {
        byte[] apple = manufacturerData.get(COMPANY_APPLE);
        boolean findMy = apple != null && apple.length >= 1 && (apple[0] & 0xFF) == 0x12;
        return findMy || (apple != null && isIBeacon(apple)) || altBeacon() != null || serviceData.containsKey(0xFEAA)
                || hasService(0xFEED) || hasService(0xFEEC) || hasService(0xFD5A) || hasService(0xFD59);
    }

    /** Expected level at a distance of 1 m: from the beacon calibration, otherwise the default value. */
    int powerAt1m() {
        byte[] apple = manufacturerData.get(COMPANY_APPLE);
        if (apple != null && isIBeacon(apple) && calibrated(apple[22])) {
            return apple[22];
        }
        byte[] alt = altBeacon();
        if (alt != null && calibrated(alt[22])) {
            return alt[22];
        }
        // only UID and URL frames carry the calibration; TLM frames in between must not displace it
        for (int frame : new int[] {EDDYSTONE_UID, EDDYSTONE_URL}) {
            byte[] eddystone = eddystoneFrames.get(frame);
            if (eddystone != null && eddystone.length >= 2 && calibrated(eddystone[1] - LOSS_0M_TO_1M)) {
                return eddystone[1] - LOSS_0M_TO_1M;
            }
        }
        // TX Power Level is not calibrated on phones and trackers and yields unusable distances
        return DEFAULT_POWER_AT_1M;
    }

    /** Level at 1 m in a usable range; beacons with e.g. +11 dBm would yield distances of kilometres. */
    private static boolean calibrated(int powerAt1m) {
        return powerAt1m >= -100 && powerAt1m <= -20;
    }

    String services() {
        StringJoiner joiner = new StringJoiner(", ");
        serviceUuids.forEach(joiner::add);
        return joiner.length() == 0 ? null : joiner.toString();
    }

    /** Log-distance model; only usable as a rough order of magnitude. */
    static double estimateDistance(double rssi, int powerAt1m) {
        return Math.pow(10, (powerAt1m - rssi) / (10 * PATH_LOSS_EXPONENT));
    }

    private boolean hasService(int uuid) {
        return serviceUuids.contains(uuid16(uuid));
    }

    private static boolean isIBeacon(byte[] apple) {
        return apple.length >= 23 && (apple[0] & 0xFF) == 0x02 && (apple[1] & 0xFF) == 0x15;
    }

    /** Manufacturer data with the AltBeacon code 0xBEAC, otherwise null. */
    private byte[] altBeacon() {
        for (byte[] d : manufacturerData.values()) {
            if (d.length >= 24 && (d[0] & 0xFF) == 0xBE && (d[1] & 0xFF) == 0xAC) {
                return d;
            }
        }
        return null;
    }

    /** Device type from the Microsoft CDP beacon (MS-CDP, Version_and_Device_Type, lower 5 bits). */
    static Text cdpDeviceType(int type) {
        Text device = switch (type) {
            case 1 -> Text.literal("Xbox One");
            case 6 -> Text.literal("iPhone");
            case 7 -> Text.literal("iPad");
            case 8 -> Text.literal("Android");
            case 9 -> Text.of("ble.cdp.desktop");
            case 11 -> Text.literal("Windows Phone");
            case 12 -> Text.literal("Linux");
            case 13 -> Text.literal("Windows IoT");
            case 14 -> Text.literal("Surface Hub");
            case 15 -> Text.of("ble.cdp.laptop");
            case 16 -> Text.of("ble.cdp.tablet");
            default -> null;
        };
        return device == null ? Text.literal("Microsoft CDP")
                : Text.join("", Text.literal("Microsoft CDP: "), device);
    }

    private static Text appearanceName(int category) {
        return switch (category) {
            case 1 -> Text.of("ble.appearance.phone");
            case 2 -> Text.of("ble.appearance.computer");
            case 3 -> Text.of("ble.appearance.watch");
            case 8, 9 -> Text.of("ble.appearance.tag");
            case 10 -> Text.of("ble.appearance.media");
            case 15 -> Text.of("ble.kind.hid");
            case 0x21 -> Text.of("ble.appearance.audio");
            default -> null;
        };
    }

    static String uuid16(int uuid) {
        String name = SERVICES.get(uuid);
        return name != null ? name : I18n.format("%04X", uuid);
    }

    /** 128-bit UUID; the bytes are in reverse order in the advertisement. */
    private static String uuid128(byte[] d, int p) {
        StringBuilder sb = new StringBuilder(36);
        for (int k = 15; k >= 0; k--) {
            sb.append(I18n.format("%02x", d[p + k] & 0xFF));
            if (k == 12 || k == 10 || k == 8 || k == 6) {
                sb.append('-');
            }
        }
        return sb.toString();
    }

    private static int u16(byte[] b, int p) {
        return (b[p] & 0xFF) | (b[p + 1] & 0xFF) << 8;
    }

    private static byte[] copy(byte[] d, int from) {
        byte[] result = new byte[d.length - from];
        System.arraycopy(d, from, result, 0, result.length);
        return result;
    }
}
