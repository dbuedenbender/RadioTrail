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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Export of the samples as a GPX track or as CSV for Excel. */
public final class TrackExport {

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

    public static void writeGpx(Path file, List<Sample> samples) throws IOException {
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(Gpx.HEADER);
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
                // Order according to the GPX schema: ele, time, src, hdop, vdop, pdop
                if (f.hasAltitude()) {
                    w.write(String.format(Locale.ROOT, "<ele>%.2f</ele>", f.altitude()));
                }
                w.write("<time>" + s.time() + "</time>");
                if (f.positionSource() != null) {
                    w.write("<src>" + Gpx.xml(I18n.t(f.positionSource().label())) + "</src>");
                }
                writeOptional(w, "hdop", f.hdop());
                writeOptional(w, "vdop", f.vdop());
                writeOptional(w, "pdop", f.pdop());
                w.write("</trkpt>\n");
            }
            w.write("    </trkseg>\n  </trk>\n");
            w.write(Gpx.FOOTER);
        }
    }

    public static void writeCsv(Path file, List<Sample> samples) throws IOException {
        DateTimeFormatter localTime = DateTimeFormatter.ofPattern(I18n.t("fmt.dateTime"), I18n.locale())
                .withZone(ZoneId.systemDefault());
        Csv.write(file, I18n.t("csv.samples.header"), samples, s -> {
            Fix f = s.fix();
            return new String[] {
                s.time().toString(),
                localTime.format(s.time()),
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
                Csv.num(f.tdop(), 2)};
        });
    }

    private static void writeOptional(Writer w, String tag, double value) throws IOException {
        if (!Double.isNaN(value)) {
            w.write(String.format(Locale.ROOT, "<%s>%.2f</%s>", tag, value, tag));
        }
    }
}
