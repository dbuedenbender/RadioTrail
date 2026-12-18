package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Pure decoding of GATT values (UUIDs, PnP ID and text/hex payloads), testable without Windows COM. */
final class GattCodec {

    private static final byte[] BASE = {
        (byte) 0x80, 0x00, 0x00, (byte) 0x80, 0x5F, (byte) 0x9B, 0x34, (byte) 0xFB
    };

    private GattCodec() {
    }

    /** Short name for standard UUIDs, otherwise the full UUID. */
    static String uuidName(byte[] g) {
        long data1 = (g[0] & 0xFFL) | (g[1] & 0xFFL) << 8 | (g[2] & 0xFFL) << 16 | (g[3] & 0xFFL) << 24;
        int data2 = (g[4] & 0xFF) | (g[5] & 0xFF) << 8;
        int data3 = (g[6] & 0xFF) | (g[7] & 0xFF) << 8;
        boolean standard = data1 <= 0xFFFF && data2 == 0 && data3 == 0x1000;
        for (int i = 0; standard && i < BASE.length; i++) {
            standard = g[8 + i] == BASE[i];
        }
        if (standard) {
            return Advertisement.uuid16((int) data1);
        }
        StringBuilder sb = new StringBuilder(I18n.format("%08x-%04x-%04x-", data1, data2, data3));
        for (int i = 8; i < 16; i++) {
            if (i == 10) {
                sb.append('-');
            }
            sb.append(I18n.format("%02x", g[i] & 0xFF));
        }
        return sb.toString();
    }

    /** PnP ID (0x2A50): source, vendor ID, product ID, version. */
    static Text pnpId(byte[] v) {
        if (v.length < 7) {
            return Text.literal(text(v));
        }
        int vendor = (v[1] & 0xFF) | (v[2] & 0xFF) << 8;
        int product = (v[3] & 0xFF) | (v[4] & 0xFF) << 8;
        int version = (v[5] & 0xFF) | (v[6] & 0xFF) << 8;
        String vendorName = v[0] == 1 ? Advertisement.company(vendor) : I18n.format("USB 0x%04X", vendor);
        return Text.of("gatt.pnpValue", vendorName, I18n.format("0x%04X", product), I18n.format("0x%04X", version));
    }

    static String text(byte[] v) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(v)).toString().replace("\0", "").trim();
            if (!s.isEmpty() && s.chars().allMatch(c -> c >= 0x20 && c != 0x7F)) {
                return s;
            }
        } catch (CharacterCodingException e) {
            // binary payload: fall through to hex
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : v) {
            hex.append(I18n.format("%02X ", b & 0xFF));
        }
        return hex.toString().trim();
    }
}
