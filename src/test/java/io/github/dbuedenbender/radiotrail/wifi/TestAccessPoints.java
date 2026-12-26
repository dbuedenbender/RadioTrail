package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;

import java.time.Instant;
import java.util.List;

/** Test data for access points. */
public final class TestAccessPoints {

    private TestAccessPoints() {
    }

    public static AccessPoint ap(String ssid, String bssid, int rssi, int frequencyMHz, int widthMHz, Text security,
            Integer utilizationPercent, boolean connected) {
        return new AccessPoint(ssid, bssid, rssi, 80, frequencyMHz, WifiMath.channel(frequencyMHz),
                WifiMath.band(frequencyMHz), widthMHz, Text.literal("Wi-Fi 6 (ax)"), security, null, utilizationPercent,
                "DE", "k/v", false, connected, false, 102, WifiMath.roundedDistance(rssi, frequencyMHz), "Maker", null, null);
    }

    public static AccessPoint ap(String ssid, String bssid, int rssi, int frequencyMHz) {
        return ap(ssid, bssid, rssi, frequencyMHz, 20, Text.literal("WPA2-Personal"), null, false);
    }

    /** The same access point as Windows lists it, with the time of its latest frame. */
    static AccessPoint received(AccessPoint a, Instant time) {
        return new AccessPoint(a.ssid(), a.bssid(), a.rssi(), a.linkQuality(), a.frequencyMHz(), a.channel(), a.band(),
                a.channelWidthMHz(), a.standard(), a.security(), a.stations(), a.utilizationPercent(), a.country(),
                a.roaming(), a.ftm(), a.connected(), a.locallyAdministered(), a.beaconIntervalMs(),
                a.estimatedDistanceMeters(), a.vendor(), a.deviceName(), time);
    }

    public static WifiContact contact(int number, AccessPoint ap, Instant seen) {
        return new WifiContact(number, ap, true, seen, seen, WifiMath.estimateDistance(ap.rssi(), ap.frequencyMHz()),
                List.of(new SignalPoint(seen, ap.rssi())));
    }

    /** Connection to the given access point. */
    public static WifiConnection connection(AccessPoint ap) {
        return new WifiConnection("Adapter", ap.ssid(), ap.ssid(), ap.bssid(), ap.standard(), ap.linkQuality(),
                ap.rssi(), 400, 300, ap.channel(), ap.security());
    }
}
