package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;

import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;

/** Scans the Wi-Fi environment in the background every 5 s and reports the result to the listeners. */
public final class WifiService extends BackgroundService<WifiSnapshot, WifiSample> {

    private static final long INTERVAL_MS = 5_000;
    private static final long SCAN_DURATION_MS = 4_000;
    /** 1 h of history at a 5 s interval. */
    private static final int MAX_HISTORY = 720;

    private final Supplier<WifiSource> sources;
    private final WifiTracker tracker = new WifiTracker();

    public WifiService(Supplier<WifiSource> sources) {
        super("wifi-scanner", MAX_HISTORY);
        this.sources = sources;
    }

    /** Access points of the last hour, whether still visible or not; thread-safe. */
    public List<WifiContact> contacts() {
        return tracker.contacts(Instant.now());
    }

    /** Triggers a new scan immediately. */
    public void scanNow() {
        wake();
    }

    @Override
    protected void work() throws InterruptedException {
        try (WifiSource scanner = sources.get()) {
            int cycle = 0;
            while (!Thread.currentThread().isInterrupted()) {
                if (takeWake()) {
                    scanner.scan(true);
                    Thread.sleep(SCAN_DURATION_MS);
                    publish(scanner.scan(false));
                    cycle = 1;
                } else {
                    // every second pass triggers a new scan (every 10 s)
                    publish(scanner.scan(cycle++ % 2 == 0));
                }
                pause(INTERVAL_MS);
            }
        }
    }

    @Override
    protected WifiSnapshot failure(String message) {
        return WifiSnapshot.error(Text.of("wifi.err.unavailable", message));
    }

    @Override
    protected void published(WifiSnapshot result) {
        if (result.error() == null) {
            tracker.update(result.time(), result.accessPoints());
            WifiConnection c = result.connection();
            Integer connectionRssi = c != null ? c.rssi() : null;
            double rssi = connectionRssi != null ? connectionRssi.doubleValue() : Double.NaN;
            addHistory(new WifiSample(result.time(), rssi, c != null ? c.bssid() : null,
                    result.accessPoints().size()));
        }
    }
}
