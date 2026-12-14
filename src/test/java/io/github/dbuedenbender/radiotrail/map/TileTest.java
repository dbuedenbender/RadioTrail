package io.github.dbuedenbender.radiotrail.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TileTest {

    @Test
    void parsesPath() {
        assertEquals(new Tile(5, 17, 10), Tile.parse("/tiles/5/17/10"));
    }

    @Test
    void ignoresExtension() {
        assertEquals(new Tile(3, 4, 2), Tile.parse("/tiles/3/4/2.png"));
    }

    @Test
    void acceptsBounds() {
        assertEquals(new Tile(0, 0, 0), Tile.parse("/tiles/0/0/0"));
        int max = (1 << Tile.MAX_ZOOM) - 1;
        assertEquals(new Tile(Tile.MAX_ZOOM, max, max), Tile.parse("/tiles/19/" + max + "/" + max));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "/tiles/", "/tiles/1/2", "/tiles/1/2/3/4", "/other/1/0/0",
        "/tiles/a/0/0", "/tiles/1/2/0", "/tiles/1/0/-1", "/tiles/20/0/0", "/tiles/-1/0/0",
        "/tiles/../../etc", "tiles/1/0/0"})
    void rejectsInvalidPaths(String path) {
        assertNull(Tile.parse(path));
    }

    @Test
    void nullPathIsInvalid() {
        assertNull(Tile.parse(null));
    }

    @Test
    void constructorValidates() {
        assertThrows(IllegalArgumentException.class, () -> new Tile(2, 4, 0));
        assertThrows(IllegalArgumentException.class, () -> new Tile(2, 0, 4));
        assertThrows(IllegalArgumentException.class, () -> new Tile(-1, 0, 0));
    }

    @Test
    void toStringIsZxy() {
        assertEquals("7/1/2", new Tile(7, 1, 2).toString());
    }
}
