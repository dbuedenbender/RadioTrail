package io.github.dbuedenbender.radiotrail.wifi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class WifiServiceTest {

    /** Records whether each call triggered a scan; the result has no connection and no access points. */
    private static final class FakeSource implements WifiSource {
        final List<Boolean> triggers = new CopyOnWriteArrayList<>();

        @Override
        public WifiSnapshot scan(boolean triggerScan) {
            triggers.add(triggerScan);
            return new WifiSnapshot(Instant.now(), "Wi-Fi", null, List.of(), null);
        }

        @Override
        public void close() {
        }
    }

    @Test
    void firstPassTriggersAScanAndFillsTheHistory() throws Exception {
        FakeSource source = new FakeSource();
        WifiService service = new WifiService(() -> source);
        BlockingQueue<WifiSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            assertEquals(List.of(true), source.triggers);
            WifiSample sample = service.history().getLast();
            assertTrue(Double.isNaN(sample.rssi()), "not connected");
            assertEquals(0, sample.accessPointCount());
        } finally {
            service.stop();
        }
    }

    @Test
    void errorIsPublishedWithoutHistory() throws Exception {
        WifiService service = new WifiService(() -> {
            throw new IllegalStateException("WLAN AutoConfig is not running");
        });
        BlockingQueue<WifiSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            assertNotNull(passes.poll(5, TimeUnit.SECONDS).error());
            assertTrue(service.history().isEmpty());
        } finally {
            service.stop();
        }
    }
}
