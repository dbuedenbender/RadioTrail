package io.github.dbuedenbender.radiotrail.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class EventRulesTest {

    private static final Instant T = Instant.parse("2026-12-16T10:00:00Z");
    private static final EventSettings ALL = new EventSettings(true, true, 10, true);
    private static final EventSettings NONE = new EventSettings(false, false, 10, false);
    private static final EventSettings FIX = new EventSettings(true, false, 10, false);
    private static final EventSettings ACCURACY = new EventSettings(false, true, 10, false);
    private static final EventSettings WIFI = new EventSettings(false, false, 10, true);
    private static final int HOLD = (int) EventRules.HOLD.toSeconds();
    private static final String AP1 = "02:00:00:00:00:01";
    private static final String AP2 = "02:00:00:00:00:02";

    private final EventRules rules = new EventRules();
    /** Close to the overflow, because nanoTime may have any value. */
    private long nanos = Long.MAX_VALUE - 2_000_000_000L;
    private Instant time = T;

    private static Fix fix(double accuracy) {
        return TestFixes.at(50.0, 8.0, accuracy, T);
    }

    private static WifiConnection connection(String ssid, String bssid) {
        return new WifiConnection("adapter", ssid, ssid, bssid, Text.literal("ax"), 80, -50, 100, 100, 36,
                Text.literal("WPA2"));
    }

    private static WifiSnapshot scan(WifiConnection connection) {
        return new WifiSnapshot(T, "adapter", connection, List.of(), null);
    }

    /** One check per second. */
    private List<Event> run(EventSettings settings, int seconds, Fix fix, WifiSnapshot wifi) {
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < seconds; i++) {
            events.addAll(rules.check(settings, fix, wifi, time, nanos));
            nanos += 1_000_000_000L;
            time = time.plusSeconds(1);
        }
        return events;
    }

    private static void assertEvent(List<Event> events, Event.Kind kind, boolean problem, String key) {
        assertEquals(1, events.size(), events.toString());
        assertEquals(kind, events.get(0).kind());
        assertEquals(problem, events.get(0).problem());
        assertEquals(key, events.get(0).message().key());
    }

    private static String in(Locale locale, Event event) {
        Locale original = I18n.locale();
        try {
            I18n.use(locale);
            return event.message().toString();
        } finally {
            I18n.use(original);
        }
    }

    @Test
    void missingPositionAtStartIsNoLoss() {
        assertEquals(List.of(), run(FIX, 100, null, null));
        assertEquals(List.of(), run(FIX, 100, fix(5), null));
    }

    @Test
    void lostAndRegainedPositionIsReportedOnceEach() {
        run(FIX, 3, fix(5), null);
        assertEquals(List.of(), run(FIX, HOLD, null, null));
        Instant reportedAt = time;
        List<Event> lost = run(FIX, 100, null, null);
        assertEvent(lost, Event.Kind.FIX, true, "event.fix.lost");
        assertEquals(reportedAt, lost.get(0).time());
        assertEvent(run(FIX, 100, fix(5), null), Event.Kind.FIX, false, "event.fix.regained");
    }

    @Test
    void briefInterruptionsAreNotReported() {
        for (int i = 0; i < 20; i++) {
            assertEquals(List.of(), run(FIX, 1, fix(5), null));
            assertEquals(List.of(), run(FIX, HOLD, null, null));
        }
    }

    @Test
    void poorAccuracyAndAllClear() {
        assertEquals(List.of(), run(ACCURACY, 20, fix(10), null));
        assertEvent(run(ACCURACY, 20, fix(10.04), null), Event.Kind.ACCURACY, true, "event.accuracy.worse");
        assertEquals(List.of(), run(ACCURACY, 20, fix(9), null), "better, but still too close to the limit");
        assertEvent(run(ACCURACY, 20, fix(8), null), Event.Kind.ACCURACY, false, "event.accuracy.better");
    }

    @Test
    void fluctuatingAccuracyDoesNotFloodTheList() {
        List<Event> events = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            events.addAll(run(ACCURACY, HOLD, fix(12), null));
            events.addAll(run(ACCURACY, 1, fix(7), null));
        }
        assertEquals(List.of(), events);
        run(ACCURACY, HOLD + 1, fix(12), null);
        for (int i = 0; i < 100; i++) {
            events.addAll(run(ACCURACY, HOLD, fix(7), null));
            events.addAll(run(ACCURACY, 1, fix(9.5), null));
        }
        assertEquals(List.of(), events);
    }

    @Test
    void unknownAccuracyNeitherAlarmsNorClears() {
        assertEquals(List.of(), run(ACCURACY, 20, fix(Double.NaN), null));
        run(ACCURACY, 20, fix(50), null);
        assertEquals(List.of(), run(ACCURACY, 20, fix(Double.NaN), null));
        assertEquals(List.of(), run(ACCURACY, 20, null, null));
        assertEvent(run(ACCURACY, 20, fix(5), null), Event.Kind.ACCURACY, false, "event.accuracy.better");
    }

    @Test
    void roamingReportsBothAccessPoints() {
        assertEquals(List.of(), run(WIFI, 3, null, scan(connection("Office", AP1))), "first observation");
        List<Event> events = run(WIFI, 10, null, scan(connection("Office", AP2)));
        assertEvent(events, Event.Kind.WIFI, false, "event.wifi.roamed");
        assertEquals("Wi-Fi “Office” changed from access point " + AP1 + " to " + AP2 + ".",
                in(Locale.ENGLISH, events.get(0)));
    }

    @Test
    void networkChangeDisconnectAndReconnect() {
        run(WIFI, 1, null, scan(connection("Office", AP1)));
        assertEvent(run(WIFI, 5, null, scan(connection("Guest", AP2))), Event.Kind.WIFI, false, "event.wifi.network");
        List<Event> lost = run(WIFI, 5, null, scan(null));
        assertEvent(lost, Event.Kind.WIFI, true, "event.wifi.disconnected");
        assertEquals("Das WLAN ist nicht mehr mit „Guest“ verbunden.", in(Locale.GERMAN, lost.get(0)));
        List<Event> connected = run(WIFI, 5, null, scan(connection("", AP1)));
        assertEvent(connected, Event.Kind.WIFI, false, "event.wifi.connected");
        assertEquals("Wi-Fi is connected to “(hidden)”.", in(Locale.ENGLISH, connected.get(0)));
    }

    @Test
    void failedScansAreIgnored() {
        WifiSnapshot failed = new WifiSnapshot(T, null, null, List.of(), Text.literal("failed"));
        assertEquals(List.of(), run(WIFI, 5, null, null));
        assertEquals(List.of(), run(WIFI, 5, null, failed));
        assertEquals(List.of(), run(WIFI, 5, null, scan(connection("Office", AP1))), "first usable scan");
        assertEquals(List.of(), run(WIFI, 5, null, failed));
        assertEquals(List.of(), run(WIFI, 5, null, scan(connection("Office", AP1))));
        assertEvent(run(WIFI, 5, null, scan(null)), Event.Kind.WIFI, true, "event.wifi.disconnected");
    }

    @Test
    void switchedOffOptionsReportNothing() {
        run(NONE, 10, fix(5), scan(connection("Office", AP1)));
        assertEquals(List.of(), run(NONE, 20, fix(50), scan(null)));
        assertEquals(List.of(), run(NONE, 20, null, scan(connection("Guest", AP2))));
    }

    @Test
    void switchingOffForgetsReportedProblems() {
        run(ALL, 1, fix(50), scan(connection("Office", AP1)));
        assertEquals(1, run(ALL, 10, fix(50), scan(connection("Office", AP1))).size());
        assertEquals(1, run(ALL, 10, null, scan(connection("Office", AP1))).size());
        run(NONE, 1, null, scan(connection("Office", AP1)));
        assertEquals(List.of(), run(ALL, 20, null, scan(connection("Office", AP2))), "nothing was lost since then");
        assertEquals(List.of(), run(ALL, 20, fix(5), scan(connection("Office", AP2))), "no all-clear");
    }

    @Test
    void messagesFollowTheLanguage() {
        Event worse = run(ACCURACY, 20, fix(12.34), null).get(0);
        assertEquals("The accuracy of ± 12.4 m is worse than the limit of 10 m.", in(Locale.ENGLISH, worse));
        assertEquals("Die Genauigkeit von ± 12,4 m ist schlechter als der Grenzwert von 10 m.",
                in(Locale.GERMAN, worse));
    }
}
