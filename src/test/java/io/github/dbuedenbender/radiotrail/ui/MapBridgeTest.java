package io.github.dbuedenbender.radiotrail.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
