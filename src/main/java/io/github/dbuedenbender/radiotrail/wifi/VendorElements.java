package io.github.dbuedenbender.radiotrail.wifi;

import java.nio.charset.StandardCharsets;

/**
 * Name of the access point from manufacturer-specific beacon elements. The formats are not standardized; they follow
 * the Wireshark dissectors. Consumer routers usually only send a WPS device name or model.
 */
final class VendorElements {

    private static final int WPS_DEVICE_NAME = 0x1011;
    private static final int WPS_MODEL_NAME = 0x1023;

    private String name;
    private String wpsDeviceName;
    private String wpsModel;

    /** Configured name, otherwise the WPS device name or model; null if the access point sends none. */
    String accessPointName() {
        if (name != null) {
            return name;
        }
        return wpsDeviceName != null ? wpsDeviceName : wpsModel;
    }

    /** Element 133 (Cisco CCX): name at offset 10, up to 16 bytes. */
    void ciscoCcx(byte[] b, int s, int len) {
        if (len >= 26) {
            setName(b, s + 10, 16);
        }
    }

    /** Element 221: OUI (3 bytes), then manufacturer-specific data. */
    void vendorSpecific(byte[] b, int s, int len) {
        if (len < 4) {
            return;
        }
        int oui = (b[s] & 0xFF) << 16 | (b[s + 1] & 0xFF) << 8 | (b[s + 2] & 0xFF);
        int d = s + 3;
        int dl = len - 3;
        switch (oui) {
            case 0x0050F2 -> { // Microsoft, type 4 = WPS
                if (b[d] == 4) {
                    wps(b, d + 1, d + dl);
                }
            }
            case 0x004096 -> typedName(b, d, dl, 47); // Cisco Aironet, Meraki
            case 0x000B86 -> subtypedName(b, d, dl, 3); // Aruba
            case 0x00E0FC -> subtypedName(b, d, dl, 1); // Huawei
            case 0x00156D, 0x5C5B35, 0xDC0856, 0x3CB9A6 -> typedName(b, d, dl, 1); // Ubiquiti, Mist, Alcatel, Belden
            case 0x48D017 -> typedName(b, d, dl, 2); // Telecom Infra Project
            case 0x001392 -> typedName(b, d, dl, 3); // Ruckus
            case 0x1422DB -> typedName(b, d, dl, 5); // eero
            case 0x001174 -> typedName(b, d, dl, 6); // Arista
            case 0x848094 -> typedName(b, d, dl, 0); // Meter
            case 0x00A0F8 -> { // Extreme: subtype 1, 7 unknown bytes, length, name
                if (dl > 9 && b[d] == 1) {
                    setName(b, d + 9, Math.min(b[d + 8] & 0xFF, dl - 9));
                }
            }
            case 0x00090F -> fortinet(b, d, d + dl);
            default -> {
            }
        }
    }

    /** Type (1), name. */
    private void typedName(byte[] b, int d, int dl, int type) {
        if (b[d] == type) {
            setName(b, d + 1, dl - 1);
        }
    }

    /** Type (1), subtype (1), one unknown byte, name. */
    private void subtypedName(byte[] b, int d, int dl, int subtype) {
        if (dl > 3 && b[d + 1] == subtype) {
            setName(b, d + 3, dl - 3);
        }
    }

    /** Subtype 10 (2, little endian), then fields of type (1), length (1), value; type 1 is the name. */
    private void fortinet(byte[] b, int d, int end) {
        if (end - d < 2 || b[d] != 10 || b[d + 1] != 0) {
            return;
        }
        for (int p = d + 2; p + 2 <= end; ) {
            int length = b[p + 1] & 0xFF;
            if (p + 2 + length > end) {
                return;
            }
            if (b[p] == 1) {
                setName(b, p + 2, length);
            }
            p += 2 + length;
        }
    }

    /** Wi-Fi Protected Setup: fields of type (2), length (2), value, big endian. */
    private void wps(byte[] b, int start, int end) {
        for (int p = start; p + 4 <= end; ) {
            int type = (b[p] & 0xFF) << 8 | (b[p + 1] & 0xFF);
            int length = (b[p + 2] & 0xFF) << 8 | (b[p + 3] & 0xFF);
            if (p + 4 + length > end) {
                return;
            }
            if (type == WPS_DEVICE_NAME) {
                wpsDeviceName = text(b, p + 4, length);
            } else if (type == WPS_MODEL_NAME) {
                wpsModel = text(b, p + 4, length);
            }
            p += 4 + length;
        }
    }

    private void setName(byte[] b, int s, int len) {
        String text = text(b, s, len);
        if (text != null) {
            name = text;
        }
    }

    /** Text up to the first NUL; null if it is empty or not readable text. */
    private static String text(byte[] b, int s, int len) {
        int end = s;
        while (end < s + len && b[end] != 0) {
            end++;
        }
        String text = new String(b, s, end - s, StandardCharsets.UTF_8).strip();
        boolean readable = text.chars().noneMatch(c -> Character.isISOControl(c) || c == '\uFFFD');
        return text.isEmpty() || !readable ? null : text;
    }
}
