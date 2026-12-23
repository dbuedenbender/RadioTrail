package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.Recording;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Places, thinning and selection of the track on the map. */
class TrackPresenterTest {

    private static final Instant START = Instant.parse("2026-10-28T08:00:00Z");
    private static final double METER = 1 / 111_195.0;

    private static Sample sample(double metersNorth, double accuracy, double rssi) {
        return new Sample(START, TestFixes.at(50 + metersNorth * METER, 8, accuracy, null), 0, 0, 3, rssi);
    }

    private static List<double[]> places(Sample... samples) {
        return TrackPlaces.of(List.of(samples), TrackColouring.SIGNAL);
    }

    @Test
    void standstillIsOnePlaceWithTheMeanSignal() {
        List<double[]> places = places(sample(0, 5, -60), sample(3, 5, -70), sample(-3, 5, -80));
        assertEquals(1, places.size());
        assertEquals(-70, places.getFirst()[2], 1e-9);
    }

    @Test
    void movementGivesNewPlacesIncludingTheLastOne() {
        List<double[]> places = places(sample(0, 5, -50), sample(8, 5, -60), sample(16, 5, -70), sample(24, 5, -80));
        assertArrayEquals(new double[] {-50, -60, -70, -80}, places.stream().mapToDouble(p -> p[2]).toArray(), 1e-9);
    }

    @Test
    void singleOutlierIsNoPlaceButItsSignalCounts() {
        List<double[]> places = places(sample(0, 5, -60), sample(10, 5, -80), sample(1, 5, -70));
        assertEquals(1, places.size());
        assertEquals(-70, places.getFirst()[2], 1e-9);
    }

    @Test
    void farPointOfASparseTrackIsKeptEvenIfItReturns() {
        assertEquals(3, places(sample(0, Double.NaN, -60), sample(1000, Double.NaN, -60), sample(0, Double.NaN, -60)).size());
    }

    @Test
    void poorAccuracyNeedsALongerMovement() {
        assertEquals(1, places(sample(0, 80, -60), sample(40, 80, -60), sample(60, 80, -60)).size());
    }

    /** 1.4 km at 3 m accuracy, the first fix being wrong by 900 m. */
    @Test
    void coarseFirstFixDoesNotSwallowTheTrack() {
        List<Sample> precise = IntStream.range(0, 1000).mapToObj(i -> sample(1.4 * i, 3, -60)).toList();
        List<Sample> coarse = new ArrayList<>(precise);
        coarse.addFirst(sample(-900, 3000, -90));
        for (TrackColouring colouring : TrackColouring.values()) {
            List<double[]> expected = TrackPlaces.of(precise, colouring);
            List<double[]> places = TrackPlaces.of(coarse, colouring);
            assertTrue(expected.size() > 200, "places: " + expected.size());
            assertEquals(expected.size(), places.size());
            assertArrayEquals(expected.getFirst(), places.getFirst());
        }
        TrackPlaces live = new TrackPlaces(TrackColouring.SIGNAL);
        for (int i = 1; i <= coarse.size(); i++) {
            live.update(coarse.subList(0, i));
        }
        assertEquals(0, live.generation());
        assertArrayEquals(new double[] {50, 8, -60}, live.points().getFirst());
    }

    @Test
    void noiseAtConstantAccuracyIsOnePlace() {
        Random random = new Random(1);
        for (double accuracy : new double[] {3, 20, 100}) {
            double noise = Math.max(5, accuracy) / 2;
            Sample[] samples = IntStream.range(0, 500)
                    .mapToObj(i -> sample((random.nextDouble() * 2 - 1) * 0.99 * noise, accuracy, -60)).toArray(Sample[]::new);
            assertEquals(1, places(samples).size(), "accuracy " + accuracy);
        }
    }

    @Test
    void valuesAreMissingOnlyIfNoSampleHasOne() {
        double none = Double.NaN;
        assertTrue(TrackColouring.SIGNAL.knownIn(List.of(sample(0, none, none), sample(0, none, -60))));
        assertFalse(TrackColouring.SIGNAL.knownIn(List.of(sample(0, 5, none))));
        assertTrue(TrackColouring.ACCURACY.knownIn(List.of(sample(0, 5, none))));
    }

    @Test
    void shortConnectionDoesNotColourAPlaceWithoutOne() {
        double none = Double.NaN;
        assertEquals(Double.NaN, places(sample(0, 5, none), sample(0, 5, none), sample(0, 5, -50)).getFirst()[2]);
        assertEquals(-50, places(sample(0, 5, none), sample(0, 5, -50)).getFirst()[2]);
    }

