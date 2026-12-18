package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService.RssiSample;
import io.github.dbuedenbender.radiotrail.cellular.Cell;
import io.github.dbuedenbender.radiotrail.gnss.FixDetails;
import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot;
import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot.State;
import io.github.dbuedenbender.radiotrail.gnss.Satellite;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Presentation logic without JavaFX. */
class PresenterTest {

    private static final Instant NOW = Instant.parse("2026-11-09T10:00:00Z");

    private static List<RssiSample> samples(int fromSecondsAgo, int toSecondsAgo, int rssi) {
        List<RssiSample> list = new ArrayList<>();
        for (int ms = fromSecondsAgo * 1000; ms >= toSecondsAgo * 1000; ms -= 250) {
            list.add(new RssiSample(NOW.minusMillis(ms), rssi));
        }
        return list;
    }

    @Test
    void liveSignalDetectsWarmerAndColder() {
        List<RssiSample> warmer = new ArrayList<>(samples(6, 4, -80));
        warmer.addAll(samples(3, 0, -70));
        LiveSignal.State s = LiveSignal.evaluate(warmer, NOW, -75, 5);
        assertEquals(LiveSignal.Trend.WARMER, s.trend());
        assertEquals(-70, s.rssi(), 1e-9);
        assertNull(s.lostSeconds());

        List<RssiSample> colder = new ArrayList<>(samples(6, 4, -60));
        colder.addAll(samples(3, 0, -70));
        assertEquals(LiveSignal.Trend.COLDER, LiveSignal.evaluate(colder, NOW, -75, 5).trend());

        assertEquals(LiveSignal.Trend.SAME, LiveSignal.evaluate(samples(6, 0, -70), NOW, -75, 5).trend());
    }

    @Test
    void liveSignalWithoutHistoryHasNoTrend() {
        LiveSignal.State s = LiveSignal.evaluate(samples(1, 0, -70), NOW, -75, 5);
        assertEquals(LiveSignal.Trend.UNKNOWN, s.trend());
        assertTrue(Double.isNaN(s.diffDb()));
    }

    @Test
    void liveSignalReportsLostAndWaiting() {
        assertEquals(-1L, LiveSignal.evaluate(List.of(), NOW, -75, 5).lostSeconds());
        assertEquals(7L, LiveSignal.evaluate(samples(10, 7, -70), NOW, -75, 5).lostSeconds());
    }

    @Test
    void liveSignalShowsFractionalPacketRate() {
        List<RssiSample> slow = new ArrayList<>(List.of(
                new RssiSample(NOW.minusSeconds(11), -70),
                new RssiSample(NOW.minusSeconds(10), -70)));
        slow.addAll(samples(1, 0, -70));

        assertEquals(0.5, LiveSignal.evaluate(slow, NOW, -75, 5).perSecond(), 1e-9);
        assertEquals(1.3, LiveSignal.evaluate(samples(3, 0, -70), NOW, -75, 5).perSecond(), 1e-9);
        assertEquals(0.0, LiveSignal.evaluate(List.of(), NOW, -75, 5).perSecond(), 1e-9);
    }

    @Test
    void liveDistanceUsesTheTableCalibration() {
        assertEquals(5, LiveSignal.distance(-75, -75, 5), 1e-9);
        assertEquals(50, LiveSignal.distance(-100, -75, 5), 1e-6);
    }

    @Test
    void liveChartShowsOnlyTheWindow() {
        List<RssiSample> list = List.of(new RssiSample(NOW.minusSeconds(100), -90), new RssiSample(NOW.minusSeconds(10), -50));
        List<LiveSignal.Point> points = LiveSignal.points(list, NOW, 60);
        assertEquals(1, points.size());
        assertEquals(-10, points.get(0).seconds(), 1e-9);
        assertEquals(-50, points.get(0).rssi());
    }

