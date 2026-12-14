package io.github.dbuedenbender.radiotrail.map;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Esri World Street Map (no API key). The proxy comes from the Windows settings. */
public final class EsriTileSource implements TileSource {

    public static final String URL_TEMPLATE =
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}";
    public static final String ATTRIBUTION =
            "Tiles &copy; Esri &mdash; Esri, HERE, Garmin, &copy; OpenStreetMap contributors";

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    static URI uri(Tile tile) {
        return URI.create(URL_TEMPLATE
                .replace("{z}", Integer.toString(tile.z()))
                .replace("{y}", Integer.toString(tile.y()))
                .replace("{x}", Integer.toString(tile.x())));
    }

    @Override
    public byte[] fetch(Tile tile) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri(tile))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "RadioTrail/1.0")
                .GET()
                .build();
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) {
                return response.body();
            }
            if (status == 404) {
                return null;
            }
            throw new IOException("HTTP " + status);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
