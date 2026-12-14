package io.github.dbuedenbender.radiotrail.map;

import java.io.IOException;

/** Fetches tiles from the network. */
@FunctionalInterface
public interface TileSource {

    /**
     * @return image data, or {@code null} if the provider does not have the tile
     * @throws IOException if the provider is unreachable (offline, proxy, timeout)
     */
    byte[] fetch(Tile tile) throws IOException;
}
