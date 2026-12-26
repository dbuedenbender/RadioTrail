package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.cellular.Cell;
import io.github.dbuedenbender.radiotrail.cellular.CellularSnapshot;
import io.github.dbuedenbender.radiotrail.cellular.ModemInfo;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Presenter texts in English. */
class TextPresenterTest {

    private static final Instant T = Instant.parse("2026-12-16T10:00:00Z");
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

    private static BleDevice ble(String address, String name, Text kind, boolean beacon, String manufacturer, int rssi,
            boolean connectable) {
        return new BleDevice(address, 1, false, Text.literal("public"), name, kind, beacon, manufacturer, rssi, null, 1,
                connectable, null, Map.of(), 1, T, T);
    }

    @Test
    void bluetoothLabelFallsBackToKindThenAddress() {
        assertEquals("Tag", BluetoothPresenter.label(ble("AA", "Tag", Text.literal("iBeacon"), true, null, -50, false)));
        assertEquals("iBeacon", BluetoothPresenter.label(ble("AA", null, Text.literal("iBeacon"), true, null, -50, false)));
        assertEquals("AA", BluetoothPresenter.label(ble("AA", null, null, false, null, -50, false)));
    }

    @Test
    void bluetoothSummaryNamesTheStrongestDevice() {
        assertEquals("No Bluetooth LE devices visible.", BluetoothPresenter.summary(List.of(), 0));
        List<BleDevice> devices = List.of(ble("AA", "Tag", null, true, null, -80, false),
                ble("BB", null, Text.literal("Swift Pair"), false, "Microsoft", -45, true));
        assertEquals("2 devices visible  ·  named: 1  ·  beacons/trackers: 1  ·  connectable: 1  ·  strongest signal: "
                + "-45 dBm (Swift Pair)  ·  sightings: 3", BluetoothPresenter.summary(devices, 3));
    }

    @Test
    void bluetoothCategoriesCountStrongAndWeak() {
        List<BleDevice> devices = List.of(ble("AA", null, null, false, null, -60, false),
                ble("BB", null, null, false, "Apple", -80, false), ble("CC", null, null, false, "Apple", -50, false));
        assertArrayEquals(new int[] {1, 0}, BluetoothPresenter.byKind(devices.subList(0, 1)).get("not detected"));
        Map<String, int[]> makers = BluetoothPresenter.byManufacturer(devices);
        assertArrayEquals(new int[] {1, 1}, makers.get("Apple"));
        assertArrayEquals(new int[] {1, 0}, makers.get("not specified"));
    }

    private static ModemInfo modem(String sim, Boolean radioOn) {
        return new ModemInfo("Maker", "Modem", "1", "123", ModemInfo.STATUS_READY, radioOn, 0x20, sim, null);
    }

    private static CellularSnapshot snapshot(ModemInfo modem, boolean reported, Cell... cells) {
        return new CellularSnapshot(T, modem, null, List.of(cells), reported, null);
    }

    @Test
    void cellularSummaryExplainsWhyNoCellsAreShown() {
        Cell lte = new Cell(true, Cell.LTE, null, 1L, null, null, null, -90.0, null, null, null, null, null);
        Cell nr = new Cell(false, Cell.NR, null, 2L, null, null, null, -100.0, null, null, null, null, null);
        assertEquals("", CellularPresenter.summary(snapshot(null, false), 0));
        assertEquals(I18n.t("cell.hint.noSim"), CellularPresenter.summary(snapshot(modem(null, true), false), 0));
        assertEquals(I18n.t("cell.hint.noSim"), CellularPresenter.summary(snapshot(modem(null, true), true), 0));
        assertEquals(I18n.t("cell.hint.noSim") + "\n1 cells reported  ·  serving: 0  ·  technologies: 1  ·  sightings: 3",
                CellularPresenter.summary(snapshot(modem(null, true), true, nr), 3));
        assertEquals(I18n.t("cell.hint.radioOff"), CellularPresenter.summary(snapshot(modem("89", false), false), 0));
        assertEquals(I18n.t("cell.hint.noCells"), CellularPresenter.summary(snapshot(modem("89", true), false), 0));
        assertEquals("2 cells reported  ·  serving: 1  ·  technologies: 2  ·  sightings: 5",
                CellularPresenter.summary(snapshot(modem("89", null), true, lte, nr), 5));
    }

    @Test
    void cellularStatusTexts() {
        assertEquals("ready", CellularPresenter.modemStatus(ModemInfo.STATUS_READY));
        assertEquals(I18n.t("common.unknown"), CellularPresenter.modemStatus(99));
        assertEquals("registered (roaming)", CellularPresenter.registration(4));
        assertEquals(I18n.t("common.unknown"), CellularPresenter.registration(-1));
        assertEquals("LTE, 5G SA", CellularPresenter.technologies(0xA0));
        assertEquals(I18n.t("common.unknown"), CellularPresenter.technologies(0));
        assertEquals("Pilot", CellularPresenter.signalName(Cell.CDMA));
        assertEquals("RSSI", CellularPresenter.signalName(Cell.GSM));
    }

    private static AccessPoint ap(String vendor, String deviceName) {
        return new AccessPoint("net", "AA:BB:CC:DD:EE:FF", -50, 50, 0, 6, "2,4 GHz", 20, Text.literal("ax"),
                Text.literal("WPA2"), null, null, null, null, false, false, false, 100, 10, vendor, deviceName, null);
    }

    @Test
    void wifiDeviceJoinsVendorAndName() {
        assertEquals("AVM  ·  FBox", WifiPresenter.device(ap("AVM", "FBox")));
        assertEquals("AVM", WifiPresenter.device(ap("AVM", null)));
        assertEquals("FBox", WifiPresenter.device(ap(null, "FBox")));
        assertEquals("", WifiPresenter.device(ap(null, null)));
    }
}
