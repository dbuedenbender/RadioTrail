package io.github.dbuedenbender.radiotrail.bluetooth;

import java.time.Duration;

/** Source for BLE advertisements and adapter data. The Windows implementation is {@link BluetoothScanner}. */
public interface BleSource extends AutoCloseable {

    /** Called for every received advertisement, on an arbitrary thread. */
    interface Listener {
        void received(long address, int rssi);
    }

    /** @param maxAge devices not heard from for this long drop out of the list */
    BluetoothSnapshot snapshot(Duration maxAge);

    /** Discards all devices seen so far. */
    void clear();

    @Override
    void close();
}
