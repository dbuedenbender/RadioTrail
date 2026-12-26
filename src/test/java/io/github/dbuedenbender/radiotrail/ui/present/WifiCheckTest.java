package io.github.dbuedenbender.radiotrail.ui.present;

import static io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints.ap;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck.Finding;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck.Level;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck.Result;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck.State;
import io.github.dbuedenbender.radiotrail.ui.present.WifiCheck.Topic;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WifiCheckTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final String OWN = "00:00:5E:00:53:10";
    private static final String SECOND = "00:00:5E:00:53:20";
    private static final Text WPA2 = Text.literal("WPA2-Personal");
    private static final int CHANNEL_1 = 2412;
    private static final int CHANNEL_36 = 5180;

    private final Locale original = I18n.locale();

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private static AccessPoint own(int rssi, int frequency) {
        return ap("Home", OWN, rssi, frequency, 20, WPA2, null, true);
    }

    /** 5 minutes of values, the given ones repeated; the last one is the newest. */
    private static List<WifiSample> history(int... rssi) {
        return IntStream.range(0, 60).mapToObj(i ->
                new WifiSample(NOW.minusSeconds(5L * (59 - i)), rssi[i % rssi.length], OWN, 1)).toList();
    }

    private static List<WifiContact> contacts(AccessPoint... aps) {
        return IntStream.range(0, aps.length)
                .mapToObj(i -> TestAccessPoints.contact(i + 1, aps[i], NOW)).toList();
    }

    private static Result check(WifiConnection connection, List<WifiSample> history, AccessPoint... aps) {
        return WifiCheck.check(new WifiSnapshot(NOW, "Adapter", connection, List.of(aps), null), contacts(aps),
                history, NOW);
    }

    /** Connected to the first access point, with a steady signal. */
    private static Result check(AccessPoint... aps) {
        return check(TestAccessPoints.connection(aps[0]), history(aps[0].rssi()), aps);
    }

    private static WifiConnection withRate(AccessPoint ap, double rx, double tx) {
        return new WifiConnection("Adapter", ap.ssid(), ap.ssid(), ap.bssid(), ap.standard(), 80, ap.rssi(), rx, tx,
                ap.channel(), ap.security());
    }

    private static Level level(Result result, Topic topic) {
        return result.findings().stream().filter(f -> f.topic() == topic).map(Finding::level).findFirst().orElse(null);
    }

    @Test
    void goodConnectionHasOnlyGoodFindings() {
        Result r = check(own(-50, CHANNEL_36));
        assertEquals(State.CONNECTED, r.state());
        assertEquals(Level.GOOD, r.level());
        assertEquals("wifi.check.verdict.veryGood", r.verdict().key());
        assertEquals("Home", I18n.t(r.network()));
        assertEquals(List.of(Topic.SECURITY, Topic.SIGNAL, Topic.BAND, Topic.STABILITY, Topic.CHANNEL, Topic.RATE),
                r.findings().stream().map(Finding::topic).toList());
        assertTrue(r.unrated().isEmpty());
        assertEquals("wifi.check.verdict.good", check(own(-65, CHANNEL_36)).verdict().key());
    }

    @Test
    void signalLevels() {
        assertEquals(Level.GOOD, level(check(own(-70, CHANNEL_36)), Topic.SIGNAL));
        assertEquals(Level.NOTICE, level(check(own(-71, CHANNEL_36)), Topic.SIGNAL));
        assertEquals(Level.NOTICE, level(check(own(-80, CHANNEL_36)), Topic.SIGNAL));
        assertEquals(Level.PROBLEM, level(check(own(-81, CHANNEL_36)), Topic.SIGNAL));
        assertEquals("wifi.quality.veryStrong", WifiPresenter.quality(-60).key());
        assertEquals("wifi.quality.strong", WifiPresenter.quality(-61).key());
        assertEquals("wifi.quality.weak", WifiPresenter.quality(-71).key());
        assertEquals("wifi.quality.veryWeak", WifiPresenter.quality(-81).key());
    }

    @Test
    void signalIsTheMedianOfTheLastMinute() {
        AccessPoint ap = own(-90, CHANNEL_36);
        List<WifiSample> history = new ArrayList<>(history(-55));
        history.set(history.size() - 1, new WifiSample(NOW, -90, OWN, 1));
        assertEquals(-55, check(TestAccessPoints.connection(ap), history, ap).rssi());
    }

    @Test
    void valuesBeforeAnInterruptionDoNotCount() {
        AccessPoint ap = own(-50, CHANNEL_36);
        List<WifiSample> history = new ArrayList<>(history(-85));
        history.set(57, new WifiSample(NOW.minusSeconds(10), Double.NaN, OWN, 1));
        history.set(58, new WifiSample(NOW.minusSeconds(5), -50, OWN, 1));
        history.set(59, new WifiSample(NOW, -50, OWN, 1));
        Result r = check(TestAccessPoints.connection(ap), history, ap);
        assertEquals(-50, r.rssi());
        assertNull(level(r, Topic.STABILITY));
        assertEquals("wifi.check.unrated.stability", r.unrated().getFirst().key());
    }

    @Test
    void signalWithoutHistory() {
        AccessPoint ap = own(-64, CHANNEL_36);
        assertEquals(-64, check(TestAccessPoints.connection(ap), List.of(), ap).rssi());
        WifiConnection noRssi = new WifiConnection("Adapter", "Home", "Home", OWN, ap.standard(), 40, null, 100, 100,
                null, WPA2);
        assertEquals(-64, check(noRssi, List.of(), ap).rssi());
        assertEquals(-80, check(noRssi, List.of()).rssi());
    }

    @Test
    void unstableSignal() {
        AccessPoint ap = own(-60, CHANNEL_36);
        WifiConnection c = TestAccessPoints.connection(ap);
        assertEquals(Level.GOOD, level(check(c, history(-55, -60, -65), ap), Topic.STABILITY));
        assertEquals(Level.NOTICE, level(check(c, history(-50, -55, -60, -65), ap), Topic.STABILITY));
        List<WifiSample> outliers = new ArrayList<>(history(-55));
        outliers.set(10, new WifiSample(outliers.get(10).time(), -90, OWN, 1));
        assertEquals(Level.GOOD, level(check(c, outliers, ap), Topic.STABILITY));
    }

    @Test
    void strongerAccessPointOfTheSameNetwork() {
        Result r = check(own(-72, CHANNEL_36), ap("Home", SECOND, -62, 5500));
        assertEquals(Level.NOTICE, level(r, Topic.STRONGER));
        assertNull(level(check(own(-72, CHANNEL_36), ap("Home", SECOND, -63, 5500)), Topic.STRONGER));
        assertNull(level(check(own(-72, CHANNEL_36), ap("Other", SECOND, -40, 5500)), Topic.STRONGER));
        assertNull(level(check(own(-55, CHANNEL_36), ap("Home", SECOND, -40, 5500)), Topic.STRONGER),
                "a very good signal needs no other access point");
        assertNull(level(check(own(-72, CHANNEL_36), ap("Home", SECOND, -50, CHANNEL_1)), Topic.STRONGER),
                "2.4 GHz is no improvement over 5 GHz");
    }

    @Test
    void goneAccessPointIsNoAlternative() {
        AccessPoint own = own(-72, CHANNEL_36);
        AccessPoint strong = ap("Home", SECOND, -50, 5500);
        WifiContact gone = new WifiContact(2, strong, false, NOW, NOW, 5, List.of());
        Result r = WifiCheck.check(new WifiSnapshot(NOW, "Adapter", TestAccessPoints.connection(own), List.of(own),
                null), List.of(TestAccessPoints.contact(1, own, NOW), gone), history(-72), NOW);
        assertNull(level(r, Topic.STRONGER));
    }

    @Test
    void fasterBandOfTheSameNetwork() {
        AccessPoint own = own(-60, CHANNEL_1);
        assertEquals(Level.NOTICE, level(check(own, ap("Home", SECOND, -70, CHANNEL_36)), Topic.BAND));
        assertNull(level(check(own, ap("Home", SECOND, -71, CHANNEL_36)), Topic.BAND));
        assertNull(level(check(own, ap("Home", SECOND, -60, 2462)), Topic.BAND));
        Result both = check(own(-72, CHANNEL_1), ap("Home", SECOND, -55, CHANNEL_36));
        assertEquals(Level.NOTICE, level(both, Topic.STRONGER));
        assertNull(level(both, Topic.BAND), "one tip to switch over is enough");
    }

    @Test
    void security() {
        assertEquals(Level.PROBLEM, level(check(
                ap("Home", OWN, -50, CHANNEL_36, 20, Text.of("wifi.sec.open"), null, true)), Topic.SECURITY));
        Result wep = check(ap("Home", OWN, -50, CHANNEL_36, 20, Text.of("wifi.sec.wep"), null, true));
        assertEquals(Topic.SECURITY, wep.findings().getFirst().topic());
        assertEquals(Level.PROBLEM, wep.level());
        assertNotNull(wep.findings().getFirst().tip());
    }

    @Test
    void withoutTheOwnAccessPointNothingIsGuessed() {
        AccessPoint own = own(-50, CHANNEL_36);
        Result r = check(TestAccessPoints.connection(own), history(-50));
        assertNull(level(r, Topic.SECURITY));
        assertNull(level(r, Topic.CHANNEL));
        assertEquals(3, r.unrated().size());
        AccessPoint open = ap("", OWN, -50, CHANNEL_36, 20, Text.of("wifi.sec.open"), null, true);
        Result openResult = check(TestAccessPoints.connection(open), history(-50));
        assertEquals(Level.PROBLEM, level(openResult, Topic.SECURITY));
        assertEquals("wifi.hidden", openResult.network().key());
    }

    @Test
    void channelLoadReportedByTheAccessPoint() {
        assertEquals(Level.GOOD, level(check(ap("Home", OWN, -50, CHANNEL_36, 20, WPA2, 49, true)), Topic.CHANNEL));
        assertEquals(Level.NOTICE, level(check(ap("Home", OWN, -50, CHANNEL_36, 20, WPA2, 50, true)), Topic.CHANNEL));
        assertEquals(Level.PROBLEM, level(check(ap("Home", OWN, -50, CHANNEL_36, 20, WPA2, 75, true)), Topic.CHANNEL));
    }

    @Test
    void channelLoadFromStrongNeighbours() {
        AccessPoint own = own(-50, CHANNEL_1);
        AccessPoint a = ap("A", "00:00:5E:00:54:10", -60, CHANNEL_1);
        AccessPoint b = ap("B", "00:00:5E:00:55:10", -70, 2422);
        assertEquals(Level.NOTICE, level(check(own, a, b, ap("C", "00:00:5E:00:56:10", -65, CHANNEL_1)),
                Topic.CHANNEL));
        assertEquals(Level.GOOD, level(check(own, a, b, ap("C", "00:00:5E:00:56:10", -71, CHANNEL_1)),
                Topic.CHANNEL), "weak");
        assertEquals(Level.GOOD, level(check(own, a, b, ap("C", "00:00:5E:00:56:10", -60, 2437)),
                Topic.CHANNEL), "other channel");
        assertEquals(Level.GOOD, level(check(own, a, b, ap("Home", "00:00:5E:00:56:10", -60, CHANNEL_1)),
                Topic.CHANNEL), "own network");
        assertEquals(Level.GOOD, level(check(own, a, b, ap("Guest", "02:00:5E:00:53:11", -50, CHANNEL_1)),
                Topic.CHANNEL), "guest network of the own access point");
        assertEquals(Level.GOOD, level(check(own, a, b, ap("A2", "00:00:5E:00:54:11", -60, CHANNEL_1)),
                Topic.CHANNEL), "second network of a neighbour");
    }

    @Test
    void channelRatingAgreesWithTheChannelTab() {
        AccessPoint full = ap("Home", OWN, -50, CHANNEL_36, 20, WPA2, 85, true);
        assertEquals("wifi.check.channel.tip.keep", tip(check(full)), "nobody else is to blame");
        AccessPoint own = own(-50, 2437);
        AccessPoint neighbour = ap("A", "00:00:5E:00:54:10", -50, 2437);
        assertEquals("wifi.check.channel.tip", tip(check(own, neighbour)), "other channels are free");
        assertNull(tip(check(own)));
        AccessPoint measured = ap("Home", OWN, -50, 2437, 20, WPA2, 10, true);
        assertNull(tip(check(measured, neighbour)));
    }

    private static String tip(Result result) {
        return result.findings().stream().filter(f -> f.topic() == Topic.CHANNEL && f.tip() != null)
                .map(f -> f.tip().key()).findFirst().orElse(null);
    }

    @Test
    void valuesOfThePreviousAccessPointDoNotCount() {
        AccessPoint ap = own(-45, CHANNEL_36);
        List<WifiSample> history = new ArrayList<>(history(-85));
        history.replaceAll(s -> new WifiSample(s.time(), s.rssi(), SECOND, 1));
        for (int i = 57; i < 60; i++) {
            history.set(i, new WifiSample(history.get(i).time(), -45, OWN, 1));
        }
        Result r = check(TestAccessPoints.connection(ap), history, ap);
        assertEquals(-45, r.rssi());
        assertTrue(r.unrated().contains(Text.of("wifi.check.unrated.stability")));
    }

    @Test
    void missingSignalOfTheAdapterIsNotPromisedForLater() {
        AccessPoint ap = own(-50, CHANNEL_36);
        WifiConnection c = new WifiConnection("Adapter", "Home", "Home", OWN, ap.standard(), 80, null, 400, 300, 36,
                WPA2);
        assertTrue(check(c, List.of(), ap).unrated().contains(Text.of("wifi.check.unrated.stability.never")));
    }

    @Test
    void dataRate() {
        AccessPoint good = own(-60, CHANNEL_36);
        assertEquals(Level.NOTICE, level(check(withRate(good, 6, 24), history(-60), good), Topic.RATE));
        assertEquals(Level.GOOD, level(check(withRate(good, 6, 400), history(-60), good), Topic.RATE));
        AccessPoint weak = own(-75, CHANNEL_36);
        assertNull(level(check(withRate(weak, 6, 24), history(-75), weak), Topic.RATE), "explained by the signal");
        Result unknown = check(withRate(good, 0, 0), history(-60), good);
        assertNull(level(unknown, Topic.RATE));
        assertEquals("wifi.check.unrated.rate", unknown.unrated().getFirst().key());
    }

    private static Result failed(Text error) {
        return WifiCheck.check(new WifiSnapshot(NOW, null, null, List.of(), error), List.of(), List.of(), NOW);
    }

    @Test
    void statesWithoutARating() {
        assertEquals(State.WAITING, WifiCheck.check(null, List.of(), List.of(), NOW).state());
        assertEquals(State.NOT_CONNECTED, check((WifiConnection) null, List.of()).state());
        assertEquals(State.NO_ADAPTER, failed(null).state());
        assertEquals(State.NO_ADAPTER, failed(Text.of("wifi.err.noAdapter")).state());
        assertEquals(State.ERROR, failed(Text.literal("broken")).state());
        Result denied = failed(Text.of("wifi.err.accessDenied"));
        assertEquals(State.ACCESS_DENIED, denied.state());
        assertNull(denied.rssi());
        I18n.use(Locale.ENGLISH);
        assertTrue(I18n.t(denied.findings().getFirst().tip()).contains("Let desktop apps access your location"));
    }

    @Test
    void details() {
        I18n.use(Locale.ENGLISH);
        AccessPoint own = own(-50, CHANNEL_36);
        var rows = WifiCheck.details(TestAccessPoints.connection(own), contacts(own));
        assertEquals("wifi.conn.bssid", rows.getFirst().getKey());
        assertEquals("Maker", rows.get(1).getValue());
        assertTrue(rows.get(2).getValue().contains("36"));
        WifiConnection other = new WifiConnection("Adapter", "Profile", "Home", OWN, own.standard(), 40, null, 1, 1,
                null, WPA2);
        rows = WifiCheck.details(other, List.of());
        assertTrue(rows.getFirst().getValue().contains("Profile"));
        assertEquals(I18n.t("common.unknown"), rows.get(2).getValue());
    }

    @Test
    void anOpenAccessPointWithTheSameNameIsNotTheOwnNetwork() {
        AccessPoint twin = ap("Home", SECOND, -50, 5500, 20, Text.of("wifi.sec.open"), null, false);
        Result r = check(own(-72, CHANNEL_36), twin);
        assertNull(level(r, Topic.STRONGER));
        assertEquals(Level.NOTICE, level(r, Topic.OPEN_TWIN));
        assertNull(level(check(own(-72, CHANNEL_1), twin), Topic.BAND));
        AccessPoint wep = ap("Home", SECOND, -50, 5500, 20, Text.of("wifi.sec.wep"), null, false);
        assertNull(level(check(own(-72, CHANNEL_36), wep), Topic.STRONGER));
        AccessPoint openOwn = ap("Home", OWN, -72, CHANNEL_36, 20, Text.of("wifi.sec.open"), null, true);
        assertEquals(Level.NOTICE, level(check(openOwn, twin), Topic.STRONGER));
        assertNull(level(check(openOwn, twin), Topic.OPEN_TWIN));
    }
}
