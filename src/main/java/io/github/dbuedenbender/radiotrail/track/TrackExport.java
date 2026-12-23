package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.export.Gpx;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.Fix;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Export of the samples as a GPX track or as CSV for Excel. Times that the import only filled in are left out, so that
 * they are not taken for measured ones when the export is opened again.
 */
public final class TrackExport {

    /** Identifies the extensions for values that GPX does not define; part of the file format, must not change. */
    static final String GPX_NAMESPACE = "https://github.com/dbuedenbender/RadioTrail/gpx/1";

    private static final DateTimeFormatter MILLIS =
            new DateTimeFormatterBuilder().appendInstant(3).toFormatter(Locale.ROOT);

    private TrackExport() {
    }

    /** Altitude references of all samples with an altitude, e.g. "WGS84-Ellipsoid, Geoid (NN)". */
    static String altitudeReferences(List<Sample> samples) {
        return samples.stream()
                .map(Sample::fix)
                .filter(f -> f.hasAltitude() && f.altitudeReference() != null)
                .map(f -> I18n.t(f.altitudeReference().label()))
                .distinct()
                .collect(java.util.stream.Collectors.joining(", "));
    }

    public static void writeGpx(Path file, Recording recording) throws IOException {
        List<Sample> samples = recording.samples();
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(Gpx.HEADER.replace("<gpx ", "<gpx xmlns:rt=\"" + GPX_NAMESPACE + "\" "));
            for (Waypoint p : recording.waypoints()) {
                writeWaypoint(w, p);
            }
            w.write("  <trk>\n    <name>RadioTrail</name>\n");
            String references = altitudeReferences(samples);
            if (!references.isEmpty()) {
                // GPX does not define the reference of <ele>; readers usually assume mean sea level
                w.write("    <desc>" + Gpx.xml(I18n.t("export.gpx.eleReference", references)) + "</desc>\n");
            }
            w.write("    <trkseg>\n");
            for (Sample s : samples) {
                Fix f = s.fix();
                w.write(String.format(Locale.ROOT, "      <trkpt lat=\"%.8f\" lon=\"%.8f\">", f.latitude(), f.longitude()));
                // Order according to the GPX schema: ele, time, src, hdop, vdop, pdop, extensions
                if (f.hasAltitude()) {
                    w.write(String.format(Locale.ROOT, "<ele>%.2f</ele>", f.altitude()));
                }
                if (s.timeKnown()) {
                    w.write("<time>" + s.time() + "</time>");
                }
                if (f.positionSource() != null) {
                    w.write("<src>" + Gpx.xml(I18n.t(f.positionSource().label())) + "</src>");
                }
                writeOptional(w, "hdop", f.hdop());
                writeOptional(w, "vdop", f.vdop());
                writeOptional(w, "pdop", f.pdop());
                writeExtensions(w, s);
                w.write("</trkpt>\n");
            }
            w.write("    </trkseg>\n  </trk>\n");
            w.write(Gpx.FOOTER);
        }
    }

    private static void writeWaypoint(Writer w, Waypoint p) throws IOException {
        w.write(String.format(Locale.ROOT, "  <wpt lat=\"%.8f\" lon=\"%.8f\">", p.latitude(), p.longitude()));
        if (p.timeKnown()) {
            w.write("<time>" + p.time() + "</time>");
        }
        w.write("<name>" + Gpx.xml(p.note().isEmpty() ? I18n.t("waypoint.unnamed") : p.note()) + "</name>");
        if (!Double.isNaN(p.accuracyMeters())) {
            w.write("<extensions>");
            writeOptional(w, "rt:accuracy", p.accuracyMeters());
            w.write("</extensions>");
        }
        w.write("</wpt>\n");
    }

    /** Units: meters, km/h, degrees and dBm; the altitude reference is the name of the constant in every UI language. */
    private static void writeExtensions(Writer w, Sample s) throws IOException {
        Fix f = s.fix();
        w.write("<extensions>");
        writeOptional(w, "rt:accuracy", f.errorRadiusMeters());
        writeOptional(w, "rt:speed", s.speedKmh());
        writeOptional(w, "rt:heading", f.headingDegrees());
        writeOptional(w, "rt:distance", s.distanceMeters());
        if (f.altitudeReference() != null) {
            w.write("<rt:altitudeReference>" + f.altitudeReference().name() + "</rt:altitudeReference>");
        }
        writeOptional(w, "rt:altitudeAccuracy", f.altitudeErrorMeters());
        if (s.wifiAccessPoints() >= 0) {
            w.write("<rt:accessPoints>" + s.wifiAccessPoints() + "</rt:accessPoints>");
        }
        writeOptional(w, "rt:rssi", s.wifiRssi());
        writeOptional(w, "rt:gdop", f.gdop());
        writeOptional(w, "rt:tdop", f.tdop());
        w.write("</extensions>");
    }

    public static void writeCsv(Path file, Recording recording) throws IOException {
        List<String[]> rows = new ArrayList<>();
        int next = 0;
        List<Waypoint> waypoints = recording.waypoints();
        for (Sample s : recording.samples()) {
            while (next < waypoints.size() && waypoints.get(next).time().isBefore(s.time())) {
                rows.add(csvRow(waypoints.get(next++)));
            }
            rows.add(csvRow(s));
        }
        waypoints.subList(next, waypoints.size()).forEach(p -> rows.add(csvRow(p)));
        Csv.write(file, I18n.t("csv.samples.header"), rows, row -> row);
    }

    /** Columns of a sample in the order of {@code csv.samples.header}; the waypoint column stays empty. */
    static String[] csvRow(Sample s) {
        Fix f = s.fix();
        return new String[] {
            s.timeKnown() ? utcTime(s.time()) : "",
            s.timeKnown() ? localTime(s.time()) : "",
            Csv.num(f.latitude(), 8),
            Csv.num(f.longitude(), 8),
            Csv.num(f.errorRadiusMeters(), 1),
            Csv.num(f.altitude(), 2),
            f.altitudeReference() == null ? "" : Csv.text(I18n.t(f.altitudeReference().label())),
            Csv.num(f.altitudeErrorMeters(), 1),
            f.positionSource() == null ? "" : Csv.text(I18n.t(f.positionSource().label())),
            Csv.num(f.pdop(), 2),
            Csv.num(f.hdop(), 2),
            Csv.num(f.vdop(), 2),
            Csv.num(s.speedKmh(), 2),
            Csv.num(f.headingDegrees(), 1),
            Csv.num(s.distanceMeters(), 1),
            s.wifiAccessPoints() < 0 ? "" : Integer.toString(s.wifiAccessPoints()),
            Csv.num(s.wifiRssi(), 0),
            Csv.num(f.gdop(), 2),
            Csv.num(f.tdop(), 2),
            ""};
    }

    /** A waypoint is a row of its own: time, position, accuracy and a non-empty waypoint column. */
    static String[] csvRow(Waypoint p) {
        String[] row = new String[I18n.t("csv.samples.header").split(";").length];
        Arrays.fill(row, "");
        if (p.timeKnown()) {
            row[0] = utcTime(p.time());
            row[1] = localTime(p.time());
        }
        row[2] = Csv.num(p.latitude(), 8);
        row[3] = Csv.num(p.longitude(), 8);
        row[4] = Csv.num(p.accuracyMeters(), 1);
        row[row.length - 1] = Csv.text(p.note().isEmpty() ? I18n.t("waypoint.unnamed") : p.note());
        return row;
    }

    /** ISO 8601 with at least milliseconds, also for a full second. */
    static String utcTime(Instant time) {
        return time.getNano() == 0 ? MILLIS.format(time) : time.toString();
    }

    private static String localTime(Instant time) {
        return DateTimeFormatter.ofPattern(I18n.t("fmt.dateTime"), I18n.locale())
                .withZone(ZoneId.systemDefault()).format(time);
    }

    private static void writeOptional(Writer w, String tag, double value) throws IOException {
        if (!Double.isNaN(value)) {
            w.write(String.format(Locale.ROOT, "<%s>%.2f</%s>", tag, value, tag));
        }
    }
}
