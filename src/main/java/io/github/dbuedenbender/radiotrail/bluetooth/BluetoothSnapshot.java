package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.List;

/**
 * Result of a Bluetooth pass. {@code error} is null if everything worked.
 *
 * @param scanning the BLE scan is currently running
 */
public record BluetoothSnapshot(Instant time, BluetoothAdapter adapter, boolean scanning,
        List<BleDevice> devices, List<PairedDevice> paired, Text error) {

    public BluetoothSnapshot {
        devices = List.copyOf(devices);
        paired = List.copyOf(paired);
    }

    static BluetoothSnapshot error(Text message) {
        return new BluetoothSnapshot(Instant.now(), null, false, List.of(), List.of(), message);
    }
}
