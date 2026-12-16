package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.StringJoiner;

/** Parsing of the 802.11 Information Elements of a beacon/probe response. */
final class InfoElements {
    boolean ht;
    boolean vht;
    boolean he;
    boolean eht;
    Integer htWidth;
    Integer vhtWidth;
    Integer heWidth;
    Integer ehtWidth;
    Integer stations;
    Integer utilization255;
    String country;
    boolean rsn;
    boolean wpa1;
    boolean mfpRequired;
    boolean dot11k;
    boolean dot11v;
    boolean dot11r;
    boolean ftmResponder;
    final Set<Integer> akms = new HashSet<>();
    private final VendorElements vendor = new VendorElements();

    static InfoElements parse(byte[] b) {
        InfoElements ie = new InfoElements();
        int i = 0;
        while (i + 2 <= b.length) {
            int id = b[i] & 0xFF;
            int len = b[i + 1] & 0xFF;
            int start = i + 2;
            if (start + len > b.length) {
                break;
            }
            ie.element(id, b, start, len);
            i = start + len;
        }
        return ie;
    }

    private void element(int id, byte[] b, int s, int len) {
        switch (id) {
            case 7 -> { // Country
                if (len >= 2) {
                    country = new String(b, s, 2, StandardCharsets.US_ASCII).trim();
                }
            }
            case 11 -> { // BSS Load
                if (len >= 3) {
                    stations = u16(b, s);
                    utilization255 = b[s + 2] & 0xFF;
                }
            }
            case 45 -> ht = true;
            case 48 -> parseRsn(b, s, len);
            case 54 -> dot11r = true; // Mobility Domain (Fast Transition)
            case 61 -> { // HT Operation
                ht = true;
                if (len >= 2) {
                    boolean secondary = (b[s + 1] & 0x03) != 0;
                    boolean anyWidth = (b[s + 1] & 0x04) != 0;
                    htWidth = secondary && anyWidth ? 40 : 20;
                }
            }
            case 70 -> dot11k = true; // RM Enabled Capabilities
            case 127 -> { // Extended Capabilities
                dot11v = bit(b, s, len, 19);       // BSS Transition
                ftmResponder = bit(b, s, len, 70); // Fine Timing Measurement Responder
            }
            case 133 -> vendor.ciscoCcx(b, s, len);
            case 191 -> vht = true;
            case 192 -> { // VHT Operation
                vht = true;
                if (len >= 3) {
                    int width = b[s] & 0xFF;
                    int segment1 = b[s + 2] & 0xFF;
                    vhtWidth = switch (width) {
                        case 1 -> segment1 != 0 ? 160 : 80;
                        case 2, 3 -> 160;
                        default -> null;
                    };
                }
            }
            case 221 -> { // Vendor Specific: Microsoft WPA, access point name
                vendor.vendorSpecific(b, s, len);
                if (len >= 4 && (b[s] & 0xFF) == 0x00 && (b[s + 1] & 0xFF) == 0x50
                        && (b[s + 2] & 0xFF) == 0xF2 && (b[s + 3] & 0xFF) == 0x01) {
                    wpa1 = true;
                }
            }
            case 255 -> extension(b, s, len);
            default -> {
            }
        }
    }

    private void extension(byte[] b, int s, int len) {
        if (len < 1) {
            return;
        }
        int d = s + 1;
        int dl = len - 1;
        switch (b[s] & 0xFF) {
            case 35 -> he = true;
            case 36 -> {
                he = true;
                heOperation(b, d, dl);
            }
            case 106 -> {
                eht = true;
                ehtOperation(b, d, dl);
            }
            case 108 -> eht = true;
            default -> {
            }
        }
    }

    private void heOperation(byte[] b, int d, int dl) {
        if (dl < 6) {
            return;
        }
        int params = (b[d] & 0xFF) | (b[d + 1] & 0xFF) << 8 | (b[d + 2] & 0xFF) << 16;
        int offset = d + 6; // Parameter (3), BSS Color (1), Basic HE-MCS (2)
        if ((params & (1 << 14)) != 0) {
            offset += 3; // VHT Operation Information
        }
        if ((params & (1 << 15)) != 0) {
            offset += 1; // Co-Hosted BSS
        }
        if ((params & (1 << 17)) != 0 && offset + 2 <= d + dl) { // 6 GHz Operation Information
            heWidth = switch (b[offset + 1] & 0x03) {
                case 0 -> 20;
                case 1 -> 40;
                case 2 -> 80;
                default -> 160;
            };
        }
    }

