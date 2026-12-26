package io.github.dbuedenbender.radiotrail.export;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import io.github.dbuedenbender.radiotrail.track.TrackExport;
import io.github.dbuedenbender.radiotrail.wifi.WifiExport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

class ExporterTest {

    private static final Instant T = Instant.parse("2026-10-28T08:00:00Z");
    private static final String SEP =
            DecimalFormatSymbols.getInstance(I18n.systemFormat()).getDecimalSeparator() == ',' ? ";" : ",";

    @TempDir
    Path dir;

    private static List<Sample> samples() {
        return List.of(
                new Sample(T, TestFixes.satellite(50.1234567, 8.7654321, T), 0, 5.4, 12, -55),
                new Sample(T.plusSeconds(1), TestFixes.at(50.1235, 8.7655, 80, T.plusSeconds(1)), 12.5, Double.NaN, -1, Double.NaN));
    }

    @Test
    void gpxIsValidAndFollowsTheSchemaOrder() throws Exception {
        Path file = dir.resolve("track.gpx");
        TrackExport.writeGpx(file, new Recording("t", samples(), List.of()));

        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
        assertEquals("gpx", doc.getDocumentElement().getNodeName());
        NodeList points = doc.getElementsByTagName("trkpt");
        assertEquals(2, points.getLength());

        Element first = (Element) points.item(0);
        assertEquals("50.12345670", first.getAttribute("lat"));
        assertEquals("8.76543210", first.getAttribute("lon"));
        assertEquals(List.of("ele", "time", "src", "hdop", "vdop", "pdop", "extensions"), childNames(first));
        assertEquals("2026-10-28T08:00:00Z", first.getElementsByTagName("time").item(0).getTextContent());

        assertEquals(List.of("time", "extensions"), childNames((Element) points.item(1)),
                "without altitude, source and DOP");
        assertEquals(List.of("rt:accuracy", "rt:speed", "rt:heading", "rt:distance", "rt:altitudeReference",
                "rt:altitudeAccuracy", "rt:accessPoints", "rt:rssi"),
                childNames((Element) first.getElementsByTagName("extensions").item(0)));
        // GPX does not define the altitude reference, so the track names it in <desc> (schema order: name, desc, trkseg)
        Element trk = (Element) doc.getElementsByTagName("trk").item(0);
        assertEquals(List.of("name", "desc", "trkseg"), childNames(trk));
    }

    @Test
    void gpxWaypointsPrecedeTheTrackAndFollowTheSchemaOrder() throws Exception {
        Path file = dir.resolve("track.gpx");
        TrackExport.writeGpx(file, new Recording("t", samples(), List.of(
                new Waypoint(T, 50, 8, 4, "Gate <1>"), new Waypoint(T, 50, 8, Double.NaN, ""))));

        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
        assertEquals(List.of("wpt", "wpt", "trk"), childNames(doc.getDocumentElement()));
        Element named = (Element) doc.getElementsByTagName("wpt").item(0);
        assertEquals(List.of("time", "name", "extensions"), childNames(named));
        assertEquals("Gate <1>", named.getElementsByTagName("name").item(0).getTextContent());
        Element unnamed = (Element) doc.getElementsByTagName("wpt").item(1);
        assertEquals(List.of("time", "name"), childNames(unnamed), "no empty extensions");
        assertEquals(I18n.t("waypoint.unnamed"), unnamed.getElementsByTagName("name").item(0).getTextContent());
    }

