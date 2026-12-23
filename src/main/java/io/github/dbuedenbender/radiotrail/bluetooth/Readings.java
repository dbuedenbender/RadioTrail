package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;

/**
 * Content that beacons and sensors send directly in the advertisement, without a connection:
 * iBeacon/AltBeacon identifier, Eddystone UID/URL/TLM, Ruuvi, BTHome v2 and Xiaomi thermometers
 * with ATC/pvvx firmware. Result: label → value, in display order.
 */
final class Readings {

    static final int COMPANY_RUUVI = 0x0499;
    static final int SERVICE_BTHOME = 0xFCD2;
    static final int SERVICE_ENVIRONMENT = 0x181A;
    static final int SERVICE_BATTERY = 0x180F;

    private static final String[] URL_SCHEMES = {"http://www.", "https://www.", "http://", "https://"};
    private static final String[] URL_CODES = {".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/",
        ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov"};

    private final Map<Text, Text> values = new LinkedHashMap<>();

    private Readings() {
    }

    static Map<Text, Text> of(Advertisement ad) {
        Readings r = new Readings();
        byte[] apple = ad.manufacturerData.get(Advertisement.COMPANY_APPLE);
        if (apple != null && apple.length >= 23 && (apple[0] & 0xFF) == 0x02 && (apple[1] & 0xFF) == 0x15) {
            r.beaconId(apple, "iBeacon");
        }
        for (byte[] d : ad.manufacturerData.values()) {
            if (d.length >= 24 && (d[0] & 0xFF) == 0xBE && (d[1] & 0xFF) == 0xAC) {
                r.beaconId(d, "AltBeacon");
            }
        }
        ad.eddystoneFrames.values().forEach(r::eddystone);
        byte[] ruuvi = ad.manufacturerData.get(COMPANY_RUUVI);
        if (ruuvi != null) {
            r.ruuvi(ruuvi);
        }
        byte[] bthome = ad.serviceData.get(SERVICE_BTHOME);
        if (bthome != null) {
            r.bthome(bthome);
        }
        byte[] environment = ad.serviceData.get(SERVICE_ENVIRONMENT);
        if (environment != null) {
            r.xiaomiCustom(environment);
        }
        byte[] battery = ad.serviceData.get(SERVICE_BATTERY);
        if (battery != null && battery.length >= 1) {
            r.put("ble.read.battery", (battery[0] & 0xFF) + " %");
        }
        return r.values;
    }

    /** Single-line summary for the table. */
    static Text summary(Map<Text, Text> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<Text> parts = new ArrayList<>();
        values.forEach((key, value) -> parts.add(Text.join(" ", key, value)));
        return Text.join("  ·  ", parts);
    }

    private void put(String key, String value) {
        values.put(Text.of(key), Text.literal(value));
    }

    private void put(String key, Text value) {
        values.put(Text.of(key), value);
    }

    /** iBeacon and AltBeacon: 16-byte UUID, major, minor (big endian from index 2). */
    private void beaconId(byte[] d, String format) {
        put("ble.read.format", format);
        put("ble.read.uuid", uuid(d, 2));
        put("ble.read.major", Integer.toString(u16be(d, 18)));
        put("ble.read.minor", Integer.toString(u16be(d, 20)));
        // same limits as for the distance: an implausible calibration is not a reading
        if (Advertisement.calibrated(d[22])) {
            put("ble.read.power1m", d[22] + " dBm");
        }
    }

    private void eddystone(byte[] d) {
        switch (d[0] & 0xF0) {
            case 0x00 -> {
                if (d.length >= 18) {
                    put("ble.read.namespace", hex(d, 2, 10));
                    put("ble.read.instance", hex(d, 12, 6));
                }
            }
            case 0x10 -> {
                String url = eddystoneUrl(d);
                if (url != null) {
                    put("ble.read.url", url);
                }
            }
            case 0x20 -> {
                if (d.length >= 14 && d[1] == 0) {
                    int mv = u16be(d, 2);
                    if (mv != 0) {
                        put("ble.read.voltage", I18n.format("%.3f V", mv / 1000.0));
                    }
                    int raw = (short) u16be(d, 4);
                    if (raw != (short) 0x8000) {
                        put("ble.read.temperature", I18n.format("%.1f °C", raw / 256.0));
                    }
                    put("ble.read.packets", Long.toString(u32be(d, 6)));
                    put("ble.read.uptime", uptime(u32be(d, 10) / 10));
                }
            }
            default -> {
            }
        }
    }

    static String eddystoneUrl(byte[] d) {
        if (d.length < 3 || (d[2] & 0xFF) >= URL_SCHEMES.length) {
            return null;
        }
        StringBuilder url = new StringBuilder(URL_SCHEMES[d[2] & 0xFF]);
        for (int i = 3; i < d.length; i++) {
            int c = d[i] & 0xFF;
            if (c < URL_CODES.length) {
                url.append(URL_CODES[c]);
            } else if (c > 0x20 && c < 0x7F) {
                url.append((char) c);
            } else {
                return null;
            }
        }
        return url.toString();
    }

    private void ruuvi(byte[] d) {
        if (d.length >= 24 && d[0] == 5) { // RAWv2
            put("ble.read.format", "Ruuvi RAWv2");
            int t = (short) u16be(d, 1);
            if (t != (short) 0x8000) {
                put("ble.read.temperature", I18n.format("%.2f °C", t * 0.005));
            }
            int h = u16be(d, 3);
            if (h != 0xFFFF) {
                put("ble.read.humidity", I18n.format("%.1f %%", h * 0.0025));
            }
            int p = u16be(d, 5);
            if (p != 0xFFFF) {
                put("ble.read.pressure", I18n.format("%.1f hPa", (p + 50_000) / 100.0));
            }
            int power = u16be(d, 13);
            if ((power >> 5) != 0x7FF) {
                put("ble.read.voltage", I18n.format("%.3f V", ((power >> 5) + 1600) / 1000.0));
            }
        } else if (d.length >= 14 && d[0] == 3) { // RAWv1
            put("ble.read.format", "Ruuvi RAWv1");
            put("ble.read.humidity", I18n.format("%.1f %%", (d[1] & 0xFF) * 0.5));
            int whole = d[2] & 0x7F;
            double temperature = whole + (d[3] & 0xFF) / 100.0;
            put("ble.read.temperature", I18n.format("%.2f °C", (d[2] & 0x80) != 0 ? -temperature : temperature));
            put("ble.read.pressure", I18n.format("%.1f hPa", (u16be(d, 4) + 50_000) / 100.0));
            put("ble.read.voltage", I18n.format("%.3f V", u16be(d, 12) / 1000.0));
        }
    }

    /** BTHome v2 (bthome.io): device info byte, then a sequence of object ID and value (little endian). */
    private void bthome(byte[] d) {
        if (d.length < 1) {
            return;
        }
        put("ble.read.format", "BTHome v" + ((d[0] & 0xFF) >> 5));
        if ((d[0] & 0x01) != 0) {
            put("ble.read.encrypted", Text.of("common.yes"));
            return;
        }
        int p = 1;
        while (p < d.length) {
            int id = d[p] & 0xFF;
            int size = bthomeSize(id);
            if ((id == 0x53 || id == 0x54) && p + 1 < d.length) {
                size = 1 + (d[p + 1] & 0xFF); // text and raw: length byte, then the content
            }
            if (size < 0 || p + 1 + size > d.length) {
                break; // unknown object: length unknown, rest cannot be parsed
            }
            bthomeObject(id, d, p + 1);
            p += 1 + size;
        }
    }

    private static int bthomeSize(int id) {
        return switch (id) {
            case 0x00, 0x01, 0x09, 0x2E, 0x2F, 0x3A, 0x46, 0x57, 0x58, 0x59, 0x60, 0x64, 0x65, 0x67 -> 1;
            case 0x02, 0x03, 0x06, 0x07, 0x08, 0x0C, 0x0D, 0x0E, 0x12, 0x13, 0x14, 0x3C, 0x3D, 0x3F, 0x40, 0x41, 0x43,
                    0x44, 0x45, 0x47, 0x48, 0x49, 0x4A, 0x51, 0x52, 0x56, 0x5A, 0x5D, 0x5E, 0x5F, 0x61, 0x66, 0xF0 -> 2;
            case 0x04, 0x05, 0x0A, 0x0B, 0x42, 0x4B, 0xF2 -> 3;
            case 0x3E, 0x4C, 0x4D, 0x4E, 0x4F, 0x50, 0x55, 0x5B, 0x5C, 0x62, 0x63, 0xF1 -> 4;
            default -> id >= 0x0F && id <= 0x2D ? 1 : -1; // binary sensors (0x12 to 0x14 see above)
        };
    }

    private void bthomeObject(int id, byte[] d, int p) {
        switch (id) {
            case 0x01 -> put("ble.read.battery", (d[p] & 0xFF) + " %");
            case 0x02 -> put("ble.read.temperature", I18n.format("%.2f °C", (short) u16le(d, p) / 100.0));
            case 0x45 -> put("ble.read.temperature", I18n.format("%.1f °C", (short) u16le(d, p) / 10.0));
            case 0x03 -> put("ble.read.humidity", I18n.format("%.2f %%", u16le(d, p) / 100.0));
            case 0x2E -> put("ble.read.humidity", (d[p] & 0xFF) + " %");
            case 0x04 -> put("ble.read.pressure", I18n.format("%.2f hPa", u24le(d, p) / 100.0));
            case 0x05 -> put("ble.read.illuminance", I18n.format("%.0f lx", u24le(d, p) / 100.0));
            case 0x08 -> put("ble.read.dewPoint", I18n.format("%.2f °C", (short) u16le(d, p) / 100.0));
            case 0x0C -> put("ble.read.voltage", I18n.format("%.3f V", u16le(d, p) / 1000.0));
            case 0x12 -> put("ble.read.co2", u16le(d, p) + " ppm");
            case 0x13 -> put("ble.read.voc", u16le(d, p) + " µg/m³");
            case 0x0D -> put("ble.read.pm25", u16le(d, p) + " µg/m³");
            case 0x0E -> put("ble.read.pm10", u16le(d, p) + " µg/m³");
            case 0x14 -> put("ble.read.moisture", I18n.format("%.2f %%", u16le(d, p) / 100.0));
            case 0x2F -> put("ble.read.moisture", (d[p] & 0xFF) + " %");
            case 0x2D -> put("ble.read.window", Text.of(d[p] != 0 ? "ble.read.open" : "ble.read.closed"));
            case 0x57 -> put("ble.read.temperature", d[p] + " °C");
            case 0x58 -> put("ble.read.temperature", I18n.format("%.1f °C", d[p] * 0.35));
            case 0x4A -> put("ble.read.voltage", I18n.format("%.1f V", u16le(d, p) / 10.0));
            case 0x0A -> put("ble.read.energy", I18n.format("%.3f kWh", u24le(d, p) / 1000.0));
            case 0x4D -> put("ble.read.energy", I18n.format("%.3f kWh", u32le(d, p) / 1000.0));
            case 0x0B -> put("ble.read.power", I18n.format("%.2f W", u24le(d, p) / 100.0));
            case 0x5C -> put("ble.read.power", I18n.format("%.2f W", (int) u32le(d, p) / 100.0));
            case 0x43 -> put("ble.read.current", I18n.format("%.3f A", u16le(d, p) / 1000.0));
            case 0x5D -> put("ble.read.current", I18n.format("%.3f A", (short) u16le(d, p) / 1000.0));
            case 0x46 -> put("ble.read.uvIndex", I18n.format("%.1f", (d[p] & 0xFF) / 10.0));
            case 0x1A -> put("ble.read.door", Text.of(d[p] != 0 ? "ble.read.open" : "ble.read.closed"));
            case 0x11 -> put("ble.read.opening", Text.of(d[p] != 0 ? "ble.read.open" : "ble.read.closed"));
            case 0x21 -> put("ble.read.motion", Text.of(d[p] != 0 ? "common.yes" : "common.no"));
            case 0x15 -> put("ble.read.batteryLow", Text.of(d[p] != 0 ? "common.yes" : "common.no"));
            default -> {
            }
        }
    }

    /** Xiaomi thermometer (LYWSD03MMC and others) with ATC1441 or pvvx firmware, service data 0x181A. */
    private void xiaomiCustom(byte[] d) {
        if (d.length == 13) { // ATC1441, big endian
            put("ble.read.format", "ATC1441");
            put("ble.read.temperature", I18n.format("%.1f °C", (short) u16be(d, 6) / 10.0));
            put("ble.read.humidity", (d[8] & 0xFF) + " %");
            put("ble.read.battery", (d[9] & 0xFF) + " %");
            put("ble.read.voltage", I18n.format("%.3f V", u16be(d, 10) / 1000.0));
        } else if (d.length == 15) { // pvvx, little endian
            put("ble.read.format", "pvvx");
            put("ble.read.temperature", I18n.format("%.2f °C", (short) u16le(d, 6) / 100.0));
            put("ble.read.humidity", I18n.format("%.2f %%", u16le(d, 8) / 100.0));
            put("ble.read.battery", (d[12] & 0xFF) + " %");
            put("ble.read.voltage", I18n.format("%.3f V", u16le(d, 10) / 1000.0));
        }
    }

    private static Text uptime(long seconds) {
        long days = seconds / 86_400;
        long hours = seconds / 3600 % 24;
        long minutes = seconds / 60 % 60;
        return days > 0 ? Text.of("ble.read.uptimeDays", Long.toString(days), Long.toString(hours))
                : Text.of("ble.read.uptimeHours", Long.toString(hours), Long.toString(minutes));
    }

    private static String uuid(byte[] d, int p) {
        String h = hex(d, p, 16).toLowerCase();
        return h.substring(0, 8) + "-" + h.substring(8, 12) + "-" + h.substring(12, 16) + "-" + h.substring(16, 20)
                + "-" + h.substring(20);
    }

    private static String hex(byte[] d, int p, int n) {
        StringBuilder sb = new StringBuilder(2 * n);
        for (int i = 0; i < n; i++) {
            sb.append(I18n.format("%02X", d[p + i] & 0xFF));
        }
        return sb.toString();
    }

    private static int u16be(byte[] b, int p) {
        return (b[p] & 0xFF) << 8 | (b[p + 1] & 0xFF);
    }

    private static long u32be(byte[] b, int p) {
        return (long) u16be(b, p) << 16 | u16be(b, p + 2);
    }

    private static int u16le(byte[] b, int p) {
        return (b[p] & 0xFF) | (b[p + 1] & 0xFF) << 8;
    }

    private static long u32le(byte[] b, int p) {
        return u16le(b, p) | (long) u16le(b, p + 2) << 16;
    }

    private static int u24le(byte[] b, int p) {
        return u16le(b, p) | (b[p + 2] & 0xFF) << 16;
    }
}
