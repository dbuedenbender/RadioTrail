package io.github.dbuedenbender.radiotrail.ui.present;

import static io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints.ap;
import static io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints.connection;
import static io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints.contact;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Entry;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Scope;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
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

class WifiPresenterTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final AccessPoint HOME_24 = ap("Home", "02:00:00:00:00:01", -75, 2437);
    private static final AccessPoint HOME_5 = ap("Home", "02:00:00:00:00:02", -65, 5180);
    private static final AccessPoint CAFE = ap("Cafe", "02:00:00:00:00:03", -40, 2412, 20, Text.of("wifi.sec.open"),
            null, false);
    private static final AccessPoint HIDDEN_A = ap("", "02:00:00:00:00:0A", -50, 5180);
    private static final AccessPoint HIDDEN_B = ap("", "02:00:00:00:00:0B", -85, 5180);
    private static final List<WifiContact> ALL = List.of(contact(1, CAFE, NOW), contact(2, HIDDEN_B, NOW),
            contact(3, HOME_24, NOW), contact(4, HIDDEN_A, NOW), contact(5, HOME_5, NOW));

    private Locale original;

    @BeforeEach
    void english() {
        original = I18n.locale();
        I18n.use(Locale.ENGLISH);
    }

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private static List<Integer> numbers(List<Entry> entries) {
        return entries.stream().map(e -> e.contact().number()).toList();
    }

    private static WifiContact withSignal(int number, AccessPoint ap, boolean visible, int... rssi) {
        List<SignalPoint> signal = new ArrayList<>();
        for (int i = 0; i < rssi.length; i++) {
            signal.add(new SignalPoint(NOW.minusSeconds(5L * (rssi.length - 1 - i)), rssi[i]));
        }
        return new WifiContact(number, ap, visible, NOW.minusSeconds(600), NOW, 5, signal);
    }

    @Test
    void eachNetworkOnceWithTheOwnFirst() {
        List<Entry> entries = WifiPresenter.select(ALL, connection(HOME_24), Scope.NETWORKS, "");
        assertEquals(List.of(3, 1, 4, 2), numbers(entries), "the access point in use, then by signal");
        assertEquals(Status.CONNECTED, entries.getFirst().status(), "although another one is stronger");
        assertEquals(List.of(3, 5), entries.getFirst().numbers());
        assertEquals("✓ ×2", entries.getFirst().mark());
        assertEquals("", entries.get(1).mark());
    }

    @Test
    void allAccessPointsAndOwnNetwork() {
        List<Entry> all = WifiPresenter.select(ALL, connection(HOME_24), Scope.ALL, null);
        assertEquals(List.of(3, 5, 1, 4, 2), numbers(all));
        assertEquals(List.of(Status.CONNECTED, Status.OWN_NETWORK, Status.OTHER),
                all.stream().limit(3).map(Entry::status).toList());
        assertEquals("✓ …00:01", all.getFirst().mark(), "tells two access points of the same name apart");
        assertEquals("…00:02", all.get(1).mark());
        assertEquals("✓", WifiPresenter.select(ALL, connection(CAFE), Scope.ALL, "").getFirst().mark());
        assertEquals("", all.get(3).mark(), "the label of a hidden network already contains it");

        assertEquals(List.of(3, 5), numbers(WifiPresenter.select(ALL, connection(HOME_24), Scope.OWN, "")));
        assertEquals(List.of(), WifiPresenter.select(ALL, null, Scope.OWN, ""));
    }

    @Test
    void searchFindsNameAddressAndManufacturer() {
        assertEquals(List.of(1), numbers(WifiPresenter.select(ALL, null, Scope.NETWORKS, " cAf ")));
        List<Entry> byAddress = WifiPresenter.select(ALL, null, Scope.NETWORKS, "00:00:01");
        assertEquals(List.of(5), numbers(byAddress), "the network of the access point with this address");
        assertEquals("×2", byAddress.getFirst().mark());
        assertEquals(5, WifiPresenter.select(ALL, null, Scope.ALL, "maker").size());
        assertEquals(List.of(), WifiPresenter.select(ALL, null, Scope.ALL, "xyz"));
    }

    @Test
    void lostAccessPointsAreLeftOut() {
        WifiContact lost = withSignal(9, HOME_5, false, -40);
        assertEquals(List.of(3), numbers(WifiPresenter.select(List.of(ALL.get(2), lost), null, Scope.NETWORKS, "")));
        assertEquals("Networks: 1  ·  access points: 1  ·  open: 0",
                WifiPresenter.radarSummary(List.of(ALL.get(2), lost)));
        assertEquals("Networks: 4  ·  access points: 5  ·  open: 1", WifiPresenter.radarSummary(ALL));
    }

    @Test
    void smallChangesDoNotSwapRows() {
        WifiContact first = withSignal(1, CAFE, true, -64, -64, -66);
        WifiContact second = withSignal(2, HIDDEN_A, true, -65, -62, -62);
        assertEquals(List.of(1, 2), numbers(WifiPresenter.select(List.of(second, first), null, Scope.ALL, "")));
        assertEquals(-65, WifiPresenter.signal(first));
        assertEquals(-40, WifiPresenter.signal(withSignal(1, CAFE, true)), "without a history the latest value");
    }

    @Test
    void theConnectionDecidesAboutTheStatus() {
        AccessPoint stale = ap("Home", "02:00:00:00:00:01", -60, 2437, 20, Text.literal("WPA2-Personal"), null, true);
        assertEquals(Status.OTHER, WifiPresenter.status(stale, null));
        assertEquals(Status.OWN_NETWORK, WifiPresenter.status(stale, connection(HOME_5)));
        assertEquals(Status.CONNECTED, WifiPresenter.status(stale, connection(HOME_24)));
        assertEquals(Status.OTHER, WifiPresenter.status(HIDDEN_A, connection(HIDDEN_B)));
    }

    @Test
    void relationNamesTheOtherAccessPoints() {
        WifiConnection connection = connection(HOME_24);
        assertEquals("You are connected  ·  one of 2 access points",
                WifiPresenter.relation(ALL.get(2), ALL, connection));
        assertEquals("Your network  ·  one of 2 access points", WifiPresenter.relation(ALL.get(4), ALL, connection));
        assertEquals("Another network", WifiPresenter.relation(ALL.get(3), ALL, connection));
    }

    @Test
    void tooltipExplainsTheRow() {
        List<Entry> networks = WifiPresenter.select(ALL, connection(HOME_24), Scope.NETWORKS, "");
        assertEquals("Home\nYou are connected\n2 access points in range, the one you use is shown",
                WifiPresenter.tooltip(networks.getFirst()));
        assertEquals("Cafe\nAddress 02:00:00:00:00:03", WifiPresenter.tooltip(networks.get(1)));
        assertTrue(WifiPresenter.tooltip(WifiPresenter.select(ALL, connection(HOME_24), Scope.OWN, "").getLast())
                .contains("Your network"));
    }

    @Test
    void labelsInTheChartAreUnique() {
        assertEquals("Home  2.4 GHz  …00:01", WifiPresenter.uniqueLabel(ALL.get(2), ALL));
        List<WifiContact> longNames = List.of(contact(1, ap("x".repeat(32), "02:00:00:00:00:01", -50, 2437), NOW),
                contact(2, ap("x".repeat(32), "02:00:00:00:00:02", -50, 5180), NOW));
        assertEquals("x".repeat(11) + "…  5 GHz  …00:02", WifiPresenter.uniqueLabel(longNames.get(1), longNames));
        assertEquals("Cafe", WifiPresenter.uniqueLabel(ALL.get(0), ALL));
        assertNotEquals(WifiPresenter.uniqueLabel(ALL.get(1), ALL), WifiPresenter.uniqueLabel(ALL.get(3), ALL));
    }

    @Test
    void coloursGoToTheOwnNetworkFirst() {
        assertEquals(List.of(3, 5, 1, 4, 2), WifiPresenter.byImportance(ALL, connection(HOME_24)));
        SeriesColors colors = new SeriesColors();
        colors.assign(List.of(20, 1, 2, 3, 4, 5, 6, 7, 8), 0);
        assertNotEquals(SeriesColors.GREY, colors.color(20));
        assertEquals(SeriesColors.GREY, colors.color(8));
        String kept = colors.color(7);
        colors.assign(List.of(8, 7), 0);
        assertEquals(kept, colors.color(7));
        assertNotEquals(SeriesColors.GREY, colors.color(8));
    }

    @Test
    void distanceIsRoundedAndNeverGuessed() {
        assertEquals("~ 1 m", WifiPresenter.distance(0.2));
        assertEquals("~ 7 m", WifiPresenter.distance(7.4));
        assertEquals("~ 25 m", WifiPresenter.distance(23.8));
        assertEquals("over 100 m", WifiPresenter.distance(180));
        assertEquals("unknown", WifiPresenter.distance(Double.NaN));
    }

    @Test
    void valuesInPlainWords() {
        assertEquals("2.4 GHz, channel 6  ·  reaches far, but is slower", WifiPresenter.channel(HOME_24));
        assertEquals("5 GHz, channel 36  ·  fast, medium range", WifiPresenter.channel(HOME_5));
        assertEquals("6 GHz, channel 1  ·  very fast, short range",
                WifiPresenter.channel(ap("Six", "02:00:00:00:00:06", -50, 5955)));
        assertEquals("Band and channel unknown", WifiPresenter.channel(ap("X", "02:00:00:00:00:07", -50, 0)));
        assertEquals("unknown", WifiPresenter.band(ap("X", "02:00:00:00:00:07", -50, 0)));
        assertTrue(WifiPresenter.security(CAFE).startsWith("Warning"));
        assertTrue(WifiPresenter.security(ap("Old", "02:00:00:00:00:08", -50, 2412, 20, Text.of("wifi.sec.wep"), null,
                false)).startsWith("Warning: WEP"));
        assertNotEquals(WifiPresenter.securityHint(CAFE), WifiPresenter.securityHint(HOME_24));
        assertEquals("Encrypted (WPA2-Personal)", WifiPresenter.security(HOME_24));
        assertEquals("Device: Maker", WifiPresenter.maker(HOME_24));
        assertEquals("very strong", I18n.t(WifiPresenter.quality(-60)));
        assertEquals("strong", I18n.t(WifiPresenter.quality(-70)));
        assertEquals("weak", I18n.t(WifiPresenter.quality(-80)));
        assertEquals("very weak", I18n.t(WifiPresenter.quality(-81)));
    }

    @Test
    void emptyListSaysWhy() {
        WifiSnapshot connected = new WifiSnapshot(NOW, "Adapter", connection(HOME_24), List.of(), null);
        WifiSnapshot offline = new WifiSnapshot(NOW, "Adapter", null, List.of(), null);
        WifiSnapshot failed = new WifiSnapshot(NOW, null, null, List.of(), Text.of("wifi.err.noAdapter"));
        assertEquals(I18n.t("wifi.waiting"), WifiPresenter.emptyList(null, Scope.NETWORKS, ""));
        assertEquals(I18n.t("wifi.err.noAdapter"), WifiPresenter.emptyList(failed, Scope.OWN, ""));
        assertEquals(I18n.t("wifi.page.notConnected"), WifiPresenter.emptyList(offline, Scope.OWN, ""));
        assertEquals(I18n.t("wifi.summary.none"), WifiPresenter.emptyList(connected, Scope.ALL, " "));
        assertEquals(I18n.t("wifi.page.noMatch"), WifiPresenter.emptyList(connected, Scope.ALL, "x"));
    }

    @Test
    void summaryCountsBandsAndNetworks() {
        assertEquals(I18n.t("wifi.summary.none"), WifiPresenter.summary(List.of()));
        String summary = WifiPresenter.summary(ALL.stream().map(WifiContact::accessPoint).toList());
        assertTrue(summary.startsWith("5 access points in 4 networks"), summary);
        assertFalse(summary.contains("FTM"), summary);
    }

    @Test
    void anOpenTwinIsListedAsAnotherNetwork() {
        WifiContact twin = contact(6, ap("Home", "02:00:00:00:00:06", -40, 2437, 20, Text.of("wifi.sec.open"), null,
                false), NOW);
        List<WifiContact> contacts = List.of(ALL.get(2), ALL.get(4), twin);
        List<Entry> entries = WifiPresenter.select(contacts, connection(HOME_24), Scope.NETWORKS, "");
        assertEquals(List.of(3, 6), numbers(entries));
        assertEquals(Status.OTHER, entries.getLast().status());
        assertEquals("Same name as your network, but open",
                WifiPresenter.relation(twin, contacts, connection(HOME_24)));
        assertTrue(WifiPresenter.radarSummary(contacts).startsWith("Networks: 2"));
    }

    @Test
    void theConnectionAlwaysHasAColour() {
        SeriesColors colors = new SeriesColors();
        colors.assign(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9), 0);
        String first = colors.color(1);
        colors.assign(List.of(9, 1, 2, 3, 4, 5, 6, 7, 8), 9);
        assertNotEquals(SeriesColors.GREY, colors.color(9));
        assertEquals(SeriesColors.GREY, colors.color(8), "the least important one gives its colour");
        assertEquals(first, colors.color(1));
    }
}
