package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class GattCodecTest {

    private static byte[] standardUuid(int uuid) {
        byte[] g = {0, 0, 0, 0, 0, 0, 0x00, 0x10, (byte) 0x80, 0x00, 0x00, (byte) 0x80, 0x5F, (byte) 0x9B, 0x34, (byte) 0xFB};
        g[0] = (byte) uuid;
        g[1] = (byte) (uuid >> 8);
        return g;
    }

    @Test
    void standardUuidUsesShortName() {
        assertEquals("Device Info", GattCodec.uuidName(standardUuid(0x180A)));
        assertEquals("1234", GattCodec.uuidName(standardUuid(0x1234)));
    }

    @Test
    void customUuidIsFormattedInFull() {
        byte[] g = {0x78, 0x56, 0x34, 0x12, 0x01, 0x00, 0x02, 0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, (byte) 0x88};
        assertEquals("12345678-0001-0002-1122-334455667788", GattCodec.uuidName(g));
    }

    @Test
    void pnpIdAndTextOrHexPayload() {
        Locale original = I18n.locale();
        I18n.use(Locale.ENGLISH);
        try {
            Text pnp = GattCodec.pnpId(new byte[] {1, 0x06, 0x00, 0x34, 0x12, 0x02, 0x01});
            assertEquals("Microsoft, product 0x1234, version 0x0102", I18n.t(pnp));
            assertEquals("Sensor 1", GattCodec.text("Sensor 1\0".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            assertEquals("01 02 FF", GattCodec.text(new byte[] {1, 2, (byte) 0xFF}));
        } finally {
            I18n.use(original);
        }
    }
}
