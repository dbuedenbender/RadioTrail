package io.github.dbuedenbender.radiotrail.cellular;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.Locale;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CellMathTest {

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

    @ParameterizedTest
    @CsvSource({
        "LTE, 100, 2120.0, B1 (2100)",
        "LTE, 1300, 1815.0, B3 (1800)",
        "LTE, 6300, 806.0, B20 (800)",
        "LTE, 3100, 2655.0, B7 (2600)",
        "5G NR, 636666, 3549.99, n78 (3550)",
        "5G NR, 158200, 791.0, n20 (791)",
        "UMTS, 10700, 2140.0, I (2100)",
        "UMTS, 3011, 942.2, VIII (900)",
        "GSM, 1, 935.2, GSM 900",
        "GSM, 600, 1822.8, DCS 1800",
    })
    void bandAndFrequency(String technology, int channel, double mhz, String band) {
        assertEquals(mhz, CellMath.downlinkMHz(technology, channel), 0.01);
        assertEquals(band, CellMath.band(technology, channel));
    }

    @Test
    void unknownChannelGivesNoBand() {
        assertTrue(Double.isNaN(CellMath.downlinkMHz(Cell.LTE, 20000)));
        assertNull(CellMath.band(Cell.LTE, null));
        assertNull(CellMath.band(Cell.CDMA, 100));
    }

    @Test
    void timingAdvanceDistance() {
        assertEquals(1107, CellMath.timingAdvanceMeters(Cell.GSM, 2), 0.5);
        assertEquals(781.2, CellMath.timingAdvanceMeters(Cell.LTE, 10), 0.1);
        assertEquals(149.9, CellMath.timingAdvanceMeters(Cell.NR, 1000), 0.1);
        assertTrue(Double.isNaN(CellMath.timingAdvanceMeters(Cell.UMTS, 5)));
        assertTrue(Double.isNaN(CellMath.timingAdvanceMeters(Cell.LTE, null)));
    }

    @Test
    void operatorNames() {
        assertEquals("Telekom (DE)", CellMath.operator("26201"));
        assertEquals("262-99 (DE)", CellMath.operator("26299"));
        assertEquals("999-01", CellMath.operator("99901"));
        assertNull(CellMath.operator(" "));
    }

    @Test
    void dataClassesOfThisModem() {
        assertEquals("UMTS, HSPA, LTE, 5G SA", ModemInfo.dataClasses(188));
        assertEquals("EDGE, LTE, 5G NSA", ModemInfo.dataClasses(2 | 32 | 64));
        assertNull(ModemInfo.dataClasses(0));
    }

    @Test
    void lteSiteAndKey() {
        Cell lte = new Cell(true, Cell.LTE, "26201", 0x1E24001L, 4711, 123, 6300, -95.0, -11.0, null, 3, null, null);
        assertEquals("123456-1", lte.site());
        assertEquals("LTE/26201/4711/31604737", lte.key());
        Cell neighbour = new Cell(false, Cell.LTE, null, null, null, 77, 1300, -105.0, null, null, null, null, null);
        assertEquals("LTE/1300/77", neighbour.key());
        assertNull(new Cell(false, Cell.GSM, null, null, null, null, null, null, null, null, null, null, null).key());
    }
}
