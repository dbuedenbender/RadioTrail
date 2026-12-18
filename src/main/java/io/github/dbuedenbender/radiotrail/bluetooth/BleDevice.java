package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A device visible via Bluetooth Low Energy (advertisements of the last few seconds). Optional values are null.
 *
 * @param rawAddress              48-bit address as a number (for connecting and live search)
 * @param randomAddress           random (privacy) address instead of a public one
 * @param addressType             public or random (privacy) address as text
 * @param kind                    detected device type (iBeacon, Find My, Swift Pair …), null if unknown
 * @param beacon                  beacon or tracker (iBeacon, Eddystone, AirTag, Tile …)
 * @param rssi                    smoothed signal strength in dBm
 * @param txPower                 advertised transmit power in dBm (TX Power Level)
 * @param estimatedDistanceMeters rough estimate from the RSSI
 * @param services                advertised GATT services
 * @param readings                beacon identifiers and readings sent along (label → value)
 * @param advertisements          number of advertisements received
 */
public record BleDevice(
        String address,
        long rawAddress,
        boolean randomAddress,
        Text addressType,
        String name,
        Text kind,
        boolean beacon,
        String manufacturer,
        int rssi,
        Integer txPower,
        double estimatedDistanceMeters,
        boolean connectable,
        String services,
        Map<Text, Text> readings,
        int advertisements,
        Instant firstSeen,
        Instant lastSeen) {

    public BleDevice {
        readings = Collections.unmodifiableMap(new LinkedHashMap<>(readings));
    }

    /** Readings on a single line, null if none are sent. */
    public Text readingsSummary() {
        return Readings.summary(readings);
    }

    /**
     * Address stays the same for a longer time (public or static random); changing privacy addresses
     * are not suitable for recognizing a device again.
     */
    public boolean stableAddress() {
        return rawAddress != 0 && (!randomAddress || ((rawAddress >> 46) & 0x03) == 0x03);
    }
}
