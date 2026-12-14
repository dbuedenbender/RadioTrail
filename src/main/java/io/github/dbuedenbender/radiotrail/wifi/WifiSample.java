package io.github.dbuedenbender.radiotrail.wifi;

import java.time.Instant;

/** History value: RSSI of the current connection (NaN if not connected) and number of visible access points. */
public record WifiSample(Instant time, double rssi, int accessPointCount) {
}
