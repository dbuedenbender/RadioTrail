package io.github.dbuedenbender.radiotrail.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class EventMonitorTest {

    private static final Instant T = Instant.parse("2026-12-16T10:00:00Z");
    private static final Fix FIX = TestFixes.at(50.0, 8.0, 5, T);
    private static final long SECOND = 1_000_000_000L;

    private final MemoryPreferences preferences = new MemoryPreferences();
    private Fix fix = FIX;
    private WifiSnapshot wifi;

    private EventMonitor monitor() {
        return new EventMonitor(() -> fix, () -> wifi, preferences, 5);
    }

    private static WifiSnapshot scan(boolean connected) {
        WifiConnection connection = connected ? new WifiConnection("adapter", "Office", "Office", "02:00:00:00:00:01",
                Text.literal("ax"), 80, -50, 100, 100, 36, Text.literal("WPA2")) : null;
        return new WifiSnapshot(T, "adapter", connection, List.of(), null);
    }

    @Test
    void settingsSurviveARestart() {
        assertEquals(EventSettings.DEFAULT, monitor().settings());
        EventSettings changed = new EventSettings(false, true, 25.5, true);
        EventMonitor monitor = monitor();
        monitor.setSettings(changed);
        assertEquals(changed, monitor.settings());
        assertEquals(changed, monitor().settings());
    }

    @Test
    void invalidStoredSettingsAreReplaced() {
        preferences.put("fixLost", "perhaps");
        for (String invalid : new String[] {"NaN", "Infinity", "abc"}) {
            preferences.put("accuracyLimitMeters", invalid);
            assertEquals(EventSettings.DEFAULT, monitor().settings(), invalid);
        }
        preferences.put("accuracyLimitMeters", "-5");
        assertEquals(EventSettings.MIN_ACCURACY_LIMIT_METERS, monitor().settings().accuracyLimitMeters());
        preferences.put("accuracyLimitMeters", "1e300");
        assertEquals(EventSettings.MAX_ACCURACY_LIMIT_METERS, monitor().settings().accuracyLimitMeters());
    }

    @Test
    void newLimitIsAdjustedToTheAllowedRange() {
        EventMonitor monitor = monitor();
        monitor.setSettings(new EventSettings(true, true, 0, false));
        assertEquals(EventSettings.MIN_ACCURACY_LIMIT_METERS, monitor.settings().accuracyLimitMeters());
        monitor.setSettings(new EventSettings(true, true, Double.NaN, false));
        assertEquals(EventSettings.DEFAULT.accuracyLimitMeters(), monitor.settings().accuracyLimitMeters());
    }

    @Test
    void faultyListenerDoesNotKeepEventsFromTheOthers() {
        EventMonitor monitor = monitor();
        List<Event> received = new ArrayList<>();
        monitor.addListener(event -> {
            throw new IllegalStateException("listener");
        });
        monitor.addListener(received::add);
        monitor.check(T, 0);
        fix = null;
        monitor.check(T, SECOND);
        monitor.check(T, 10 * SECOND);
        assertEquals(1, received.size());
        assertEquals(received, monitor.events());
    }

    /** Off and on again between two checks: the monitor thread never sees the option switched off. */
    @Test
    void quickOffAndOnAlsoForgetsTheState() {
        EventMonitor monitor = monitor();
        monitor.check(T, 0);
        fix = null;
        monitor.check(T, SECOND);
        monitor.check(T, 10 * SECOND);
        assertEquals(1, monitor.events().size());
        monitor.setSettings(new EventSettings(false, false, 10, false));
        monitor.setSettings(EventSettings.DEFAULT);
        fix = FIX;
        monitor.check(T, 11 * SECOND);
        monitor.check(T, 20 * SECOND);
        assertEquals(1, monitor.events().size(), "no all-clear");
    }

    @Test
    void eventListIsBounded() {
        EventMonitor monitor = monitor();
        monitor.setSettings(new EventSettings(false, false, 10, true));
        int checks = EventMonitor.MAX_EVENTS + 51;
        for (int i = 0; i < checks; i++) {
            wifi = scan(i % 2 == 0);
            monitor.check(T.plusSeconds(i), i * SECOND);
        }
        List<Event> events = monitor.events();
        assertEquals(EventMonitor.MAX_EVENTS, events.size());
        assertEquals(T.plusSeconds(checks - 1), events.get(events.size() - 1).time());
    }

    @Test
    void threadKeepsRunningAfterFailures() throws InterruptedException {
        AtomicInteger reads = new AtomicInteger();
        CountDownLatch events = new CountDownLatch(2);
        EventMonitor monitor = new EventMonitor(() -> null, () -> {
            int n = reads.incrementAndGet();
            if (n % 3 == 0) {
                throw new IllegalStateException("source");
            }
            return scan(n % 2 == 0);
        }, preferences, 5);
        monitor.setSettings(new EventSettings(false, false, 10, true));
        monitor.addListener(event -> {
            events.countDown();
            throw new IllegalStateException("listener");
        });
        monitor.start();
        monitor.start();
        try {
            assertTrue(events.await(10, TimeUnit.SECONDS));
        } finally {
            monitor.stop();
            monitor.stop();
        }
    }
}
