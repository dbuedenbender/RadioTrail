package io.github.dbuedenbender.radiotrail.sightings;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.export.Gpx;
import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Export of sightings as GPX waypoints (for map apps) or CSV for Excel. */
public final class SightingExport {

    private SightingExport() {
    }

    /**
     * @param flaggedType GPX type for highlighted sightings, e.g. "Beacon"
     * @param normalType  GPX type for the others, e.g. "Bluetooth"; null = type of the sighting (e.g. "LTE")
     */
    public static void writeGpx(Path file, List<Sighting> sightings, String flaggedType, String normalType)
            throws IOException {
        Gpx.writeWaypoints(file, sightings.stream().map(s -> new Gpx.Waypoint(s.latitude(), s.longitude(),
                s.bestTime(), I18n.t(s.label()), I18n.t("sightings.desc", s.key(), s.kind() == null ? "-" : I18n.t(s.kind()),
                        String.format("%.0f", s.bestSignal()), String.format("%.0f", s.accuracyMeters())),
                type(s, flaggedType, normalType))).toList());
    }

    private static String type(Sighting s, String flaggedType, String normalType) {
        String type = s.flagged() ? flaggedType : normalType;
        return type != null ? type : I18n.t(s.kind());
    }

    /** @param flagColumnKey column title for the highlight, e.g. "Beacon/Tracker" */
    public static void writeCsv(Path file, List<Sighting> sightings, String flagColumnKey) throws IOException {
        Csv.write(file, I18n.t("csv.sightings.header", I18n.t(flagColumnKey)), sightings, s -> new String[] {
            Csv.text(I18n.t(s.label())), Csv.text(s.key()), Csv.text(I18n.t(s.kind())), Csv.yesNo(s.flagged()),
            Csv.num(s.bestSignal(), 1), Csv.num(s.latitude(), 8), Csv.num(s.longitude(), 8),
            Csv.num(s.accuracyMeters(), 1), s.bestTime().toString(), s.firstSeen().toString(),
            s.lastSeen().toString()});
    }
}
