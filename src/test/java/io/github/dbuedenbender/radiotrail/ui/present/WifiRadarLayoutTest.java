package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.ui.present.WifiRadarLayout.Blip;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.TestAccessPoints;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WifiRadarLayoutTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    private static WifiContact contact(int number, String ssid, int rssi) {
        return TestAccessPoints.contact(number, TestAccessPoints.ap(ssid, bssid(number), rssi, 2437), NOW);
    }

    private static WifiContact contact(int number, String ssid, Text security, boolean connected) {
        return TestAccessPoints.contact(number,
                TestAccessPoints.ap(ssid, bssid(number), -60, 2437, 20, security, null, connected), NOW);
    }

    private static String bssid(int number) {
        return "02:00:00:00:00:%02x".formatted(number);
    }

    private static WifiContact with(WifiContact c, boolean visible, double meters) {
        return new WifiContact(c.number(), c.accessPoint(), visible, c.firstSeen(), c.lastSeen(), meters, c.signal());
    }

    private static List<Integer> labelled(List<Blip> blips) {
        return blips.stream().filter(Blip::labelled).map(Blip::number).toList();
    }

    @Test
    void connectedOnTopThenOwnNetwork() {
        AccessPoint connected = contact(1, "Home", Text.literal("WPA2-Personal"), true).accessPoint();
        WifiConnection connection = TestAccessPoints.connection(connected);
        List<Blip> blips = WifiRadarLayout.layout(List.of(TestAccessPoints.contact(1, connected, NOW),
                contact(2, "Home", -30), contact(3, "Other", -20)), connection, NOW);
        assertEquals(List.of(3, 2, 1), blips.stream().map(Blip::number).toList());
        assertEquals(List.of(Status.OTHER, Status.OWN_NETWORK, Status.CONNECTED),
                blips.stream().map(Blip::status).toList());
        assertEquals(List.of(3, 1), labelled(blips), "the connected one stands for its network, even if weaker");
    }

    @Test
    void eachNetworkIsLabelledOnceAtItsStrongestVisibleAccessPoint() {
        List<Blip> blips = WifiRadarLayout.layout(List.of(contact(1, "A", -70), contact(2, "A", -50),
                with(contact(3, "A", -40), false, 5), contact(4, "", -30), contact(5, "B", -80)), null, NOW);
        assertEquals(List.of(5, 1, 2, 4), blips.stream().map(Blip::number).toList(), "invisible one left out");
        assertEquals(List.of(5, 2), labelled(blips), "hidden networks have no name");
    }

    @Test
    void onlyTheStrongestForeignNetworksAreLabelled() {
        List<WifiContact> many = new ArrayList<>();
        for (int i = 1; i <= 80; i++) {
            many.add(contact(i, "Net " + i, -10 - i));
        }
        List<Blip> blips = WifiRadarLayout.layout(many, null, NOW);
        assertEquals(80, blips.size());
        assertEquals(WifiRadarLayout.LABELLED, labelled(blips).size());
        assertTrue(labelled(blips).contains(1));
        assertTrue(WifiRadarLayout.layout(List.of(), null, NOW).isEmpty());
    }

    @Test
    void distanceGivesTheRadiusAndTheNumberTheAngle() {
        double before = 0;
        for (int ring : WifiRadarLayout.RINGS) {
            assertTrue(WifiRadarLayout.radius(ring) > before);
            before = WifiRadarLayout.radius(ring);
        }
        assertTrue(before < 1);
        assertEquals(1, WifiRadarLayout.radius(5000), 1e-9);
        assertTrue(WifiRadarLayout.radius(0.01) > 0);
        Blip near = WifiRadarLayout.layout(List.of(with(contact(7, "A", -40), true, 3)), null, NOW).getFirst();
        Blip far = WifiRadarLayout.layout(List.of(with(contact(7, "A", -40), true, 30)), null, NOW).getFirst();
        assertEquals(WifiRadarLayout.radius(3), Math.hypot(near.x(), near.y()), 1e-9);
        assertEquals(Math.atan2(near.y(), near.x()), Math.atan2(far.y(), far.x()), 1e-9);
    }

    @Test
    void unknownDistanceIsAtTheEdgeAndMarked() {
        Blip unknown = WifiRadarLayout.layout(List.of(with(contact(1, "A", -40), true, Double.NaN)), null, NOW)
                .getFirst();
        assertFalse(unknown.distanceKnown());
        assertEquals(1, Math.hypot(unknown.x(), unknown.y()), 1e-9);
    }

    @Test
    void openAndOutdatedAreInsecure() {
        List<Blip> blips = WifiRadarLayout.layout(List.of(contact(1, "A", Text.of("wifi.sec.open"), false),
                contact(2, "B", Text.of("wifi.sec.wep"), false),
                contact(3, "C", Text.literal("WPA3-Personal"), false)), null, NOW);
        assertEquals(List.of(1, 2), blips.stream().filter(Blip::insecure).map(Blip::number).sorted().toList());
    }

    @Test
    void fadesOnlyWhenScansMissIt() {
        List<WifiContact> one = List.of(contact(1, "A", -50));
        assertEquals(1, WifiRadarLayout.layout(one, null, NOW.plusSeconds(10)).getFirst().opacity(), 1e-9);
        assertEquals(0.65, WifiRadarLayout.layout(one, null, NOW.plusSeconds(20)).getFirst().opacity(), 1e-9);
        assertEquals(0.3, WifiRadarLayout.layout(one, null, NOW.plusSeconds(60)).getFirst().opacity(), 1e-9);
    }
}
