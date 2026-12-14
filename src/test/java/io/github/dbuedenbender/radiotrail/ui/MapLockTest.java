package io.github.dbuedenbender.radiotrail.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class MapLockTest {

    private static final String MAP = "jar:file:/C:/app/radiotrail.jar!/io/github/dbuedenbender/radiotrail/map.html";

    @Test
    void trackIsOnlyAppendedWhenItContinuesTheShownOne() {
        double[] a = {50, 8, 5};
        double[] b = {50.1, 8, 5};
        double[] c = {50.2, 8, 5};
        assertFalse(MapController.continuesTrack(java.util.List.of(a), -1, null), "nothing shown yet");
        assertTrue(MapController.continuesTrack(java.util.List.of(a, b, c), 2, b), "extended");
        assertTrue(MapController.continuesTrack(java.util.List.of(a, b), 2, b), "unchanged");
        assertFalse(MapController.continuesTrack(java.util.List.of(a), 2, b), "shorter");
        double[] other = {48, 11, 5};
        assertFalse(MapController.continuesTrack(java.util.List.of(other, other.clone()), 2, b),
                "same length again after reset, but a different track");
    }

    @Test
    void mapItselfIsAllowed() {
        assertTrue(MapController.isMapLocation(MAP, MAP));
        assertTrue(MapController.isMapLocation(MAP + "#zoom", MAP));
        assertTrue(MapController.isMapLocation("", MAP));
        assertTrue(MapController.isMapLocation(null, MAP));
    }

    @Test
    void fileUrlSpellingsAreEquivalent() {
        String javaUrl = "file:/C:/DEVELOPMENT/radiotrail/target/classes/io/github/dbuedenbender/radiotrail/map.html";
        String webViewUrl = "file:///C:/DEVELOPMENT/radiotrail/target/classes/io/github/dbuedenbender/radiotrail/map.html";
        assertTrue(MapController.isMapLocation(webViewUrl, javaUrl));
        assertTrue(MapController.isMapLocation("jar:file:///C:/app/geo.jar!/map.html", "jar:file:/C:/app/geo.jar!/map.html"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://leafletjs.com", "https://www.openstreetmap.org/copyright",
        "file:/C:/Windows/System32/", "https://evil.example/" + "map.html", MAP + "?redirect=https://evil.example"})
    void everythingElseIsBlocked(String location) {
        assertFalse(MapController.isMapLocation(location, MAP), location);
    }
}
