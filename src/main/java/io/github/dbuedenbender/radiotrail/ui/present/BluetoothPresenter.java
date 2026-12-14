package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Display values for the Bluetooth page: summary and distribution by type or manufacturer. */
public final class BluetoothPresenter {

    /** From this RSSI on, a device counts as a strong signal (bar lists). */
    public static final int STRONG_SIGNAL_DBM = -70;
    /** More bars become cluttered; the rest ends up under "Other". */
    public static final int MAX_CATEGORIES = 12;

    private BluetoothPresenter() {
    }

    /** Display name: name, otherwise detected type, otherwise address. */
    public static String label(BleDevice d) {
        return d.name() != null ? d.name() : d.kind() != null ? I18n.t(d.kind()) : d.address();
    }

    public static String summary(List<BleDevice> devices, int sightings) {
        if (devices.isEmpty()) {
            return I18n.t("ble.summary.none");
        }
        long named = devices.stream().filter(d -> d.name() != null).count();
        long beacons = devices.stream().filter(BleDevice::beacon).count();
        long connectable = devices.stream().filter(BleDevice::connectable).count();
        BleDevice strongest = devices.stream().max(Comparator.comparingInt(BleDevice::rssi)).orElseThrow();
        return I18n.t("ble.summary", Integer.toString(devices.size()), Long.toString(named), Long.toString(beacons),
                Long.toString(connectable), Integer.toString(strongest.rssi()), label(strongest))
                + I18n.t("summary.sightings", Integer.toString(sightings));
    }

    /** Devices per detected type; without a type under "not detected". */
    public static Map<String, int[]> byKind(List<BleDevice> devices) {
        return Categories.count(devices, d -> d.kind() != null ? I18n.t(d.kind()) : I18n.t("ble.kind.unknown"),
                BleDevice::rssi, STRONG_SIGNAL_DBM, MAX_CATEGORIES, I18n.t("ble.other"));
    }

    /** Devices per manufacturer; without manufacturer data under "not specified". */
    public static Map<String, int[]> byManufacturer(List<BleDevice> devices) {
        return Categories.count(devices, d -> d.manufacturer() != null ? d.manufacturer() : I18n.t("ble.manufacturer.none"),
                BleDevice::rssi, STRONG_SIGNAL_DBM, MAX_CATEGORIES, I18n.t("ble.other"));
    }
}
