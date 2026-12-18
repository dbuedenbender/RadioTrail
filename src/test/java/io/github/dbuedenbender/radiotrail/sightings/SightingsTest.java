package io.github.dbuedenbender.radiotrail.sightings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

class SightingsTest {

    private static final Instant T1 = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant T2 = T1.plusSeconds(10);
    private static final Instant T3 = T1.plusSeconds(20);
    private static final Fix HERE = TestFixes.at(50.0, 8.0, 5, T1);
    private static final Fix THERE = TestFixes.at(50.1, 8.1, 5, T2);

    private static Locale original;

    @TempDir
    Path dir;

    @BeforeAll
    static void english() {
        original = I18n.locale();
        I18n.use(Locale.ENGLISH);
    }

    @AfterAll
    static void restore() {
        I18n.use(original);
    }

    private static Sighting only(SightingLog log) {
        assertEquals(1, log.size());
        return log.all().get(0);
    }

    @Test
    void strongerSignalMovesTheSighting() {
        SightingLog log = new SightingLog();
        log.record("A", Text.literal("Tag"), null, false, -80, HERE, T1);
        log.record("A", Text.literal("Tag"), null, false, -60, THERE, T2);
        Sighting s = only(log);
        assertEquals(-60, s.bestSignal());
        assertEquals(50.1, s.latitude());
        assertEquals(T2, s.bestTime());
        assertEquals(T1, s.firstSeen());
    }

    @Test
    void weakerSignalOnlyUpdatesLastSeen() {
        SightingLog log = new SightingLog();
        log.record("A", Text.literal("Tag"), Text.literal("iBeacon"), true, -60, HERE, T1);
        log.record("A", Text.literal("Tag 2"), null, false, -80, THERE, T3);
        Sighting s = only(log);
        assertEquals(50.0, s.latitude());
        assertEquals(T1, s.bestTime());
        assertEquals(T3, s.lastSeen());
        assertEquals("Tag 2", I18n.t(s.label()));
        assertEquals("iBeacon", I18n.t(s.kind()), "a known type is kept");
        assertTrue(s.flagged(), "the highlight stays once it applied");
    }

    @Test
    void equalSignalPrefersTheMoreAccuratePosition() {
        SightingLog log = new SightingLog();
        log.record("A", Text.literal("Tag"), null, false, -70, TestFixes.at(50.0, 8.0, 30, T1), T1);
        log.record("A", Text.literal("Tag"), null, false, -70, TestFixes.at(50.1, 8.1, 50, T2), T2);
        assertEquals(50.0, only(log).latitude(), "less accurate: stays");
        log.record("A", Text.literal("Tag"), null, false, -70, TestFixes.at(50.2, 8.2, 10, T3), T3);
        assertEquals(50.2, only(log).latitude(), "more accurate: moves");
    }

    @Test
    void onlyAccuratePositionsAreUsable() {
        assertFalse(SightingLog.usable(null));
        assertTrue(SightingLog.usable(TestFixes.at(50, 8, SightingLog.MAX_ACCURACY_M, T1)));
        assertFalse(SightingLog.usable(TestFixes.at(50, 8, SightingLog.MAX_ACCURACY_M + 1, T1)));
    }

    @Test
    void numberOfSightingsIsLimitedButKnownOnesKeepUpdating() {
        SightingLog log = new SightingLog();
        for (int i = 0; i < 2_100; i++) {
            log.record("K" + i, Text.literal("x"), null, false, -80, HERE, T1);
        }
        assertEquals(2_000, log.size());
        log.record("K0", Text.literal("x"), null, false, -50, THERE, T2);
        assertEquals(-50, log.all().get(0).bestSignal());
        log.clear();
        assertEquals(0, log.size());
    }

    @Test
    void restoreReplacesEntriesWithTheSameKey() {
        SightingLog log = new SightingLog();
        log.record("A", Text.literal("old"), null, false, -80, HERE, T1);
        Sighting saved = new Sighting("A", Text.literal("saved"), null, true, -40, 1, 2, 3, T2, T1, T2);
        log.restore(List.of(saved));
        assertEquals(saved, only(log));
    }

    @Test
    void csvHasOneLinePerSighting() throws Exception {
        Path file = dir.resolve("s.csv");
        SightingExport.writeCsv(file, List.of(
                new Sighting("AA:BB", Text.literal("=Tag"), Text.literal("iBeacon"), true, -52, 50.5, 8.5, 4, T2, T1, T3)),
                "sightings.flag.beacon");
        List<String> lines = Files.readString(file, StandardCharsets.UTF_8).substring(1).lines().toList();
        assertEquals(2, lines.size());
        String sep = lines.get(0).contains(";") ? ";" : ",";
        assertEquals(lines.get(0).split(sep).length, lines.get(1).split(sep, -1).length);
        assertTrue(lines.get(1).startsWith("'=Tag" + sep + "AA:BB" + sep + "iBeacon" + sep), lines.get(1));
        assertTrue(lines.get(1).endsWith(T2 + sep + T1 + sep + T3), lines.get(1));
    }

    @Test
    void gpxTypeFollowsTheHighlightOrTheKind() throws Exception {
        Path file = dir.resolve("s.gpx");
        SightingExport.writeGpx(file, List.of(
                new Sighting("C1", Text.literal("Cell <1>"), Text.literal("LTE"), true, -90, 50.5, 8.5, 4, T2, T1, T3),
                new Sighting("C2", Text.literal("Cell 2"), Text.literal("5G NR"), false, -95, 50.6, 8.6, 4, T2, T1, T3)),
                "Serving", null);
        Document gpx = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile());
        assertEquals(2, gpx.getElementsByTagName("wpt").getLength());
        assertEquals("Cell <1>", gpx.getElementsByTagName("name").item(0).getTextContent());
        assertEquals("Serving", gpx.getElementsByTagName("type").item(0).getTextContent());
        assertEquals("5G NR", gpx.getElementsByTagName("type").item(1).getTextContent());
    }
}