    /** Value of the smoothed curve at one point (seconds before now). */
    private static double curveAt(List<double[]> curve, double seconds) {
        return curve.stream().filter(p -> Math.abs(p[0] - seconds) < 1e-9).findFirst().orElseThrow()[1];
    }

    @Test
    void smoothedCurveCoversTheWindowInSteps() {
        List<double[]> curve = LiveSignal.smoothed(samples(60, 0, -70), NOW, 60);
        assertEquals(60 / LiveSignal.STEP_SECONDS + 1, curve.size());
        assertEquals(-60, curve.get(0)[0], 1e-9);
        assertEquals(0, curve.get(curve.size() - 1)[0], 1e-9);
        curve.forEach(p -> assertEquals(-70, p[1], 1e-9, "constant signal stays constant"));
    }

    @Test
    void singleDropoutBarelyMovesTheCurve() {
        List<RssiSample> list = new ArrayList<>();
        for (int s = 30; s >= 0; s--) {
            list.add(new RssiSample(NOW.minusSeconds(s), s % 2 == 0 ? -50 : -52));
        }
        list.set(15, new RssiSample(NOW.minusSeconds(15), -82));   // shadowing, as in the picture at -27 s
        double at = curveAt(LiveSignal.smoothed(list, NOW, 60), -15);
        assertTrue(at > -53, "outlier barely pulls the curve down: " + at);
    }

    @Test
    void smoothedCurveFollowsAStepWithinSeconds() {
        List<RssiSample> list = new ArrayList<>(samples(30, 10, -80));
        list.addAll(samples(9, 0, -60));
        List<double[]> curve = LiveSignal.smoothed(list, NOW, 60);
        assertEquals(-80, curveAt(curve, -15), 0.5);
        assertEquals(-60, curveAt(curve, -4), 0.5);
    }

    @Test
    void smoothedCurveHasGapsWithoutReception() {
        List<RssiSample> list = new ArrayList<>(samples(40, 30, -70));
        list.addAll(samples(10, 0, -70));
        List<double[]> curve = LiveSignal.smoothed(list, NOW, 60);
        assertTrue(Double.isNaN(curveAt(curve, -20)), "20 s without reception");
        assertTrue(Double.isNaN(curveAt(curve, -50)), "before the first value");
        assertEquals(-70, curveAt(curve, -35), 1e-9);
    }

    @Test
    void categoriesGroupTheRestAsOther() {
        List<String> items = List.of("a", "a", "a", "b", "b", "c", "d");
        Map<String, int[]> counts = Categories.count(items, Function.identity(), s -> s.equals("a") ? -50 : -90, -70, 3, "x");
        assertEquals(List.of("a", "b", "x"), List.copyOf(counts.keySet()));
        assertArrayEquals(new int[] {3, 0}, counts.get("a"));
        assertArrayEquals(new int[] {0, 2}, counts.get("x"));

        Map<String, int[]> exact = Categories.count(List.of("a", "b", "c"), Function.identity(), s -> -50, -70, 3, "x");
        assertEquals(List.of("a", "b", "c"), List.copyOf(exact.keySet()), "exactly max categories: no catch-all bar");
    }

    private static AccessPoint ap(String band, int channel, int rssi) {
        return new AccessPoint("net", "AA:BB:CC:DD:EE:FF", rssi, 50, 0, channel, band, 20, Text.literal("ax"),
                Text.literal("WPA2"), null, null, null, null, false, false, false, 100, 10, null, null);
    }

    @Test
    void wifiChannelsSplitBandsAndStrength() {
        List<AccessPoint> aps = List.of(ap("2,4 GHz", 6, -50), ap("2,4 GHz", 6, -80), ap("5 GHz", 36, -60),
                ap("6 GHz", 5, -60), ap("2,4 GHz", 14, -90));
        Map<String, int[]> band24 = WifiPresenter.channels24(aps);
        assertEquals(14, band24.size());
        assertArrayEquals(new int[] {1, 1}, band24.get("6"));
        assertArrayEquals(new int[] {0, 1}, band24.get("14"));
        assertEquals(List.of("36", "6G-5"), List.copyOf(WifiPresenter.channels56(aps).keySet()));
    }

