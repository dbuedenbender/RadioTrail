package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;

/**
 * A visible access point (BSS) from the Wi-Fi scan. Optional values are null.
 *
 * @param rssi                     signal strength in dBm
 * @param linkQuality              link quality according to the driver in %
 * @param channelWidthMHz          channel width from the HT/VHT/HE/EHT Operation element
 * @param stations                 associated clients (BSS Load element)
 * @param utilizationPercent       channel utilization (BSS Load element)
 * @param roaming                  supported roaming standards 802.11k/v/r
 * @param ftm                      Fine Timing Measurement responder (Wi-Fi RTT, distance measurement)
 * @param locallyAdministered      locally administered MAC (virtual AP)
 * @param estimatedDistanceMeters  rough estimate from the RSSI; null without a known frequency
 * @param vendor                   manufacturer from the MAC address; an assumption if locallyAdministered
 * @param deviceName               name or model the access point broadcasts
 * @param received                 when the latest frame arrived; the scan list also contains older entries
 */
public record AccessPoint(
        String ssid,
        String bssid,
        int rssi,
        int linkQuality,
        int frequencyMHz,
        int channel,
        String band,
        Integer channelWidthMHz,
        Text standard,
        Text security,
        Integer stations,
        Integer utilizationPercent,
        String country,
        String roaming,
        boolean ftm,
        boolean connected,
        boolean locallyAdministered,
        int beaconIntervalMs,
        Integer estimatedDistanceMeters,
        String vendor,
        String deviceName,
        Instant received) {

    /** Network name for display; hidden networks don't send one. */
    public Text name() {
        return ssid.isEmpty() ? Text.of("wifi.hidden") : Text.literal(ssid);
    }
}