    @Test
    void liveTrackIsContinuedAndStartsAgainAfterAReset() {
        List<Sample> history = new ArrayList<>(List.of(sample(0, 5, -50), sample(20, 5, -60)));
        TrackPlaces live = new TrackPlaces(TrackColouring.SIGNAL);
        live.update(history);
        int generation = live.generation();
        assertEquals(2, live.points().size());

        history.removeFirst();
        history.add(sample(21, 5, -70));
        live.update(history);
        assertEquals(2, live.points().size(), "samples dropped from the history stay on the map");
        assertEquals(-65, live.points().getLast()[2], 1e-9);
        assertEquals(generation, live.generation());

        live.update(List.of());
        assertTrue(live.points().isEmpty());
        assertNotEquals(generation, live.generation());

        live.update(List.of(sample(0, 5, -55)));
        assertEquals(1, live.points().size());
    }

    @Test
    void oldestLivePlacesAreDroppedInOneBlock() {
        List<Sample> history = IntStream.range(0, 11).mapToObj(i -> sample(20 * i, 5, -i)).toList();
        TrackPlaces live = new TrackPlaces(TrackColouring.SIGNAL, 10);
        live.update(history);
        assertEquals(9, live.points().size());
        assertEquals(1, live.generation());
        assertEquals(-10, live.points().getLast()[2]);
    }

    @Test
    void shortTrackStaysUnchanged() {
        List<double[]> points = List.of(new double[] {50, 8, 1}, new double[] {51, 8, 1});
        assertEquals(points, TrackThinning.thin(points, v -> 0, 2));
    }

    @Test
    void thinningKeepsCornersAndColourChanges() {
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i <= 400; i++) {
            points.add(new double[] {50 + i * 10 * METER, 8, i <= 150 ? -50 : -80});
        }
        for (int i = 1; i <= 400; i++) {
            points.add(new double[] {50 + 4000 * METER, 8 + i * 10 * METER, i <= 200 ? -80 : Double.NaN});
        }
        List<double[]> thin = TrackThinning.thin(points, TrackColouring.SIGNAL::scale, 50);
        assertTrue(thin.size() <= 10, "points: " + thin.size());
        assertTrue(thin.stream().anyMatch(p -> p[0] == points.get(400)[0] && p[1] == 8), "corner");
        assertArrayEquals(new double[] {-50, -80, Double.NaN},
                thin.stream().mapToDouble(p -> p[2]).distinct().toArray(), "colours without mixtures");
        assertEquals(points.get(150)[0], thin.stream().filter(p -> p[2] == -50).toList().getLast()[0], "colour change");
        assertArrayEquals(points.getLast(), thin.getLast());
    }

    @Test
    void largestRecordingWithNoiseIsReducedInTime() {
        Random random = new Random(1);
        List<Sample> samples = new ArrayList<>();
        double lat = 50;
        double lon = 8;
        for (int i = 0; i < 250_000; i++) {
            lat += (random.nextDouble() - 0.4) * 1e-4;
            lon += (random.nextDouble() - 0.5) * 1e-4;
            double rssi = random.nextInt(4) == 0 ? Double.NaN : -50 - random.nextInt(40);
            samples.add(new Sample(START, TestFixes.at(lat, lon, 3, null), 0, 0, -1, rssi));
        }
        Recording recording = new Recording("large", samples, List.of());
        RecordingTrack track = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> RecordingTrack.of(recording, TrackColouring.SIGNAL));
        assertTrue(track.points().size() <= RecordingTrack.MAX_POINTS && track.points().size() > 100,
                "points: " + track.points().size());
    }

    @Test
    void waypointsAreSelectedEvenlyWithFirstAndLast() {
        assertEquals(List.of(0, 33, 66, 99), RecordingTrack.select(IntStream.range(0, 100).boxed().toList(), 4));
        assertEquals(List.of(1, 2), RecordingTrack.select(List.of(1, 2), 2));
    }

    @Test
    void boundsContainSamplesAndWaypoints() {
        Waypoint waypoint = new Waypoint(START, 49, 9, Double.NaN, "");
        assertEquals(new RecordingTrack.Bounds(49, 8, 50, 9),
                RecordingTrack.bounds(new Recording("a", List.of(sample(0, 5, -50)), List.of(waypoint))));
        Recording onlyWaypoints = new Recording("b", List.of(), List.of(waypoint));
        assertEquals(new RecordingTrack.Bounds(49, 9, 49, 9), RecordingTrack.bounds(onlyWaypoints));
        assertTrue(RecordingTrack.of(onlyWaypoints, TrackColouring.ACCURACY).points().isEmpty());
        assertTrue(RecordingTrack.course(onlyWaypoints).isEmpty());
        assertNull(RecordingTrack.bounds(new Recording("c", List.of(), List.of())));
    }

    @Test
    void colourScaleRunsFromRedToGreen() {
        assertEquals(1, TrackColouring.SIGNAL.scale(-40));
        assertEquals(0, TrackColouring.SIGNAL.scale(-90));
        assertEquals(1, TrackColouring.ACCURACY.scale(1));
        assertEquals(0.5, TrackColouring.ACCURACY.scale(10), 1e-9);
        assertEquals(0, TrackColouring.ACCURACY.scale(5000));
        assertEquals(-1, TrackColouring.SIGNAL.scale(Double.NaN));
    }
}
