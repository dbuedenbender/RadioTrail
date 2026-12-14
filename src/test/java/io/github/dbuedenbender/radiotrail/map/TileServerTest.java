package io.github.dbuedenbender.radiotrail.map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TileServerTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1, 2};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, 3};

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
    private final AtomicInteger calls = new AtomicInteger();
    private volatile boolean networkUp = true;

    private final TileSource fake = tile -> {
        calls.incrementAndGet();
        if (!networkUp) {
            throw new IOException("offline");
        }
        return tile.z() == 19 ? null : PNG;
    };

    private TileCache cache() {
        return new TileCache(dir, 10_000, Duration.ofDays(30), clock);
    }

    private TileServer server() {
        return new TileServer(cache(), fake, clock);
    }

    @Test
    void loadsFromNetworkAndCaches() {
        TileServer server = server();
        Tile tile = new Tile(3, 1, 1);
        assertEquals(TileServer.Origin.NETWORK, server.serve(tile).origin());
        TileServer.Result again = server.serve(tile);
        assertEquals(TileServer.Origin.CACHE, again.origin());
        assertArrayEquals(PNG, again.data());
        assertEquals(1, calls.get(), "second request comes from the cache");
        assertTrue(server.isOnline());
    }

    @Test
    void offlineServesCachedTiles() {
        TileServer server = server();
        Tile tile = new Tile(2, 1, 1);
        server.serve(tile);
        clock.advance(Duration.ofDays(40));
        networkUp = false;
        TileServer.Result result = server.serve(tile);
        assertEquals(TileServer.Origin.STALE_CACHE, result.origin());
        assertArrayEquals(PNG, result.data());
    }

    @Test
    void offlineWithoutCacheIsMissing() {
        networkUp = false;
        TileServer.Result result = server().serve(new Tile(1, 0, 0));
        assertEquals(TileServer.Origin.MISSING, result.origin());
        assertNull(result.data());
    }

    @Test
    void singleFailureDoesNotSwitchOffline() {
        TileServer server = server();
        networkUp = false;
        server.serve(new Tile(1, 0, 0));
        networkUp = true;
        assertEquals(TileServer.Origin.NETWORK, server.serve(new Tile(1, 1, 0)).origin());
        assertEquals(2, calls.get(), "no backoff after just one error");
        assertTrue(server.isOnline());
    }

    @Test
    void successResetsFailureCount() {
        TileServer server = server();
        networkUp = false;
        server.serve(new Tile(2, 0, 0));
        server.serve(new Tile(2, 1, 0));
        networkUp = true;
        server.serve(new Tile(2, 2, 0));
        networkUp = false;
        server.serve(new Tile(2, 3, 0));
        server.serve(new Tile(2, 0, 1));
        assertTrue(server.isOnline(), "only two consecutive errors");
    }

    @Test
    void backsOffAfterRepeatedNetworkErrors() {
        TileServer server = server();
        networkUp = false;
        for (int i = 0; i < TileServer.FAILURES_UNTIL_OFFLINE; i++) {
            server.serve(new Tile(2, i, 0));
        }
        assertFalse(server.isOnline());
        server.serve(new Tile(1, 1, 0));
        server.serve(new Tile(1, 0, 1));
        assertEquals(TileServer.FAILURES_UNTIL_OFFLINE, calls.get(), "no further network attempt during the pause");

        networkUp = true;
        clock.advance(TileServer.BACKOFF.plusSeconds(1));
        assertEquals(TileServer.Origin.NETWORK, server.serve(new Tile(1, 1, 1)).origin());
        assertTrue(server.isOnline());
    }

    @Test
    void unknownTileAtProviderIsMissingButStaysOnline() {
        TileServer server = server();
        TileServer.Result result = server.serve(new Tile(19, 0, 0));
        assertEquals(TileServer.Origin.MISSING, result.origin());
        assertTrue(server.isOnline());
    }

    @Test
    void detectsContentType() {
        assertEquals("image/png", TileServer.contentType(PNG));
        assertEquals("image/jpeg", TileServer.contentType(JPEG));
        assertEquals("image/webp", TileServer.contentType("RIFF....WEBPVP8 ".getBytes()));
        assertEquals("application/octet-stream", TileServer.contentType(new byte[] {1}));
    }

    @Test
    void servesOverHttpOnLoopback() throws Exception {
        try (TileServer server = server()) {
            server.start();
            assertTrue(server.urlTemplate().startsWith("http://127.0.0.1:" + server.port() + "/tiles/"));
            HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
            String base = "http://127.0.0.1:" + server.port();

            HttpResponse<byte[]> ok = get(client, base + "/tiles/4/3/2");
            assertEquals(200, ok.statusCode());
            assertEquals("image/png", ok.headers().firstValue("Content-Type").orElse(""));
            assertEquals("NETWORK", ok.headers().firstValue("X-Tile-Origin").orElse(""));
            assertArrayEquals(PNG, ok.body());

            assertEquals("CACHE", get(client, base + "/tiles/4/3/2").headers().firstValue("X-Tile-Origin").orElse(""));
            assertEquals(400, get(client, base + "/tiles/4/99/2").statusCode());
            assertEquals(404, get(client, base + "/tiles/19/0/0").statusCode());
            assertEquals(404, get(client, base + "/other").statusCode());

            HttpRequest post = HttpRequest.newBuilder(URI.create(base + "/tiles/1/0/0"))
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            assertEquals(405, client.send(post, HttpResponse.BodyHandlers.discarding()).statusCode());
        }
    }

    @Test
    void closeIsIdempotent() throws Exception {
        TileServer server = server();
        server.start();
        server.start();
        server.close();
        server.close();
    }

    private static HttpResponse<byte[]> get(HttpClient client, String url) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }
}