    private static Cell cell(String technology, Double signal) {
        return new Cell(true, technology, null, null, null, null, null, signal, null, null, null, null, null);
    }

    @Test
    void cellularRatingDependsOnTechnology() {
        assertEquals("cell.rating.good", CellularPresenter.rating(cell(Cell.LTE, -85.0)));
        assertEquals("cell.rating.excellent", CellularPresenter.rating(cell(Cell.GSM, -65.0)));
        assertEquals("cell.rating.none", CellularPresenter.rating(cell(Cell.LTE, -120.0)));
        assertEquals("common.unknown", CellularPresenter.rating(cell(Cell.LTE, null)));
        assertEquals(1, CellularPresenter.ratingLevel(cell(Cell.LTE, -95.0)));
        assertEquals("RSRP", CellularPresenter.signalName(Cell.NR));
        assertEquals("RSCP", CellularPresenter.signalName(Cell.UMTS));
    }

    @Test
    void satelliteNamesAndBars() {
        Satellite gps = new Satellite(5, Satellite.GPS, true, 40, 100, 42);
        Satellite gal = new Satellite(319, Satellite.GALILEO, false, 20, 200, 30);
        Satellite silent = new Satellite(76, Satellite.GLONASS, false, 10, 10, 0);
        assertEquals("G05", SatellitePresenter.shortName(gps));
        assertEquals("E19", SatellitePresenter.shortName(gal));
        assertEquals("R12", SatellitePresenter.shortName(silent));
        Map<String, int[]> bars = SatellitePresenter.bars(List.of(gal, silent, gps));
        assertEquals(List.of("G05  (GPS)", "E19  (Galileo)"), List.copyOf(bars.keySet()));
        assertArrayEquals(new int[] {0, 30}, bars.get("E19  (Galileo)"));
        assertEquals("GLONASS 0/1  ·  GPS 1/1  ·  Galileo 0/1", SatellitePresenter.systems(List.of(gps, gal, silent)));
        assertEquals("gnss.rating.good", SatellitePresenter.snrRating(35));
    }

    @Test
    void satelliteStatusSeparatesBlockedFromLow() {
        assertEquals(SatellitePresenter.Status.USED,
                SatellitePresenter.status(new Satellite(5, Satellite.GPS, true, 40, 100, 42)));
        assertEquals(SatellitePresenter.Status.RECEIVED,
                SatellitePresenter.status(new Satellite(5, Satellite.GPS, false, 5, 100, 18)));
        assertEquals(SatellitePresenter.Status.NO_SIGNAL,
                SatellitePresenter.status(new Satellite(244, Satellite.BEIDOU, false, 64, 69, 0)));
        assertEquals(SatellitePresenter.Status.NO_SIGNAL,
                SatellitePresenter.status(new Satellite(244, Satellite.BEIDOU, false, 10, 69, 0)));
        assertEquals(SatellitePresenter.Status.LOW,
                SatellitePresenter.status(new Satellite(202, Satellite.BEIDOU, false, 1, 105, 0)));
        assertEquals(SatellitePresenter.Status.UNKNOWN,
                SatellitePresenter.status(new Satellite(9, Satellite.GPS, false, Double.NaN, Double.NaN, 0)));
        assertEquals(SatellitePresenter.Status.UNKNOWN,
                SatellitePresenter.status(new Satellite(520, Satellite.SBAS, false, 0, 0, 0)), "0°/0° is a placeholder");
        assertEquals(SatellitePresenter.Status.LOW,
                SatellitePresenter.status(new Satellite(528, Satellite.SBAS, false, 0, 101, 0)));
        assertEquals("S28", SatellitePresenter.shortName(new Satellite(528, Satellite.SBAS, false, 0, 101, 0)));
        assertEquals("S23", SatellitePresenter.shortName(new Satellite(123, Satellite.SBAS, false, 0, 101, 0)));
        assertEquals("gnss.status.noSignal", SatellitePresenter.statusKey(SatellitePresenter.Status.NO_SIGNAL));
    }