    private void ehtOperation(byte[] b, int d, int dl) {
        // Parameter (1), Basic EHT-MCS (4), optional Information: Control, CCFS0, CCFS1
        if (dl >= 8 && (b[d] & 0x01) != 0) {
            ehtWidth = switch (b[d + 5] & 0x07) {
                case 0 -> 20;
                case 1 -> 40;
                case 2 -> 80;
                case 3 -> 160;
                case 4 -> 320;
                default -> null;
            };
        }
    }

    private void parseRsn(byte[] b, int s, int len) {
        rsn = true;
        int end = s + len;
        int p = s + 2 + 4; // Version, Group Cipher
        if (p + 2 > end) {
            return;
        }
        p += 2 + 4 * u16(b, p); // Pairwise Ciphers
        if (p + 2 > end) {
            return;
        }
        int akmCount = u16(b, p);
        p += 2;
        for (int k = 0; k < akmCount && p + 4 <= end; k++, p += 4) {
            if ((b[p] & 0xFF) == 0x00 && (b[p + 1] & 0xFF) == 0x0F && (b[p + 2] & 0xFF) == 0xAC) {
                akms.add(b[p + 3] & 0xFF);
            }
        }
        if (p + 2 <= end) {
            mfpRequired = (u16(b, p) & 0x40) != 0;
        }
    }

    Text security(boolean privacy) {
        if (rsn) {
            boolean sae = akms.contains(8) || akms.contains(9) || akms.contains(24) || akms.contains(25);
            boolean psk = akms.contains(2) || akms.contains(4) || akms.contains(6);
            boolean suiteB = akms.contains(12) || akms.contains(13);
            boolean enterprise = akms.contains(1) || akms.contains(3) || akms.contains(5) || akms.contains(11);
            if (suiteB) {
                return Text.literal("WPA3-Enterprise 192-bit");
            }
            if (sae && psk) {
                return Text.literal("WPA2/WPA3-Personal");
            }
            if (sae) {
                return Text.literal("WPA3-Personal");
            }
            if (akms.contains(18)) {
                return Text.literal("OWE (Enhanced Open)");
            }
            if (enterprise) {
                return Text.literal(mfpRequired ? "WPA3-Enterprise" : "WPA2-Enterprise");
            }
            if (psk) {
                return Text.literal(wpa1 ? "WPA/WPA2-Personal" : "WPA2-Personal");
            }
            return Text.literal("WPA2");
        }
        if (wpa1) {
            return Text.of("wifi.sec.wpaLegacy");
        }
        return privacy ? Text.of("wifi.sec.wep") : Text.of("wifi.sec.open");
    }

    Text standard(String band, int phyType) {
        if (eht) {
            return Text.literal("Wi-Fi 7 (be)");
        }
        if (he) {
            return Text.literal(band.startsWith("6") ? "Wi-Fi 6E (ax)" : "Wi-Fi 6 (ax)");
        }
        if (vht) {
            return Text.literal("Wi-Fi 5 (ac)");
        }
        if (ht) {
            return Text.literal("Wi-Fi 4 (n)");
        }
        return WifiMath.phyName(phyType);
    }

    Integer channelWidthMHz() {
        if (ehtWidth != null) {
            return ehtWidth;
        }
        if (heWidth != null) {
            return heWidth;
        }
        if (vhtWidth != null) {
            return vhtWidth;
        }
        return htWidth != null ? htWidth : 20;
    }

    Integer utilizationPercent() {
        return utilization255 == null ? null : (int) Math.round(utilization255 * 100.0 / 255);
    }

    String accessPointName() {
        return vendor.accessPointName();
    }

    String roaming() {
        StringJoiner joiner = new StringJoiner("/");
        if (dot11k) {
            joiner.add("k");
        }
        if (dot11v) {
            joiner.add("v");
        }
        if (dot11r) {
            joiner.add("r");
        }
        return joiner.length() == 0 ? null : joiner.toString();
    }

    private static int u16(byte[] b, int p) {
        return (b[p] & 0xFF) | (b[p + 1] & 0xFF) << 8;
    }

    private static boolean bit(byte[] b, int s, int len, int n) {
        int index = n / 8;
        return index < len && ((b[s + index] >> (n % 8)) & 1) == 1;
    }
}
