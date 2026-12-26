package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Band;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Advice;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Hump;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Kind;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WifiChannelsTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final String MY_ROUTER = "02:00:00:00:01:00";

    private final Locale original = I18n.locale();
    private final List<WifiContact> contacts = new ArrayList<>();
    private WifiConnection connection;

    @BeforeEach
    void english() {
        I18n.use(Locale.ENGLISH);
    }

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private void add(AccessPoint ap) {
        contacts.add(TestAccessPoints.contact(contacts.size() + 1, ap, NOW));
    }

    private void other(int frequency, int width, int rssi) {
        int n = contacts.size() + 1;
        add(TestAccessPoints.ap("Other " + n, "02:00:00:%02d:02:00".formatted(n), rssi, frequency, width,
                Text.literal("WPA2-Personal"), null, false));
    }

    private void mine(int frequency, int width) {
        AccessPoint ap = TestAccessPoints.ap("Home", MY_ROUTER, -45, frequency, width, Text.literal("WPA2-Personal"),
                null, true);
        add(ap);
        connection = TestAccessPoints.connection(ap);
    }

    private List<Hump> humps() {
        return WifiChannels.humps(contacts, connection);
    }

    private Advice advice(Band band) {
        return WifiChannels.advice(humps(), band);
    }

    @Test
    void recommendsTheFreeChannelOnABusyOne() {
        mine(2437, 20);
        other(2437, 20, -50);
        other(2442, 20, -60);
        other(2412, 20, -70);
        Advice a = advice(Band.GHZ_24);
        assertEquals(Kind.CHANGE, a.kind());
        assertEquals(11, a.best().channel());
        assertEquals(6, a.current().channel());
        assertEquals(2, a.current().foreign());
        assertEquals(-50, a.current().strongest());
        assertEquals(new ChannelGrid.Range(2452, 2472), a.recommended());
        assertEquals("Channel 11 would be better than your channel 6 right now", WifiChannels.headline(a));
        String reason = WifiChannels.reason(a);
        assertTrue(reason.contains("Channel 6 overlaps with 2 access points of others "
                + "(the strongest: very strong, -50 dBm)"), reason);
        assertTrue(reason.contains("No other network can be seen on channel 11 here."), reason);
    }

    @Test
    void keepsTheChannelWhenAChangeHardlyHelps() {
        mine(2437, 20);
        other(2437, 20, -70);
        other(2412, 20, -72);
        other(2462, 20, -73);
        Advice a = advice(Band.GHZ_24);
        assertEquals(Kind.KEEP, a.kind());
        assertNull(a.recommended());
        assertEquals("Your channel 6 is fine, even though it is busy", WifiChannels.headline(a));
        assertTrue(WifiChannels.reason(a).contains(I18n.t("wifi.channel.keep.same")));
        assertTrue(WifiChannels.reason(a).contains(I18n.t("wifi.channel.keep.use5")));
    }

    @Test
    void keepsAQuietChannel() {
        mine(2437, 40);
        assertTrue(WifiChannels.reason(advice(Band.GHZ_24)).startsWith("No other network can be seen on channel 6"));
        other(2437, 20, -90);
        Advice a = advice(Band.GHZ_24);
        assertEquals(Kind.KEEP, a.kind());
        assertTrue(a.wide24());
        assertEquals("Your channel 6 is fine", WifiChannels.headline(a));
        assertTrue(WifiChannels.reason(a).contains(I18n.t("wifi.channel.keep.quiet")));
        assertTrue(WifiChannels.reason(a).contains("40 MHz at 2.4 GHz"));
    }

    @Test
    void theOwnRouterDoesNotCountButAnotherAccessPointDoes() {
        mine(2437, 20);
        // guest network of the same router, another access point of the network, a neighbour with a similar address
        add(TestAccessPoints.ap("Guests", "06:00:00:00:01:01", -45, 2437));
        add(TestAccessPoints.ap("Home", "02:00:00:77:01:00", -50, 2437));
        add(TestAccessPoints.ap("Neighbour", "02:00:00:00:01:02", -50, 2412));
        List<Hump> humps = humps();
        assertEquals(List.of(1, 2, 3, 4), humps.stream().map(Hump::number).toList());
        assertEquals(List.of(false, true, false, false), humps.stream().map(Hump::sameRouter).toList());
        assertEquals(Status.OWN_NETWORK, humps.get(2).status());
        Advice a = WifiChannels.advice(humps, Band.GHZ_24);
        assertEquals(0, a.current().foreign());
        assertTrue(a.current().own());
        assertEquals(Kind.CHANGE, a.kind());
        contacts.remove(2);
        Advice alone = advice(Band.GHZ_24);
        assertFalse(alone.current().own());
        assertEquals(Kind.KEEP, alone.kind());
    }

    @Test
    void connectedOnlyWhileTheConnectionSaysSo() {
        mine(2437, 20);
        WifiConnection old = connection;
        connection = null;
        assertEquals(Status.OTHER, humps().getFirst().status());
        AccessPoint next = TestAccessPoints.ap("Home", "02:00:00:55:01:00", -60, 5180);
        connection = TestAccessPoints.connection(next);
        assertEquals(Status.OWN_NETWORK, humps().getFirst().status());
        connection = old;
        assertEquals(Status.CONNECTED, humps().getFirst().status());
    }

    @Test
    void invisibleAccessPointsAndOtherBandsAreLeftOut() {
        other(2437, 20, -50);
        WifiContact c = contacts.getFirst();
        contacts.add(new WifiContact(2, c.accessPoint(), false, NOW, NOW, 1, c.signal()));
        add(TestAccessPoints.ap("60", "02:00:00:00:60:00", -50, 60_480));
        assertEquals(1, humps().size());
    }

    @Test
    void signalIsTheMeanOfTheLatestScans() {
        AccessPoint ap = TestAccessPoints.ap("A", MY_ROUTER, -50, 2437);
        List<SignalPoint> signal = new ArrayList<>(List.of(new SignalPoint(NOW, -10)));
        for (int rssi : new int[] {-60, -60, -60, -50, -50, -50}) {
            signal.add(new SignalPoint(NOW, rssi));
        }
        contacts.add(new WifiContact(1, ap, true, NOW, NOW, 1, signal));
        assertEquals(-55, humps().getFirst().dbm());
        contacts.set(0, new WifiContact(1, ap, true, NOW, NOW, 1, List.of()));
        assertEquals(-50, humps().getFirst().dbm());
    }

    @Test
    void radarChannelsOnlyWinIfTheyAreClearlyBetter() {
        mine(5180, 80);
        other(5200, 80, -60);
        other(5260, 80, -64);
        other(5500, 80, -64);
        other(5580, 80, -64);
        assertEquals(Kind.KEEP, advice(Band.GHZ_5).kind());
        contacts.removeLast();
        Advice a = advice(Band.GHZ_5);
        assertEquals(Kind.CHANGE, a.kind());
        assertEquals(116, a.best().channel());
        assertTrue(a.best().radarCheck());
        assertNull(a.noWaiting());
        String reason = WifiChannels.reason(a);
        assertTrue(reason.contains("With a width of 80 MHz, channel 116 occupies the channels 116–128."), reason);
        assertTrue(reason.contains(I18n.t("wifi.channel.radar")), reason);
    }

    @Test
    void withoutOwnNetworkTheQuietestChannelIsNamed() {
        other(5180, 80, -50);
        Advice a = advice(Band.GHZ_5);
        assertEquals(Kind.CHOOSE, a.kind());
        assertEquals(52, a.best().channel());
        assertEquals(36, a.noWaiting().channel());
        assertEquals("Channel 52 is the least busy right now", WifiChannels.headline(a));
        String reason = WifiChannels.reason(a);
        assertTrue(reason.contains("This assumes a width of 80 MHz"), reason);
        assertTrue(reason.contains("Without this check, channel 36 is the best choice."), reason);
        assertFalse(Double.isNaN(WifiChannels.axis(humps(), a).position(5300)));
    }

    @Test
    void upperChannelsOnlyWhereTheyAreAllowed() {
        AccessPoint ap = TestAccessPoints.ap("US", "02:00:00:00:09:00", -50, 5180, 80, Text.literal("WPA2"), null,
                false);
        add(new AccessPoint(ap.ssid(), ap.bssid(), ap.rssi(), 80, 5180, 36, ap.band(), 80, ap.standard(), ap.security(),
                null, null, "US", null, false, false, false, 102, null, null, null, null));
        Advice a = advice(Band.GHZ_5);
        assertEquals(149, a.best().channel());
        assertFalse(a.best().radarCheck());
        assertFalse(Double.isNaN(WifiChannels.axis(humps(), a).position(5800)));
    }

    @Test
    void sixGigahertzUsesTheChannelsDevicesSearch() {
        mine(5975, 160);
        other(5955, 80, -50);
        Advice a = advice(Band.GHZ_6);
        assertEquals(Kind.CHANGE, a.kind());
        assertEquals(37, a.best().channel());
        assertEquals(new ChannelGrid.Range(6105, 6265), a.best().range());
        contacts.clear();
        mine(5975, 20);
        other(5975, 20, -50);
        assertEquals(21, advice(Band.GHZ_6).best().channel());
    }

    @Test
    void emptyBands() {
        assertEquals(Band.GHZ_24, WifiChannels.defaultBand(List.of()));
        Advice a = advice(Band.GHZ_6);
        assertEquals(Kind.EMPTY, a.kind());
        assertNotNull(WifiChannels.axis(List.of(), a));
        assertEquals("No Wi-Fi in sight at 6 GHz", WifiChannels.headline(a));
        assertEquals(I18n.t("wifi.channel.empty.6"), WifiChannels.reason(a));
        assertEquals(I18n.t("wifi.channel.empty"), WifiChannels.reason(advice(Band.GHZ_5)));
    }

    @Test
    void startsWithTheBandOfTheConnection() {
        other(2412, 20, -50);
        other(5180, 20, -50);
        other(5200, 20, -50);
        assertEquals(Band.GHZ_5, WifiChannels.defaultBand(humps()));
        mine(2437, 20);
        assertEquals(Band.GHZ_24, WifiChannels.defaultBand(humps()));
        assertEquals(2, WifiChannels.count(humps(), Band.GHZ_5));
        I18n.use(Locale.GERMAN);
        assertEquals("2,4 GHz", WifiChannels.bandName(Band.GHZ_24));
    }

    @Test
    void describesWhatIsKnown() {
        mine(5180, 80);
        other(2437, 40, -80);
        other(5660, 160, -70);
        other(2412, 20, -70);
        List<Hump> humps = humps();
        assertEquals("Home\nChannel 36  ·  80 MHz wide (channels 36–48)\n"
                + "Signal: very strong, -45 dBm (mean of the latest scans)\nYou are connected to this one",
                WifiChannels.describe(humps.getFirst()));
        String partly = WifiChannels.describe(humps.get(1));
        assertTrue(partly.contains("160 MHz wide\n") && partly.endsWith(I18n.t("wifi.channel.tip.partly")), partly);
        assertTrue(WifiChannels.describe(humps.get(2)).contains("Channel 1  ·  20 MHz wide"));
        assertTrue(WifiChannels.describe(humps.get(3)).endsWith(I18n.t("wifi.channel.tip.uncertain")));

        add(TestAccessPoints.ap("Guests", "06:00:00:00:01:01", -50, 5180));
        add(TestAccessPoints.ap("Home", "02:00:00:77:01:00", -51, 2437));
        humps = humps();
        assertTrue(WifiChannels.describe(humps.get(1)).endsWith(I18n.t("wifi.channel.tip.sameRouter")));
        assertTrue(WifiChannels.describe(humps.get(2)).endsWith(I18n.t("wifi.channel.tip.own")));
    }

    private Advice adviceWithLoad(Integer load) {
        AccessPoint ap = TestAccessPoints.ap("Home", MY_ROUTER, -45, 2437, 20, Text.literal("WPA2-Personal"), load,
                true);
        contacts.set(0, TestAccessPoints.contact(1, ap, NOW));
        return advice(Band.GHZ_24);
    }

    @Test
    void theReportedLoadCountsMoreThanTheEstimate() {
        mine(2437, 20);
        Advice full = adviceWithLoad(85);
        assertTrue(full.busy());
        assertEquals(Kind.KEEP, full.kind());
        assertEquals("Your channel 6 is busy, but no other one is clearly better", WifiChannels.headline(full));
        assertTrue(WifiChannels.reason(full).contains("a load of 85 %"));
        other(2437, 20, -50);
        assertEquals(Kind.CHANGE, adviceWithLoad(85).kind());
        Advice free = adviceWithLoad(10);
        assertEquals(Kind.KEEP, free.kind());
        assertEquals("Your channel 6 is fine", WifiChannels.headline(free));
        assertFalse(WifiChannels.reason(free).contains(I18n.t("wifi.channel.keep.same")));
        assertEquals(Kind.CHANGE, adviceWithLoad(null).kind());
    }

    @Test
    void severalNetworksOfOneRouterCountOnce() {
        mine(2437, 20);
        for (int i = 0; i < 5; i++) {
            add(TestAccessPoints.ap("Net " + i, "02:00:00:44:02:0" + i, -60, 2437));
        }
        other(2412, 20, -60);
        other(2462, 20, -60);
        Advice a = advice(Band.GHZ_24);
        assertEquals(1, a.current().foreign());
        assertEquals(Kind.KEEP, a.kind());
    }

    @Test
    void theChannelOfTheOwnSecondAccessPointIsNotFree() {
        mine(2437, 20);
        add(TestAccessPoints.ap("Home", "02:00:00:77:01:00", -40, 2412));
        other(2437, 20, -55);
        other(2462, 20, -85);
        assertEquals(11, advice(Band.GHZ_24).best().channel());
        contacts.removeLast();
        other(2462, 20, -30);
        Advice a = advice(Band.GHZ_24);
        assertEquals(Kind.KEEP, a.kind());
        assertTrue(a.best().own() || a.best().channel() == 6);
    }

    @Test
    void quietestOnlyIfItIsTrue() {
        other(5180, 80, -85);
        Advice a = advice(Band.GHZ_5);
        assertEquals(36, a.best().channel());
        assertEquals("Channel 36 is a good choice", WifiChannels.headline(a));
        assertTrue(WifiChannels.reason(a).contains(I18n.t("wifi.channel.choose.quieter")));
    }

    private int bestIn(String country, int... busy) {
        contacts.clear();
        for (int frequency : busy) {
            AccessPoint ap = TestAccessPoints.ap("N" + frequency, "02:00:00:%02d:02:00".formatted(contacts.size()), -40,
                    frequency, 80, Text.literal("WPA2"), null, false);
            add(new AccessPoint(ap.ssid(), ap.bssid(), ap.rssi(), 80, frequency, ap.channel(), ap.band(), 80,
                    ap.standard(), ap.security(), null, null, country, null, false, false, false, 102, null, null,
                    null, null));
        }
        return advice(Band.GHZ_5).best().channel();
    }

    @Test
    void channelsThatAreNotReleasedInTheCountryAreNotRecommended() {
        assertEquals(116, bestIn("DE", 5180, 5260, 5500));
        assertEquals(149, bestIn("CA", 5180, 5260, 5500));
        assertEquals(149, bestIn("CN", 5180, 5260));
    }

    @Test
    void saysWhyThereIsNothing() {
        assertEquals(I18n.t("wifi.check.waiting"), WifiChannels.nothingTitle(null));
        WifiSnapshot denied = new WifiSnapshot(NOW, null, null, List.of(), Text.of("wifi.err.accessDenied"));
        assertEquals(I18n.t("wifi.check.denied"), WifiChannels.nothingTitle(denied));
        assertTrue(WifiChannels.nothingReason(denied).endsWith(I18n.t("wifi.check.denied.tip")));
        WifiSnapshot empty = new WifiSnapshot(NOW, "Adapter", null, List.of(), null);
        assertEquals("No Wi-Fi in sight", WifiChannels.nothingTitle(empty));
        assertEquals(I18n.t("wifi.channel.nothing"), WifiChannels.nothingReason(empty));
    }

    @Test
    void hiddenCurvesAreNamed() {
        mine(2437, 20);
        other(2437, 20, -45);
        other(2437, 20, -45);
        List<Hump> humps = humps();
        Hump own = humps.getFirst();
        assertEquals("Home", WifiChannels.curveLabel(own, List.of()));
        assertEquals("Home", WifiChannels.curveLabel(own, List.of(own)), "same name");
        assertEquals("Home + Other 2", WifiChannels.curveLabel(own, humps.subList(1, 2)));
        assertEquals("Home +2", WifiChannels.curveLabel(own, humps.subList(1, 3)));
    }

    @Test
    void theOwnSecondAccessPointOnTheSameChannelCounts() {
        mine(2437, 20);
        add(TestAccessPoints.ap("Home", "02:00:00:77:01:00", -50, 2437));
        Advice a = adviceWithLoad(60);
        assertEquals(Kind.CHANGE, a.kind());
        assertTrue(a.current().own());
        String reason = WifiChannels.reason(a);
        assertTrue(reason.contains(I18n.t("wifi.channel.others.own")), reason);
        assertTrue(reason.contains(I18n.t("wifi.channel.change.own")), reason);
    }

    @Test
    void aRadarChannelIsAlsoComparedWithTheOwnOne() {
        mine(5180, 80);
        other(5180, 80, -60);
        for (int frequency : new int[] {5260, 5500, 5580, 5660}) {
            other(frequency, 80, -70);
        }
        AccessPoint own = contacts.getFirst().accessPoint();
        contacts.set(0, TestAccessPoints.contact(1, new AccessPoint(own.ssid(), own.bssid(), own.rssi(), 80, 5180, 36,
                own.band(), 80, own.standard(), own.security(), null, null, "US", null, false, true, false, 102, null,
                null, null, null), NOW));
        other(5745, 80, -65);
        Advice a = advice(Band.GHZ_5);
        assertEquals(Kind.CHANGE, a.kind());
        assertTrue(a.best().radarCheck());
        assertNull(a.noWaiting());
    }
}
