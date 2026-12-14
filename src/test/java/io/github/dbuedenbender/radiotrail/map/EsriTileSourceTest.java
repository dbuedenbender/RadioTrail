package io.github.dbuedenbender.radiotrail.map;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EsriTileSourceTest {

    @Test
    void urlUsesZYXOrder() {
        assertEquals("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/5/10/17",
                EsriTileSource.uri(new Tile(5, 17, 10)).toString());
    }
}
