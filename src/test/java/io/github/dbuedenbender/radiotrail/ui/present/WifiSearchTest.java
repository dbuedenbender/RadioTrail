package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.model.WifiViewModel;
import io.github.dbuedenbender.radiotrail.ui.present.LiveSignal.Trend;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WifiSearchTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant LONG_AGO = NOW.minusSeconds(3600);

    /** One value every 5 s, the last one 2 s ago. */
    private static List<SignalPoint> scans(int... rssi) {
        List<SignalPoint> signal = new ArrayList<>();
        for (int i = 0; i < rssi.length; i++) {
            signal.add(new SignalPoint(NOW.minusSeconds(2 + 5L * (rssi.length - 1 - i)), rssi[i]));
        }
        return signal;
    }

    private static Trend trend(int... rssi) {
        return WifiSearch.evaluate(scans(rssi), LONG_AGO, NOW).trend();
    }

    @Test
    void comparesTheLatestScansWithThoseBefore() {
        assertEquals(Trend.WARMER, trend(-80, -80, -80, -70, -70));
        assertEquals(Trend.COLDER, trend(-60, -60, -60, -66, -66));
        assertEquals(Trend.SAME, trend(-70, -72, -69, -71, -68), "usual fluctuation at rest");
        assertEquals(Trend.SAME, trend(-90, -90, -70, -70, -70, -70, -70), "older values no longer count");
        assertEquals(10, WifiSearch.evaluate(scans(-80, -80, -80, -70, -70), LONG_AGO, NOW).diffDb(), 1e-9);
    }

    @Test
    void noTrendWithTooFewScansOrWithoutReception() {
        assertEquals(Trend.UNKNOWN, trend(-70));
        assertEquals(Trend.UNKNOWN, trend(-70, -60));
        WifiSearch.State lost = WifiSearch.evaluate(scans(-80, -80, -80, -70, -70), LONG_AGO, NOW.plusSeconds(20));
        assertTrue(lost.lost());
        assertEquals(22, lost.ageSeconds());
        assertFalse(WifiSearch.evaluate(scans(-80, -70), LONG_AGO, NOW.plusSeconds(13)).lost(), "normal between scans");
        assertEquals(Trend.UNKNOWN, lost.trend());
    }

    @Test
    void bestValueCountsFromTheStartOfTheSearch() {
        List<SignalPoint> signal = scans(-40, -70, -60, -75);
        WifiSearch.State state = WifiSearch.evaluate(signal, NOW.minusSeconds(13), NOW);
        assertEquals(signal.get(2), state.best());
        assertFalse(state.bestNow());
        assertTrue(WifiSearch.evaluate(scans(-70, -60, -60), LONG_AGO, NOW).bestNow());
        assertNull(WifiSearch.evaluate(signal, NOW, NOW).best());
    }

    @Test
    void neverTheBestSpotWithoutReceptionOrWhileGettingColder() {
        List<SignalPoint> signal = scans(-80, -80, -70, -62, -50);
        assertTrue(WifiSearch.evaluate(signal, LONG_AGO, NOW).bestNow());
        assertFalse(WifiSearch.evaluate(signal, LONG_AGO, NOW.plusSeconds(20)).bestNow());
        WifiSearch.State started = WifiSearch.evaluate(scans(-50, -50, -50, -70, -70), NOW.minusSeconds(8), NOW);
        assertEquals(Trend.UNKNOWN, started.trend(), "values before the start do not count");
    }

    @Test
    void theViewKeepsWhatIsShown() {
        WifiViewModel view = new WifiViewModel();
        assertEquals("NETWORKS", view.scope());
        view.show(3, "OWN", "abc", "60");
        assertEquals(List.of(3, "OWN", "abc", "60"),
                List.of(view.tab(), view.scope(), view.filter(), view.window()));
    }

    @Test
    void searchEndsWithAnotherSelection() {
        WifiViewModel view = new WifiViewModel();
        view.search(3, LONG_AGO);
        view.search(3, NOW);
        view.select(3);
        assertEquals(LONG_AGO, view.searchStart(), "goes on");
        view.select(4);
        assertNull(view.searchStart());
        assertEquals(4, view.selected());
        view.search(4, NOW);
        view.endSearch();
        assertNull(view.searchStart());
    }
}
