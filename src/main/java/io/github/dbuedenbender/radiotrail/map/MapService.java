package io.github.dbuedenbender.radiotrail.map;

import io.github.dbuedenbender.radiotrail.service.ManagedService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Starts the local tile server with a disk cache. If the start fails, the map loads
 * the tiles directly from the provider (then without an offline cache).
 */
public final class MapService implements ManagedService {

    private static final long MAX_CACHE_BYTES = 300L * 1024 * 1024;
    private static final Duration MAX_AGE = Duration.ofDays(30);

    private TileServer server;
    private TileCache cache;

    public synchronized void start() {
        if (server != null) {
            return;
        }
        try {
            cache = new TileCache(cacheDirectory(), MAX_CACHE_BYTES, MAX_AGE);
            TileServer s = new TileServer(cache, new EsriTileSource());
            s.start();
            server = s;
        } catch (IOException | RuntimeException e) {
            Diagnostics.error("Tile server not started", e);
            server = null;
        }
    }

    public synchronized void stop() {
        if (server != null) {
            server.close();
            server = null;
        }
    }

    /** URL template for Leaflet: the local server or, if it has not started, Esri directly. */
    public synchronized String tileUrl() {
        return server != null ? server.urlTemplate() : EsriTileSource.URL_TEMPLATE;
    }

    public String attribution() {
        return EsriTileSource.ATTRIBUTION;
    }

    public synchronized boolean isCaching() {
        return server != null;
    }

    public synchronized TileCache cache() {
        return cache;
    }

    static Path cacheDirectory() {
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) {
            return Path.of(local, "RadioTrail", "tiles");
        }
        Path home = Path.of(System.getProperty("user.home"));
        return home.resolve(".radiotrail").resolve("tiles");
    }
}
