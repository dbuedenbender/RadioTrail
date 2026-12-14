package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** Wi-Fi calculations: frequency → channel and band, distance from the RSSI, PHY type → standard. */
final class WifiMath {

    /** Assumptions for the distance estimate: 20 dBm transmit power, path loss exponent 3 (indoors). */
    private static final double ASSUMED_TX_POWER_DBM = 20.0;
    private static final double PATH_LOSS_EXPONENT = 3.0;

    private WifiMath() {
    }

    /** Log-distance model; only usable as a rough order of magnitude. */
    static double estimateDistance(int rssi, int frequencyMHz) {
        if (frequencyMHz <= 0) {
            return Double.NaN;
        }
        double freeSpaceLoss1m = 20 * Math.log10(frequencyMHz) - 27.55;
        return Math.pow(10, (ASSUMED_TX_POWER_DBM - freeSpaceLoss1m - rssi) / (10 * PATH_LOSS_EXPONENT));
    }

    /** Like {@link #estimateDistance}, rounded to meters; null without a known frequency. */
    static Integer roundedDistance(int rssi, int frequencyMHz) {
        double d = estimateDistance(rssi, frequencyMHz);
        return Double.isNaN(d) ? null : (int) Math.round(d);
    }

    static int channel(int f) {
        if (f == 2484) {
            return 14;
        }
        if (f >= 2412 && f < 2484) {
            return (f - 2407) / 5;
        }
        if (f == 5935) {
            return 2; // 6 GHz, channel 2 lies outside the 20 MHz grid
        }
        if (f >= 5955 && f <= 7115) {
            return (f - 5950) / 5;
        }
        if (f >= 5160 && f <= 5895) {
            return (f - 5000) / 5;
        }
        return 0;
    }

    static String band(int f) {
        if (f < 3000) {
            return "2.4 GHz";
        }
        if (f >= 45_000) {
            return "60 GHz";
        }
        return f >= 5925 ? "6 GHz" : "5 GHz";
    }

    static Text phyName(int phy) {
        return switch (phy) {
            case 4 -> Text.literal("802.11a");
            case 5 -> Text.literal("802.11b");
            case 6 -> Text.literal("802.11g");
            case 7 -> Text.literal("Wi-Fi 4 (n)");
            case 8 -> Text.literal("Wi-Fi 5 (ac)");
            case 9 -> Text.literal("802.11ad");
            case 10 -> Text.literal("Wi-Fi 6 (ax)");
            case 11 -> Text.literal("Wi-Fi 7 (be)");
            default -> Text.of("common.unknown");
        };
    }
}