    private static List<String> childNames(Element element) {
        List<String> names = new ArrayList<>();
        for (Node n = element.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE) {
                names.add(n.getNodeName());
            }
        }
        return names;
    }

    @Test
    void csvHasHeaderAndOneLinePerSample() throws Exception {
        Path file = dir.resolve("track.csv");
        TrackExport.writeCsv(file, new Recording("t", samples(), List.of()));

        String content = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(content.startsWith("\uFEFF"), "BOM for Excel");
        List<String> lines = content.substring(1).lines().toList();
        assertEquals(3, lines.size());

        int columns = I18n.t("csv.samples.header").split(";").length;
        for (String line : lines) {
            assertEquals(columns, line.split(Pattern.quote(SEP), -1).length, line);
        }
        assertTrue(lines.get(1).startsWith("2026-10-28T08:00:00.000Z" + SEP));
        assertTrue(lines.get(1).endsWith(SEP + "12" + SEP + "-55" + SEP + SEP + SEP), lines.get(1));
        assertTrue(lines.get(2).endsWith(SEP + SEP + SEP + SEP), "unknown Wi-Fi values stay empty");
    }

    @Test
    void gpxDropsCharactersXmlDoesNotAllow() throws Exception {
        assertEquals("Tag &amp; &lt;1&gt; 😀", Gpx.xml("Tag\u0000 & <1>\u0007 😀"));
        Path file = dir.resolve("wpt.gpx");
        Gpx.writeWaypoints(file, List.of(new Gpx.Waypoint(50, 8, T, "Tag\u0001", null, null)));
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
        assertEquals("Tag", doc.getElementsByTagName("name").item(0).getTextContent());
    }

    @Test
    void csvTextDefusesFormulas() {
        assertEquals("\"'=HYPERLINK(\"\"http://x\"\")\"", Csv.text("=HYPERLINK(\"http://x\")"));
        assertEquals("'+49", Csv.text("+49"));
        assertEquals("'-1", Csv.text("-1"));
        assertEquals("'@cmd", Csv.text("@cmd"));
        assertEquals("Cafe-Gast", Csv.text("Cafe-Gast"), "only at the start");
        assertEquals("\"a\rb\"", Csv.text("a\rb"));
        assertEquals("", Csv.text(null));
    }

    /** Excel drops a NUL and then takes what follows for a formula. */
    @Test
    void csvTextDropsControlCharacters() {
        assertEquals("'=1+1", Csv.text("\u0000=1+1"));
        assertEquals("'=1+1", Csv.text("\u0001\u007F\u0085\u0000=1+1"));
        assertEquals("Cafe 😀", Csv.text("Ca\u0000fe 😀"));
        assertEquals("", Csv.text("\u0000"));
    }

    /** In a region with the other separator Excel splits a quoted field as well. */
    @Test
    void csvTextDefusesFormulasBehindEverySeparator() {
        assertEquals("\"a;b\"", Csv.text("a;b"));
        assertEquals("\"a,b\"", Csv.text("a,b"));
        assertEquals("\"a\tb\"", Csv.text("a\tb"));
        assertEquals("\"x;'=1+1;\"", Csv.text("x;=1+1;"));
        assertEquals("\"x,'@a\n'-1\"", Csv.text("x,@a\n-1"));
        assertEquals("\"x;\"\"'=1+1;\"", Csv.text("x;\"=1+1;"));
        for (String text : List.of("x;=1+1;", "\t=1", "x;\"=1+1", "a,,-b", "it's; 'ok'", "=1")) {
            String field = Csv.text(text);
            String unquoted = field.startsWith("\"")
                    ? field.substring(1, field.length() - 1).replace("\"\"", "\"") : field;
            assertEquals(text, Csv.original(unquoted));
        }
    }

    @Test
    void accessPointCsvQuotesSeparators() throws Exception {
        AccessPoint ap = new AccessPoint("Cafe" + SEP + "Gast", "AA:BB:CC:DD:EE:FF", -48, 90, 5180, 36, "5 GHz", 80,
                Text.literal("Wi-Fi 6 (ax)"), Text.literal("WPA3-Personal"), 4, 20, "DE", "k/v", true, true, false, 102, 5,
                "AVM GmbH", "=AP-1", null);
        Path file = dir.resolve("ap.csv");
        WifiExport.writeAccessPointsCsv(file, List.of(ap));

        List<String> lines = Files.readString(file, StandardCharsets.UTF_8).substring(1).lines().toList();
        assertEquals(2, lines.size());
        assertTrue(lines.get(1).startsWith("\"Cafe" + SEP + "Gast\"" + SEP + "AA:BB:CC:DD:EE:FF" + SEP + "-48"), lines.get(1));
        assertTrue(lines.get(1).endsWith(SEP + "5" + SEP + I18n.t("common.yes") + SEP + "AVM GmbH" + SEP + "'=AP-1"), lines.get(1));
    }
}
