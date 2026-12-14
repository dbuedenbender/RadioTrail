package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Export of the visible BLE devices as CSV for Excel. */
public final class BleExport {

    private BleExport() {
    }

    public static void writeDevicesCsv(Path file, List<BleDevice> devices) throws IOException {
        Csv.write(file, I18n.t("csv.ble.header"), devices, d -> new String[] {
            Csv.text(d.name()), d.address(), Integer.toString(d.rssi()), Csv.num(d.estimatedDistanceMeters(), 1),
            Csv.text(I18n.t(d.kind())), Csv.yesNo(d.beacon()), Csv.text(d.manufacturer()), Csv.text(I18n.t(d.addressType())),
            Csv.yesNo(d.connectable()), Csv.opt(d.txPower()), Csv.text(d.services()),
            Integer.toString(d.advertisements()), d.firstSeen().toString(), d.lastSeen().toString()});
    }
}
