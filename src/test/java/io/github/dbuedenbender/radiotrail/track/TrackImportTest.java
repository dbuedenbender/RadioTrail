package io.github.dbuedenbender.radiotrail.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.ui.present.MeasurementSummary;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TrackImportTest {

    private static final Instant T = Instant.parse("2026-10-28T08:00:00Z");
    private static final double NAN = Double.NaN;

    private static final String HEADER_EN = "Time UTC;Local time;Latitude;Longitude;Accuracy [m];Altitude [m];"
            + "Altitude reference;Altitude accuracy [m];Source;PDOP;HDOP;VDOP;Speed [km/h];Heading [°];Distance [m];"
            + "Wi-Fi access points;Wi-Fi RSSI [dBm];GDOP;TDOP;Waypoint";
    private static final String HEADER_DE = "Zeit UTC;Zeit lokal;Breite;Länge;Genauigkeit [m];Höhe [m];Höhenbezug;"
            + "Höhengenauigkeit [m];Quelle;PDOP;HDOP;VDOP;Geschwindigkeit [km/h];Kurs [°];Strecke [m];"
            + "WLAN Access Points;WLAN RSSI [dBm];GDOP;TDOP;Wegpunkt";

    private final Locale original = I18n.locale();

    @TempDir
    Path dir;

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private Path file(String name, String content) throws IOException {
        return file(name, content, StandardCharsets.UTF_8);
    }

    private Path file(String name, String content, Charset charset) throws IOException {
        return Files.writeString(dir.resolve(name), content, charset);
    }

    private Recording read(String content) throws IOException {
        return TrackImport.read(file("test.dat", content));
    }

    private String errorOf(String content) {
        return assertThrows(IOException.class, () -> read(content)).getMessage();
    }

    private static String gpx(String body) {
        return "<?xml version=\"1.0\"?>\n<gpx version=\"1.1\" creator=\"x\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n"
                + body + "\n</gpx>";
    }

    private static String track(String points) {
        return gpx("<trk><trkseg>" + points + "</trkseg></trk>");
    }

    private static Recording recording(String name) {
        List<Sample> samples = new ArrayList<>();
        AltitudeReference[] references = AltitudeReference.values();
        PositionSource[] sources = PositionSource.values();
        for (int i = 0; i < sources.length; i++) {
            Instant t = T.plusMillis(1500L * i);
            Fix fix = Fix.of(50.0 + i / 1e4, -8.0 - i / 1e4, 4.5, -12.25, 8.5, t, references[i % references.length], NAN,
                    45.5, sources[i], 2.25, 1.5, 1.75, 2.5, 0.75);
            samples.add(new Sample(t, fix, 12.5 * i, 5.25, 12, -55));
        }
        Instant end = T.plusSeconds(60);
        Fix sparse = Fix.of(50.1, -8.1, 80, NAN, NAN, end, null, NAN, NAN, null, NAN, NAN, NAN, NAN, NAN);
        samples.add(new Sample(end, sparse, 99.5, NAN, -1, NAN));
        List<Waypoint> waypoints = List.of(
                new Waypoint(T.plusSeconds(1), 50.0, 8.0, 3.5, "=1+1; \"Tor\", <Süd>\nzweite Zeile"),
                new Waypoint(T.plusSeconds(2), -50.0, 8.5, NAN, ""),
                new Waypoint(T.plusSeconds(90), 50.0, 8.0, 7, "'quoted'"));
        return new Recording(name, samples, waypoints);
    }

    private static void assertSameRecording(Recording expected, Recording actual) {
        assertEquals(expected.name(), actual.name());
        assertEquals(expected.waypoints(), actual.waypoints());
        assertEquals(expected.samples().size(), actual.samples().size());
        for (int i = 0; i < expected.samples().size(); i++) {
            assertEquals(describe(expected.samples().get(i)), describe(actual.samples().get(i)));
        }
    }

    private static List<Object> describe(Sample s) {
        Fix f = s.fix();
        List<Object> values = new ArrayList<>(List.of(s.time(), s.distanceMeters(), s.speedKmh(), s.wifiAccessPoints(),
                s.wifiRssi(), f.latitude(), f.longitude(), f.errorRadiusMeters(), f.altitude(), f.altitudeErrorMeters(),
                f.headingDegrees(), f.pdop(), f.hdop(), f.vdop(), f.gdop(), f.tdop()));
        values.add(f.timestamp());
        values.add(f.altitudeReference());
        values.add(f.positionSource());
        return values;
    }

    @ParameterizedTest
    @ValueSource(strings = {"de", "en"})
    void exportedFilesAreReadCompletelyInTheOtherLanguage(String language) throws IOException {
        Locale other = language.equals("de") ? Locale.ENGLISH : Locale.GERMAN;
        for (String name : List.of("track.gpx", "track.csv")) {
            Path file = dir.resolve(name);
            Recording expected = recording(name);
            I18n.use(Locale.forLanguageTag(language));
            if (name.endsWith("gpx")) {
                TrackExport.writeGpx(file, expected);
            } else {
                TrackExport.writeCsv(file, expected);
            }
            I18n.use(other);
            assertSameRecording(expected, TrackImport.read(file));
        }
    }

    @Test
    void csvColumnsMatchTheHeaderOfTheExport() {
        for (ResourceBundle bundle : ImportedTrack.bundles()) {
            assertEquals(CsvTrackReader.Column.values().length, bundle.getString("csv.samples.header").split(";").length);
        }
        assertEquals(HEADER_DE, ImportedTrack.bundles().get(0).getString("csv.samples.header"));
        assertEquals(HEADER_EN, ImportedTrack.bundles().get(1).getString("csv.samples.header"),
                "files with these titles exist, a new title must be read in addition to the old one");
    }

    @Test
    void csvWithSemicolonAndDecimalComma() throws IOException {
        assertCsvIsRead("\uFEFF" + HEADER_DE + "\r\n"
                + "2026-10-28T08:00:00Z;28.10.2026 09:00:00;50,12345678;-8,50000000;4,5;-3,25;Geoid (NN);8,0;Satellit;"
                + "2,00;1,60;1,20;5,40;45,0;12,5;12;-55;2,50;0,75;\r\n"
                + "2026-10-28T08:00:01Z;;50,00000000;8,00000000;4,0;;;;;;;;;;;;;;;\"Tor; Süd\"\r\n");
    }

    @Test
    void csvWithCommaAndDecimalPoint() throws IOException {
        assertCsvIsRead("\uFEFF" + HEADER_EN.replace(';', ',') + "\r\n"
                + "2026-10-28T08:00:00Z,\"Oct 28, 2026\",50.12345678,-8.50000000,4.5,-3.25,geoid / mean sea level,8.0,Satellite,"
                + "2.00,1.60,1.20,5.40,45.0,12.5,12,-55,2.50,0.75,\r\n"
                + "2026-10-28T08:00:01Z,,50.00000000,8.00000000,4.0,,,,,,,,,,,,,,,Tor; Süd\r\n");
    }

    private void assertCsvIsRead(String content) throws IOException {
        Recording r = read(content);
        Fix fix = Fix.of(50.12345678, -8.5, 4.5, -3.25, 8, T, AltitudeReference.GEOID, NAN, 45, PositionSource.SATELLITE,
                2, 1.6, 1.2, 2.5, 0.75);
        assertSameRecording(new Recording("test.dat", List.of(new Sample(T, fix, 12.5, 5.4, 12, -55)),
                List.of(new Waypoint(T.plusSeconds(1), 50, 8, 4, "Tor; Süd"))), r);
    }

    @Test
    void csvOfVersion011HasNoWaypointColumn() throws IOException {
        Recording r = read("\uFEFF" + HEADER_DE.replace(";Wegpunkt", "") + "\r\n"
                + "2026-10-28T08:00:00Z;;50,0;8,0;4,0;;;;WLAN;;;;;;0,0;;;;1,5\r\n"
                + "2026-10-28T08:00:10Z;;50,1;8,0;4,0;;;;WLAN;;;;;;7,5;;;;1,5");
        assertEquals(2, r.samples().size(), "a missing line break at the end does not matter if the row is complete");
        assertTrue(r.waypoints().isEmpty());
        assertEquals(PositionSource.WIFI, r.samples().get(1).fix().positionSource());
        assertEquals(1.5, r.samples().get(1).fix().tdop());
        assertEquals(7.5, r.samples().get(1).distanceMeters());
        assertTrue(Double.isNaN(r.samples().get(1).speedKmh()), "empty means unknown and is not calculated");
    }

    @Test
    void csvCutOffAtAnyPositionKeepsAllCompleteRows() throws IOException {
        Path file = dir.resolve("track.csv");
        Recording full = recording("track.csv");
        TrackExport.writeCsv(file, full);
        byte[] bytes = Files.readAllBytes(file);
        String text = new String(bytes, StandardCharsets.UTF_8);
        int complete = text.substring(0, text.lastIndexOf("\r\n2026") + 2).getBytes(StandardCharsets.UTF_8).length;

        // the last row is a waypoint
        for (int length = complete; length < bytes.length; length++) {
            Files.write(file, java.util.Arrays.copyOf(bytes, length));
            Recording r = TrackImport.read(file);
            assertEquals(full.samples().size(), r.samples().size(), "length " + length);
            assertEquals(full.waypoints().subList(0, 2), r.waypoints().subList(0, 2));
        }
        Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 2));
        assertSameRecording(full, TrackImport.read(file));
    }

    @Test
    void csvCutOffInANumberDoesNotYieldAWrongPosition() throws IOException {
        Recording r = read(HEADER_DE + "\r\n2026-10-28T08:00:00Z;;50,0;8,0;4,0;;;;;;;;;;0,0;;;;;\r\n2026-10-28T08:00:01Z;;50,0;8");
        assertEquals(1, r.samples().size());
    }

    @Test
    void csvWithWaypointsOnly() throws IOException {
        for (String name : List.of("w.csv", "w.gpx")) {
            Recording expected = new Recording(name, List.of(), List.of(new Waypoint(T, 50, 8, 4, "a")));
            Path file = dir.resolve(name);
            if (name.endsWith("csv")) {
                TrackExport.writeCsv(file, expected);
            } else {
                TrackExport.writeGpx(file, expected);
            }
            assertSameRecording(expected, TrackImport.read(file));
        }
    }

    @Test
    void invalidCoordinatesAreSkipped() throws IOException {
        Recording r = read(track("<trkpt lat=\"91\" lon=\"8\"/><trkpt lat=\"50\" lon=\"181\"/><trkpt lat=\"NaN\" lon=\"8\"/>"
                + "<trkpt lon=\"8\"/><trkpt lat=\"x\" lon=\"8\"/><trkpt lat=\"50\" lon=\"8\"/>"));
        assertEquals(1, r.samples().size());
        assertEquals(1, read(HEADER_EN + "\n\n" + "garbage\n" + "2026-10-28T08:00:00Z;;;8;;;;;;;;;;;;;;;;\n"
                + "2026-10-28T08:00:00Z;;50;8;;;;;;;;;;;;;;;;\n").samples().size());
    }

    @Test
    void foreignGpxGetsDistanceAndSpeed() throws IOException {
        Recording r = read(track("""
                <trkpt lat="50.0" lon="8.0"><ele>100.5</ele><time>2026-10-28T10:00:00+02:00</time>
                  <extensions><tpx:TrackPointExtension xmlns:tpx="urn:x"><tpx:speed>99</tpx:speed></tpx:TrackPointExtension>
                  <x:time xmlns:x="urn:x">2001-01-01T00:00:00Z</x:time></extensions></trkpt>
                <trkpt lat="50.001" lon="8.0"><time>2026-10-28T08:00:10.500Z</time></trkpt>
                <trkpt lat="50.002" lon="8.0"><time>2026-10-28T09:00:00</time></trkpt>
                <trkpt lat="51.0" lon="8.0"><time>2026-10-28T09:00:01Z</time></trkpt>"""));
        List<Sample> s = r.samples();
        assertEquals(T, s.get(0).time());
        assertEquals(100.5, s.get(0).fix().altitude());
        assertEquals(AltitudeReference.UNSPECIFIED, s.get(0).fix().altitudeReference());
        assertTrue(Double.isNaN(s.get(0).fix().errorRadiusMeters()));
        assertEquals(-1, s.get(0).wifiAccessPoints());
        assertFalse(s.get(1).fix().hasAltitude());
        assertNull(s.get(1).fix().altitudeReference());
        assertEquals(0, s.get(0).distanceMeters());
        assertEquals(111.2, s.get(1).distanceMeters(), 0.1);
        assertEquals(222.4, s.get(2).distanceMeters(), 0.1);
        assertTrue(Double.isNaN(s.get(0).speedKmh()));
        assertEquals(111.2 / 10.5 * 3.6, s.get(1).speedKmh(), 0.1);
        assertEquals(T.plusSeconds(3600), s.get(2).time(), "without a zone UTC applies");
        assertTrue(Double.isNaN(s.get(2).speedKmh()), "long gap");
        assertTrue(Double.isNaN(s.get(3).speedKmh()), "jump");
    }

    @Test
    void gpx10HasSpeedCourseAndTimeOutsideOfMetadata() throws IOException {
        Recording r = read("""
                <gpx version="1.0" xmlns="http://www.topografix.com/GPX/1/0"><time>2026-10-28T08:00:00Z</time>
                <trk><trkseg><trkpt lat="50" lon="8"><course>90</course><speed>10</speed></trkpt>
                <trkpt lat="50.1" lon="8"/></trkseg></trk></gpx>""");
        assertEquals(36, r.samples().get(0).speedKmh(), 1e-9);
        assertEquals(90, r.samples().get(0).fix().headingDegrees());
        assertEquals(T, r.samples().get(1).time());
        assertTrue(Double.isNaN(r.samples().get(1).speedKmh()));
    }

    @Test
    void missingTimesAreFilledFromNeighborsMetadataOrFile() throws IOException {
        String point = "<trkpt lat=\"50\" lon=\"8\"/>";
        List<Sample> filled = read(track(point + "<trkpt lat=\"50\" lon=\"8\"><time>2026-10-28T08:00:00Z</time></trkpt>"
                + "<trkpt lat=\"50.1\" lon=\"8\"/><trkpt lat=\"50.1\" lon=\"8\"><time>2026-10-28T08:01:00Z</time></trkpt>")).samples();
        assertEquals(List.of(T, T, T, T.plusSeconds(60)), filled.stream().map(Sample::time).toList());
        assertNull(filled.get(2).fix().timestamp());
        assertTrue(Double.isNaN(filled.get(3).speedKmh()), "no speed from a filled time");

        Recording metadata = read(gpx("<metadata><time>2026-10-28T08:00:00Z</time></metadata><wpt lat=\"50\" lon=\"8\"/>"
                + "<trk><trkseg>" + point + "</trkseg></trk>"));
        assertEquals(T, metadata.samples().getFirst().time());
        assertEquals(T, metadata.waypoints().getFirst().time());

        Path file = file("plain.gpx", track(point + "<trkpt lat=\"50\" lon=\"8\"><time>9999-01-01T00:00:00Z</time></trkpt>"));
        Files.setLastModifiedTime(file, FileTime.from(T));
        assertEquals(List.of(T, T), TrackImport.read(file).samples().stream().map(Sample::time).toList());
    }

    @Test
    void filledTimesAreNotExported() throws IOException {
        String point = "<trkpt lat=\"50\" lon=\"8\"/>";
        Recording untimed = read(gpx("<wpt lat=\"50\" lon=\"8\"><name>a</name></wpt><trk><trkseg>" + point.repeat(2)
                + "</trkseg></trk>"));
        Recording partly = read(track("<trkpt lat=\"50\" lon=\"8\"><time>2026-10-28T08:00:00Z</time></trkpt>" + point));
        for (String name : List.of("again.gpx", "again.csv")) {
            Path file = dir.resolve(name);
            Recording again = exportedAndRead(file, untimed);
            assertFalse(MeasurementSummary.hasTimes(again.samples()));
            assertEquals(List.of(false, false), again.samples().stream().map(Sample::timeKnown).toList());
            assertEquals(List.of(false), again.waypoints().stream().map(Waypoint::timeKnown).toList());
            assertFalse(Files.readString(file).contains(untimed.samples().getFirst().time().toString()));

            again = exportedAndRead(file, partly);
            assertEquals(List.of(true, false), again.samples().stream().map(Sample::timeKnown).toList());
            assertEquals(List.of(T, T), again.samples().stream().map(Sample::time).toList());
        }
    }

    /** A live sample without a time of the sensor was received at a real time. */
    @Test
    void timeOfReceptionIsExported() throws IOException {
        Fix fix = Fix.of(50, 8, 5, NAN, NAN, null, null, NAN, NAN, null, NAN, NAN, NAN, NAN, NAN);
        Recording live = new Recording("live", List.of(new Sample(T, fix, 0, NAN, -1, NAN)), List.of());
        for (String name : List.of("live.gpx", "live.csv")) {
            assertEquals(T, exportedAndRead(dir.resolve(name), live).samples().getFirst().fix().timestamp());
        }
    }

    private static Recording exportedAndRead(Path file, Recording recording) throws IOException {
        if (file.toString().endsWith("gpx")) {
            TrackExport.writeGpx(file, recording);
        } else {
            TrackExport.writeCsv(file, recording);
        }
        return TrackImport.read(file);
    }

    @Test
    void controlCharactersInNotesAreDropped() throws IOException {
        Recording r = read(HEADER_EN + "\n2026-10-28T08:00:00Z;;50;8;" + ";".repeat(15) + "\u0000=1+1\u0007\n");
        assertEquals("=1+1", r.waypoints().getFirst().note());
        Path file = dir.resolve("again.csv");
        assertEquals("=1+1", exportedAndRead(file, r).waypoints().getFirst().note());
        assertTrue(Files.readString(file).endsWith("'=1+1\r\n"));
    }

    @Test
    void segmentsAreSortedByTimeAndNotConnected() throws IOException {
        Recording r = read(gpx("""
                <trk><trkseg><trkpt lat="51" lon="8"><time>2026-10-28T09:00:00Z</time></trkpt></trkseg></trk>
                <trk><trkseg><trkpt lat="50" lon="8"><time>2026-10-28T08:00:00Z</time></trkpt>
                <trkpt lat="50.001" lon="8"><time>2026-10-28T08:01:00Z</time></trkpt></trkseg></trk>"""));
        assertEquals(List.of(50.0, 50.001, 51.0), r.samples().stream().map(s -> s.fix().latitude()).toList());
        assertEquals(111.2, r.samples().getLast().distanceMeters(), 0.1);
    }

    @Test
    void routeCountsOnlyWithoutTrack() throws IOException {
        String route = "<rte><name>r</name><rtept lat=\"50\" lon=\"8\"/><rtept lat=\"50.001\" lon=\"8\"/></rte>";
        Recording r = read(gpx(route));
        assertEquals(2, r.samples().size());
        assertEquals(111.2, r.samples().get(1).distanceMeters(), 0.1);
        assertEquals(1, read(gpx(route + "<trk><trkseg><trkpt lat=\"51\" lon=\"8\"/></trkseg></trk>")).samples().size());
    }

    @Test
    void waypointNoteIsNameOtherwiseDescription() throws IOException {
        Recording r = read(gpx("""
                <wpt lat="50" lon="8"><time>2026-10-28T08:00:02Z</time><name>Name &amp; <![CDATA[<x>]]></name><desc>D</desc></wpt>
                <wpt lat="50" lon="8"><time>2026-10-28T08:00:01Z</time><name> </name><desc>D</desc></wpt>
                <wpt lat="50" lon="8"><time>2026-10-28T08:00:03Z</time></wpt>"""));
        assertEquals(List.of("D", "Name & <x>", ""), r.waypoints().stream().map(Waypoint::note).toList());
    }

    @Test
    void contentDecidesAboutTheFormat() throws IOException {
        String gpx = "\uFEFF" + track("<trkpt lat=\"50\" lon=\"8\"/>").replace("version=\"1.0\"?", "version=\"1.0\" encoding=\"UTF-16\"?");
        Recording r = TrackImport.read(file("track.csv", gpx, StandardCharsets.UTF_16LE));
        assertEquals("track.csv", r.name());
        assertEquals(1, r.samples().size());
    }

    @Test
    void manyEscapedCharactersDoNotHitAnEntityLimit() throws IOException {
        StringBuilder points = new StringBuilder();
        for (int i = 0; i < 20_000; i++) {
            points.append("<wpt lat=\"50\" lon=\"8\"><name>").append("&amp;&lt;&#228;".repeat(5)).append("</name></wpt>");
        }
        Recording r = read(gpx(points.toString()));
        assertEquals(20_000, r.waypoints().size());
        assertEquals("&<ä".repeat(5), r.waypoints().getLast().note());
    }

    @Test
    void externalEntitiesAndDtdsAreRejected() throws IOException {
        I18n.use(Locale.ENGLISH);
        Path secret = file("secret.txt", "TOP-SECRET");
        String body = "<gpx><wpt lat=\"50\" lon=\"8\"><name>&x;</name></wpt></gpx>";
        for (String dtd : List.of(
                "<!DOCTYPE gpx [<!ENTITY x SYSTEM \"" + secret.toUri() + "\">]>",
                "<!DOCTYPE gpx SYSTEM \"" + secret.toUri() + "\">",
                "<!DOCTYPE gpx [<!ENTITY y \"yyyyyyyyyy\"><!ENTITY x \"&y;&y;&y;&y;&y;&y;&y;&y;\">]>")) {
            assertEquals("test.dat contains a document type definition and is not opened for security reasons.",
                    errorOf(dtd + body));
        }
        assertEquals("test.dat is damaged or incomplete (line 1).", errorOf(body), "undeclared entity");
    }

    @Test
    void damagedAndForeignFilesAreReportedInTheUiLanguage() throws IOException {
        I18n.use(Locale.GERMAN);
        String unknown = "test.dat ist weder eine GPX-Datei noch eine CSV-Datei mit Messpunkten aus RadioTrail.";
        assertEquals(unknown, errorOf(""));
        assertEquals(unknown, errorOf("\u0000\u0001\u0002 garbage; \" \n x"));
        assertEquals(unknown, errorOf("Name;Address;RSSI [dBm]\r\nx;y;-50\r\n"));
        assertEquals(unknown, errorOf("<html><body/></html>"));
        assertEquals("test.dat ist beschädigt oder unvollständig (Zeile 3).",
                errorOf(track("<trkpt lat=\"50\" lon=\"8\"/>").replace("</trkseg></trk>\n</gpx>", "<trkpt lat=\"50")));
        assertEquals("test.dat enthält keine verwendbare Position.", errorOf(HEADER_DE + "\r\n"));
        assertEquals("test.dat enthält keine verwendbare Position.", errorOf(track("")));
        assertEquals("fehlt.gpx kann nicht gelesen werden.",
                assertThrows(IOException.class, () -> TrackImport.read(dir.resolve("fehlt.gpx"))).getMessage());
        assertThrows(IOException.class, () -> TrackImport.read(dir));
    }

    @Test
    void sizeAndNumberOfPointsAreLimited() throws IOException {
        I18n.use(Locale.ENGLISH);
        String point = "lat=\"50\" lon=\"8\"/>";
        Path tracks = file("t.gpx", gpx("<wpt " + point + "<trk><trkseg>" + ("<trkpt " + point).repeat(2) + "</trkseg></trk>"));
        Path routes = file("r.gpx", gpx("<rte>" + ("<rtept " + point).repeat(3) + "</rte>"));
        for (Path file : List.of(tracks, routes)) {
            TrackImport.read(file, 1000, 3);
            assertEquals(file.getFileName() + " contains more than 2 points and cannot be opened.",
                    assertThrows(IOException.class, () -> TrackImport.read(file, 1000, 2)).getMessage());
        }
        assertEquals("t.gpx is too large. Files up to 0 MB can be opened.",
                assertThrows(IOException.class, () -> TrackImport.read(tracks, 10, 3)).getMessage());
    }

    @Test
    void overlongTextIsCutOff() throws IOException {
        String text = "x".repeat(50_000);
        assertEquals(ImportedTrack.MAX_TEXT_LENGTH, read(gpx("<wpt lat=\"50\" lon=\"8\"><name>" + text + "</name></wpt>"))
                .waypoints().getFirst().note().length());
        assertEquals(ImportedTrack.MAX_TEXT_LENGTH, read(HEADER_EN + "\n2026-10-28T08:00:00Z;;50;8;" + ";".repeat(15) + text + "\n")
                .waypoints().getFirst().note().length());
    }

    @Test
    void largestAllowedMeasurementCanBeExportedAndRead() throws IOException {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < TrackImport.MAX_POINTS; i++) {
            Instant t = T.plusSeconds(i);
            Fix fix = Fix.of(50 + i / 1e6, 8, 4.5, 100.25, 8.5, t, AltitudeReference.UNSPECIFIED, NAN, 45.5,
                    PositionSource.DEFAULT, 2.25, 1.5, 1.75, 2.5, 0.75);
            samples.add(new Sample(t, fix, i * 100.5, 125.25, 12, -55));
        }
        Path file = dir.resolve("large.gpx");
        TrackExport.writeGpx(file, new Recording("large.gpx", samples, List.of()));
        assertTrue(Files.size(file) < TrackImport.MAX_BYTES, "size " + Files.size(file));
        assertEquals(TrackImport.MAX_POINTS, TrackImport.read(file).samples().size());
    }

    @Test
    void numbersInAnyRegionalFormat() {
        assertEquals(-1.5, ImportedTrack.number(" -1,5 "));
        assertEquals(1.5, ImportedTrack.number("1.5"));
        assertEquals(12.5, ImportedTrack.number("\u0661\u0662\u066B\u0665"));
        assertTrue(Double.isNaN(ImportedTrack.number("Infinity")));
        assertTrue(Double.isNaN(ImportedTrack.number("1,234.5")));
        assertTrue(Double.isNaN(ImportedTrack.nonNegative("-1")));
        assertEquals(-1, ImportedTrack.count("-3"));
    }
}
