package io.github.dbuedenbender.radiotrail.map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TileCacheTest {

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

    private TileCache cache(long maxBytes) {
        return new TileCache(dir, maxBytes, Duration.ofDays(30), clock);
    }

    @Test
    void missingTileIsEmpty() {
        assertTrue(cache(1000).get(new Tile(1, 0, 0)).isEmpty());
    }

    @Test
    void storesAndReadsTile() {
        TileCache cache = cache(1000);
        Tile tile = new Tile(3, 2, 1);
        cache.put(tile, new byte[] {1, 2, 3});
        TileCache.Entry entry = cache.get(tile).orElseThrow();
        assertArrayEquals(new byte[] {1, 2, 3}, entry.data());
        assertTrue(entry.fresh());
        assertEquals(3, cache.sizeBytes());
        assertEquals(1, cache.count());
        assertTrue(Files.exists(dir.resolve("3").resolve("2").resolve("1.tile")));
    }

    @Test
    void tileBecomesStaleAfterMaxAge() {
        TileCache cache = cache(1000);
        Tile tile = new Tile(1, 1, 1);
        cache.put(tile, new byte[] {9});
        clock.advance(Duration.ofDays(31));
        TileCache.Entry entry = cache.get(tile).orElseThrow();
        assertFalse(entry.fresh());
        assertArrayEquals(new byte[] {9}, entry.data());
    }

    @Test
    void overwriteKeepsSizeCorrect() {
        TileCache cache = cache(1000);
        Tile tile = new Tile(1, 0, 1);
        cache.put(tile, new byte[10]);
        cache.put(tile, new byte[4]);
        assertEquals(4, cache.sizeBytes());
        assertEquals(1, cache.count());
    }

    @Test
    void noTempFilesLeft() throws Exception {
        TileCache cache = cache(1000);
        cache.put(new Tile(2, 1, 1), new byte[5]);
        try (Stream<Path> files = Files.walk(dir)) {
            assertEquals(0, files.filter(p -> p.toString().endsWith(".tmp")).count());
        }
    }

    @Test
    void existingCacheIsCountedOnStart() {
        cache(1000).put(new Tile(2, 0, 0), new byte[7]);
        assertEquals(7, cache(1000).sizeBytes());
    }

    @Test
    void prunesLeastRecentlyUsedTiles() {
        TileCache cache = cache(100);
        Tile oldest = new Tile(4, 0, 0);
        Tile used = new Tile(4, 1, 0);
        cache.put(oldest, new byte[40]);
        clock.advance(Duration.ofMinutes(1));
        cache.put(used, new byte[40]);
        clock.advance(Duration.ofMinutes(1));
        cache.get(used);
        clock.advance(Duration.ofMinutes(1));
        cache.put(new Tile(4, 2, 0), new byte[40]);

        assertTrue(cache.sizeBytes() <= 80, "at most 80 % used after pruning");
        assertTrue(cache.get(oldest).isEmpty(), "oldest tile deleted");
        assertTrue(cache.get(used).isPresent(), "most recently read tile stays");
    }

    @Test
    void writeErrorsAreIgnored() throws Exception {
        TileCache cache = cache(1000);
        Files.writeString(dir.resolve("5"), "blockiert das Verzeichnis");
        cache.put(new Tile(5, 0, 0), new byte[3]);
        assertTrue(cache.get(new Tile(5, 0, 0)).isEmpty());
        assertEquals(0, cache.sizeBytes());
    }
}
