package io.github.dbuedenbender.radiotrail.wifi;

import static io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints.ap;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class WifiTrackerTest {

    private static final Instant START = Instant.parse("2026-12-01T10:00:00Z");
    private static final String A = "AA:00:00:00:00:01";
    private static final String B = "AA:00:00:00:00:02";

    private final WifiTracker tracker = new WifiTracker();

    @Test
    void keepsTheNumberAndCollectsTheSignal() {
        tracker.update(START, List.of(ap("one", A, -50, 2412), ap("two", B, -60, 5180)));
        tracker.update(START.plusSeconds(5), List.of(ap("two", B, -62, 5180), ap("one", A, -52, 2412)));
        List<WifiContact> contacts = tracker.contacts(START.plusSeconds(6));
        assertEquals(List.of(1, 2), contacts.stream().map(WifiContact::number).toList());
        assertEquals(List.of(-50, -52), contacts.getFirst().signal().stream().map(p -> p.rssi()).toList());
        assertEquals(START, contacts.getFirst().firstSeen());
        assertEquals(START.plusSeconds(5), contacts.getFirst().lastSeen());
        assertEquals(WifiMath.estimateDistance(-51, 2412), contacts.getFirst().distanceMeters(), 1e-9);
    }

    @Test
    void aMissedScanDoesNotHideAnAccessPoint() {
        tracker.update(START, List.of(ap("one", A, -50, 2412)));
        tracker.update(START.plusSeconds(5), List.of());
        assertTrue(tracker.contacts(START.plus(WifiTracker.VISIBLE_FOR)).getFirst().visible());
        assertFalse(tracker.contacts(START.plus(WifiTracker.VISIBLE_FOR).plusMillis(1)).getFirst().visible());
    }

    @Test
    void valuesFromBeforeAGapDoNotCount() {
        tracker.update(START, List.of(ap("one", A, -40, 2412)));
        Instant later = START.plusSeconds(2400);
        tracker.update(later, List.of(ap("one", A, -85, 2412)));
        assertEquals(WifiMath.estimateDistance(-85, 2412), tracker.contacts(later).getFirst().distanceMeters(), 1e-9);
    }

    @Test
    void forgetsAfterAnHour() {
        tracker.update(START, List.of(ap("one", A, -50, 2412), ap("two", B, -60, 5180)));
        Instant later = START.plus(WifiTracker.KEEP_FOR).plusSeconds(1);
        tracker.update(START.plusSeconds(60), List.of(ap("one", A, -51, 2412)));
        tracker.update(later, List.of());
        List<WifiContact> contacts = tracker.contacts(later);
        assertEquals(List.of(1), contacts.stream().map(WifiContact::number).toList());
        assertEquals(1, contacts.getFirst().signal().size());
    }

    @Test
    void securityLevels() {
        assertEquals(SecurityLevel.OPEN, SecurityLevel.of(Text.of("wifi.sec.open")));
        assertEquals(SecurityLevel.OUTDATED, SecurityLevel.of(Text.of("wifi.sec.wep")));
        assertEquals(SecurityLevel.OUTDATED, SecurityLevel.of(Text.of("wifi.sec.wpaLegacy")));
        assertEquals(SecurityLevel.SECURE, SecurityLevel.of(Text.literal("WPA2-Personal")));
    }

    @Test
    void repeatedEntriesAreNoNewValues() {
        AccessPoint first = TestAccessPoints.received(ap("one", A, -50, 2412), START.minusSeconds(3));
        tracker.update(START, List.of(first));
        tracker.update(START.plusSeconds(5), List.of(first));
        WifiContact contact = tracker.contacts(START.plusSeconds(5)).getFirst();
        assertEquals(1, contact.signal().size());
        assertEquals(START.minusSeconds(3), contact.lastSeen());
        tracker.update(START.plusSeconds(100), List.of(first));
        assertFalse(tracker.contacts(START.plusSeconds(100)).getFirst().visible(), "switched off, but still listed");
        tracker.update(START.plusSeconds(110), List.of(TestAccessPoints.received(first, START.plusSeconds(107))));
        assertEquals(2, tracker.contacts(START.plusSeconds(110)).getFirst().signal().size());
    }

    @Test
    void timeOfReception() {
        long fileTime = (START.toEpochMilli() + 11_644_473_600_000L) * 10_000;
        assertEquals(START, WifiScanner.received(fileTime, START.plusSeconds(90)));
        assertEquals(START, WifiScanner.received(fileTime + 5_000_000, START), "never in the future");
        assertNull(WifiScanner.received(0, START));
        assertNull(WifiScanner.received(fileTime, START.minusSeconds(60)));
    }
}
