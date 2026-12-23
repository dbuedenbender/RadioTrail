package io.github.dbuedenbender.radiotrail.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.track.Waypoint;
import io.github.dbuedenbender.radiotrail.ui.present.RecordingTrack;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class MapBridgeTest {

    @Test
    void javascriptStringLiteralsEscapeQuotesAndLineBreaks() {
        assertEquals("'plain'", MapBridge.literal("plain"));
        assertEquals("'a\\'b\\\\c\\nd\\re\\u2028f\\u2029g'", MapBridge.literal("a'b\\c\nd\re\u2028f\u2029g"));
    }

    @Test
    void htmlEscapesMarkupButKeepsLineBreakMarker() {
        assertEquals("&lt;script&gt;alert(\"x\")&lt;/script&gt;", MapBridge.html("<script>alert(\"x\")</script>"));
        assertEquals("A &amp; B<br>C", MapBridge.html("A & B<br>C"));
        assertEquals("A  B", MapBridge.html("A\n\rB"));
        assertEquals("&amp;lt;b&amp;gt;", MapBridge.html("&lt;b&gt;"), "literal entities stay escaped");
    }

    @Test
    void sightingAndTrackPointsUseJsonSyntax() {
        assertEquals("[50.8800000,7.8700000,true,'Tag<br>AA:BB']",
                MapBridge.sightingPoint(50.88, 7.87, true, "Tag<br>AA:BB"));
        assertEquals("[50.8800000,7.8700000,false,'a\\'b']",
                MapBridge.sightingPoint(50.88, 7.87, false, "a'b"));
        assertEquals("[50.8800000,7.8700000,4.5]", MapBridge.trackPoint(new double[] {50.88, 7.87, 4.5}));
    }

    @Test
    void unknownValuesAreNull() {
        assertEquals("[[50.0000000,8.0000000,null],[50.1000000,8.0000000,-67.3]]",
                MapBridge.trackPoints(List.of(new double[] {50, 8, Double.NaN}, new double[] {50.1, 8, -67.25})));
        assertEquals("[]", MapBridge.trackPoints(List.of()));
        assertEquals("null", MapBridge.number(Double.POSITIVE_INFINITY));
        assertEquals("null", MapBridge.bounds(null));
        assertEquals("[[49.0000000,8.0000000],[50.0000000,9.0000000]]", MapBridge.bounds(new RecordingTrack.Bounds(49, 8, 50, 9)));
    }

    @Test
    void waypointNotesAreEscapedForHtmlAndJavaScript() {
        String json = MapBridge.waypoints(List.of(new Waypoint(Instant.EPOCH, 50, 8, Double.NaN,
                "<img src=x onerror=alert('1')>\n\\<br>&lt;")));
        assertTrue(json.startsWith("[[50.0000000,8.0000000,'&lt;img src=x onerror=alert(\\'1\\')&gt; \\\\&lt;br&gt;&amp;lt;<br>"),
                json);
        assertEquals(1, json.split("<", -1).length - 1, "only the line break before the time is markup");
    }

    @Test
    void longNotesAreCutWithoutSplittingACharacter() {
        String json = MapBridge.waypoints(List.of(new Waypoint(Instant.EPOCH, 50, 8, 5, "a".repeat(299) + "\uD83D\uDCE1 end")));
        assertTrue(json.contains("a".repeat(299) + "…<br>"), json);
        assertFalse(json.contains("\uD83D"), json);
    }
}
