package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Display values for the Wi-Fi page: summary and channel occupancy. */
public final class WifiPresenter {

    /** From this RSSI on, an access point counts as a strong signal (channel charts). */
    public static final int STRONG_SIGNAL_DBM = -70;

    private WifiPresenter() {
    }

    public static String summary(List<AccessPoint> aps) {
        if (aps.isEmpty()) {
            return I18n.t("wifi.summary.none");
        }
        long band24 = aps.stream().filter(ap -> ap.band().startsWith("2")).count();
        long band5 = aps.stream().filter(ap -> ap.band().startsWith("5")).count();
        long band6 = aps.stream().filter(ap -> ap.band().startsWith("6")).count();
        long networks = aps.stream().map(AccessPoint::ssid).distinct().count();
        long ftm = aps.stream().filter(AccessPoint::ftm).count();
        AccessPoint strongest = aps.stream().max(Comparator.comparingInt(AccessPoint::rssi)).orElseThrow();
        return I18n.t("wifi.summary", Integer.toString(aps.size()), Long.toString(networks), Long.toString(band24),
                Long.toString(band5), Long.toString(band6), Integer.toString(strongest.rssi()), I18n.t(strongest.name()))
                + (ftm > 0 ? I18n.t("wifi.summary.ftm", Long.toString(ftm)) : "");
    }

    /** Manufacturer and broadcast name, as far as known. */
    public static String device(AccessPoint ap) {
        return Stream.of(ap.vendor(), ap.deviceName()).filter(Objects::nonNull).collect(Collectors.joining("  ·  "));
    }

    /** 2.4 GHz: channels 1-13 always, others (e.g. 14) when needed; value = {strong, weak}. */
    public static Map<String, int[]> channels24(List<AccessPoint> aps) {
        Map<String, int[]> band24 = new LinkedHashMap<>();
        for (int ch = 1; ch <= 13; ch++) {
            band24.put(Integer.toString(ch), new int[2]);
        }
        for (AccessPoint ap : aps) {
            if (ap.band().startsWith("2")) {
                band24.computeIfAbsent(Integer.toString(ap.channel()), k -> new int[2])[strength(ap)]++;
            }
        }
        return band24;
    }

    /** 5 and 6 GHz, occupied channels only, ascending; 6 GHz channels are named "6G-x". */
    public static Map<String, int[]> channels56(List<AccessPoint> aps) {
        Map<Integer, int[]> band56 = new TreeMap<>();
        for (AccessPoint ap : aps) {
            if (!ap.band().startsWith("2")) {
                int key = ap.band().startsWith("6") ? 1000 + ap.channel() : ap.channel();
                band56.computeIfAbsent(key, k -> new int[2])[strength(ap)]++;
            }
        }
        Map<String, int[]> labelled = new LinkedHashMap<>();
        band56.forEach((key, counts) -> labelled.put(key >= 1000 ? "6G-" + (key - 1000) : Integer.toString(key), counts));
        return labelled;
    }

    private static int strength(AccessPoint ap) {
        return ap.rssi() >= STRONG_SIGNAL_DBM ? 0 : 1;
    }
}
