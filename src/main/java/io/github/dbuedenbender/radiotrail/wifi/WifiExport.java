package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Export of the visible access points as CSV for Excel. */
public final class WifiExport {

    private WifiExport() {
    }

    public static void writeAccessPointsCsv(Path file, List<AccessPoint> accessPoints) throws IOException {
        Csv.write(file, I18n.t("csv.ap.header"), accessPoints, ap -> new String[] {
            Csv.text(I18n.t(ap.name())), ap.bssid(), Integer.toString(ap.rssi()), Integer.toString(ap.linkQuality()),
            Integer.toString(ap.frequencyMHz()), ap.band(), Integer.toString(ap.channel()),
            Csv.opt(ap.channelWidthMHz()), Csv.text(I18n.t(ap.standard())), Csv.text(I18n.t(ap.security())), Csv.opt(ap.stations()),
            Csv.opt(ap.utilizationPercent()), Csv.opt(ap.roaming()), Csv.yesNo(ap.ftm()), Csv.text(ap.country()),
            Integer.toString(ap.beaconIntervalMs()),
            I18n.t(ap.locallyAdministered() ? "wifi.mac.local" : "wifi.mac.global"),
            Csv.opt(ap.estimatedDistanceMeters()), ap.connected() ? I18n.t("common.yes") : "",
            Csv.text(ap.vendor()), Csv.text(ap.deviceName())});
    }
}
