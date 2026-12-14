package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/**
 * Current Wi-Fi connection of the adapter.
 *
 * @param signalQuality signal quality in %
 * @param rssi          signal strength in dBm, null if not available
 * @param rxMbps        receive rate in Mbit/s
 * @param txMbps        transmit rate in Mbit/s
 */
public record WifiConnection(
        String adapter,
        String profile,
        String ssid,
        String bssid,
        Text standard,
        int signalQuality,
        Integer rssi,
        double rxMbps,
        double txMbps,
        Integer channel,
        Text security) {
}
