package io.github.dbuedenbender.radiotrail.bluetooth;

import java.time.Instant;

/** History value: number of visible BLE devices and how many of them are beacons/trackers. */
public record BluetoothSample(Instant time, int deviceCount, int beaconCount) {
}
