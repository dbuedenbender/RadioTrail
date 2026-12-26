package io.github.dbuedenbender.radiotrail.wifi;

import java.time.Instant;

/**
 * History value.
 *
 * @param rssi  of the current connection, NaN if not connected or not reported
 * @param bssid of the access point in use, null if not connected
 */
public record WifiSample(Instant time, double rssi, String bssid, int accessPointCount) {
}
