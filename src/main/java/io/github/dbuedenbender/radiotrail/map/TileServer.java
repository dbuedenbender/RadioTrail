package io.github.dbuedenbender.radiotrail.map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Local tile server (127.0.0.1 only) between the map and the map provider.
 * Order: fresh cache, then network, then stale cache, otherwise 404.
 * Only after several consecutive network errors is the provider considered unreachable, and it is
 * not queried for 15 s, so that the map does not wait for a timeout on every tile while
 * offline. A single slow or failed request does not switch to offline.
 */
public final class TileServer implements AutoCloseable {

    /** Where a tile came from. */
    public enum Origin { CACHE, NETWORK, STALE_CACHE, MISSING }

    /** Result for a tile. */
    public record Result(Origin origin, byte[] data) {
        public Result {
            data = data == null ? null : data.clone();
        }

        @Override
        public byte[] data() {
            return data == null ? null : data.clone();
        }
    }

    static final Duration BACKOFF = Duration.ofSeconds(15);
    static final int FAILURES_UNTIL_OFFLINE = 3;

    private final TileCache cache;
    private final TileSource source;
    private final Clock clock;
    private final AtomicLong offlineUntil = new AtomicLong();
    private final AtomicInteger failures = new AtomicInteger();
    private volatile boolean online = true;
    private HttpServer server;
    private ExecutorService executor;

    public TileServer(TileCache cache, TileSource source) {
        this(cache, source, Clock.systemUTC());
    }

    TileServer(TileCache cache, TileSource source, Clock clock) {
        this.cache = cache;
        this.source = source;
        this.clock = clock;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        executor = Executors.newFixedThreadPool(16, r -> {
            Thread t = new Thread(r, "tile-server");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(executor);
        server.createContext("/tiles/", this::handle);
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** URL template for Leaflet. */
    public String urlTemplate() {
        return "http://127.0.0.1:" + port() + "/tiles/{z}/{x}/{y}";
    }

    /** {@code false} as long as the map provider was last unreachable. */
    public boolean isOnline() {
        return online;
    }

    public Result serve(Tile tile) {
        Optional<TileCache.Entry> cached = cache.get(tile);
        if (cached.isPresent() && cached.get().fresh()) {
            return new Result(Origin.CACHE, cached.get().data());
        }
        if (clock.millis() >= offlineUntil.get()) {
            try {
                byte[] data = source.fetch(tile);
                failures.set(0);
                online = true;
                if (data != null && data.length > 0) {
                    cache.put(tile, data);
                    return new Result(Origin.NETWORK, data);
                }
            } catch (IOException e) {
                if (failures.incrementAndGet() >= FAILURES_UNTIL_OFFLINE) {
                    online = false;
                    offlineUntil.set(clock.millis() + BACKOFF.toMillis());
                    failures.set(0);
                }
            }
        }
        return cached.map(entry -> new Result(Origin.STALE_CACHE, entry.data()))
                .orElseGet(() -> new Result(Origin.MISSING, null));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            // Against DNS rebinding: a web page must not read which tiles (= places) are cached
            String host = exchange.getRequestHeaders().getFirst("Host");
            if (!("127.0.0.1:" + port()).equals(host) && !("localhost:" + port()).equals(host)) {
                exchange.sendResponseHeaders(403, -1);
                return;
            }
            Tile tile = Tile.parse(exchange.getRequestURI().getPath());
            if (tile == null) {
                exchange.sendResponseHeaders(400, -1);
                return;
            }
            Result result = serve(tile);
            exchange.getResponseHeaders().add("X-Tile-Origin", result.origin().name());
            byte[] data = result.data();
            if (data == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", contentType(data));
            exchange.getResponseHeaders().add("Cache-Control", "max-age=3600");
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(data);
            }
        }
    }

    static String contentType(byte[] data) {
        if (data.length >= 4 && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return "image/png";
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[8] == 'W' && data[9] == 'E') {
            return "image/webp";
        }
        return "application/octet-stream";
    }

    @Override
    public synchronized void close() {
        if (server != null) {
            server.stop(0);
            executor.shutdownNow();
            server = null;
        }
    }
}
