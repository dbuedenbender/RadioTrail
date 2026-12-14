package io.github.dbuedenbender.radiotrail.track;

/**
 * Radio environment at the time of a sample. The position service receives it from outside
 * so that {@code track} does not depend on the radio packages.
 *
 * @param wifiAccessPoints number of visible Wi-Fi access points, -1 if unknown
 * @param wifiRssi         RSSI of the Wi-Fi connection in dBm, NaN if not connected
 */
public record RadioContext(int wifiAccessPoints, double wifiRssi) {

    public static final RadioContext NONE = new RadioContext(-1, Double.NaN);
}