    private static GnssSnapshot gnss(State state, List<Satellite> satellites) {
        return new GnssSnapshot(NOW, state, null, satellites, false, Double.NaN, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, FixDetails.NONE, Text.literal("message"));
    }

    @Test
    void onlyRunningSnapshotsHaveLiveSatelliteData() {
        assertTrue(SatellitePresenter.hasLiveData(gnss(State.RUNNING, List.of())));
        assertTrue(SatellitePresenter.hasLiveData(gnss(State.RUNNING,
                List.of(new Satellite(5, Satellite.GPS, true, 40, 100, 40)))));
        for (State state : List.of(State.WAITING, State.NOT_ELEVATED, State.NO_DEVICE, State.ACCESS_DENIED,
                State.SESSION_REJECTED, State.ERROR)) {
            assertFalse(SatellitePresenter.hasLiveData(gnss(state,
                    List.of(new Satellite(5, Satellite.GPS, true, 40, 100, 40)))), state + " must clear the views");
        }
        assertFalse(SatellitePresenter.hasLiveData(null));
    }

    @Test
    void gnssStatesMapToStatusAndHintKeys() {
        assertEquals("gnss.state.running", SatellitePresenter.stateKey(State.RUNNING));
        assertEquals("gnss.state.waiting", SatellitePresenter.stateKey(State.WAITING));
        assertEquals("gnss.state.notElevated", SatellitePresenter.stateKey(State.NOT_ELEVATED));
        assertEquals("gnss.state.noDevice", SatellitePresenter.stateKey(State.NO_DEVICE));
        assertEquals("gnss.state.accessDenied", SatellitePresenter.stateKey(State.ACCESS_DENIED));
        assertEquals("gnss.state.rejected", SatellitePresenter.stateKey(State.SESSION_REJECTED));
        assertEquals("gnss.state.error", SatellitePresenter.stateKey(State.ERROR));

        List<Satellite> one = List.of(new Satellite(5, Satellite.GPS, true, 40, 100, 40));
        assertEquals("gnss.hint.notElevated", SatellitePresenter.hintKey(gnss(State.NOT_ELEVATED, one)));
        assertEquals("gnss.hint.rejected", SatellitePresenter.hintKey(gnss(State.SESSION_REJECTED, one)));
        assertEquals("gnss.hint.waiting", SatellitePresenter.hintKey(gnss(State.WAITING, one)));
        assertEquals("gnss.hint.noSatellites", SatellitePresenter.hintKey(gnss(State.RUNNING, List.of())));
        assertNull(SatellitePresenter.hintKey(gnss(State.RUNNING, one)));
        assertNull(SatellitePresenter.hintKey(gnss(State.ERROR, one)));
        assertNull(SatellitePresenter.hintKey(gnss(State.NO_DEVICE, one)));
        assertNull(SatellitePresenter.hintKey(null));
    }

    @Test
    void satelliteSystemRowsEndWithTheTotal() {
        List<SatellitePresenter.SystemRow> rows = SatellitePresenter.systemRows(List.of(
                new Satellite(5, Satellite.GPS, true, 40, 100, 40),
                new Satellite(7, Satellite.GPS, false, 20, 100, 30),
                new Satellite(9, Satellite.GPS, false, 5, 100, 0),
                new Satellite(319, Satellite.GALILEO, true, 20, 200, 20)));
        assertEquals(new SatellitePresenter.SystemRow(Satellite.GPS, 3, 2, 1, 35), rows.get(0));
        assertEquals(new SatellitePresenter.SystemRow(Satellite.GALILEO, 1, 1, 1, 20), rows.get(1));
        assertEquals(new SatellitePresenter.SystemRow(null, 4, 3, 2, 30), rows.get(2));
        assertTrue(SatellitePresenter.systemRows(List.of()).isEmpty());
    }
}
