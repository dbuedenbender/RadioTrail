package io.github.dbuedenbender.radiotrail.gnss;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import com.sun.jna.platform.win32.Guid.GUID;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeviceInspectorTest {

    private final Locale original = I18n.locale();

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    @Test
    void guidIsWrittenInWindowsMemoryLayout() {
        byte[] expected = {0x4E, 0x25, 0x5C, (byte) 0xA4, 0x1C, (byte) 0xDF, (byte) 0xFD, 0x4E,
            (byte) 0x80, 0x20, 0x67, (byte) 0xD1, 0x46, (byte) 0xA8, 0x50, (byte) 0xE0};
        assertArrayEquals(expected, DeviceInspector.nativeBytes(new GUID("{A45C254E-DF1C-4EFD-8020-67D146A850E0}")));
    }

    @ParameterizedTest
    @CsvSource({
        "'PCI\\VEN_14C3&DEV_4D75&SUBSYS_00000000', MediaTek (14C3)",
        "'USB\\VID_1199&PID_9091', Sierra Wireless (1199)",
        "'pci\\ven_8086&dev_2725', Intel (8086)"})
    void chipVendorFromHardwareId(String hardwareId, String expected) {
        assertEquals(expected, I18n.t(DeviceInspector.chipVendor(hardwareId)));
    }

    @Test
    void unknownVendor() {
        I18n.use(Locale.ENGLISH);
        assertEquals("unknown (ABCD)", I18n.t(DeviceInspector.chipVendor("PCI\\VEN_ABCD&DEV_0001")));
    }

    @Test
    void hardwareIdWithoutVendor() {
        assertNull(DeviceInspector.chipVendor("ACPI\\PNP0A08"));
    }

    @Test
    void categoryIsTranslated() {
        I18n.use(Locale.GERMAN);
        assertEquals("GNSS-Modul", I18n.t(new DeviceInfo("x", true, Map.of()).category()));
        assertEquals("Mobilfunkmodem", I18n.t(new DeviceInfo("x", false, Map.of()).category()));
    }
}
