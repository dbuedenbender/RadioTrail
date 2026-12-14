package io.github.dbuedenbender.radiotrail.wifi;

/**
 * Source for Wi-Fi scans. The Windows implementation is {@link WifiScanner}; this lets other sources
 * (e.g. replay of recorded data) be used without hardware.
 */
public interface WifiSource extends AutoCloseable {

    /** @param triggerScan additionally trigger a new scan; its result only appears later */
    WifiSnapshot scan(boolean triggerScan);

    @Override
    void close();
}
