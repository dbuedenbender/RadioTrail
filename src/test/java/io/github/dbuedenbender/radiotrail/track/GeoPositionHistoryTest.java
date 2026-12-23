package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.location.AltitudeReference;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.location.TestFixes;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.LocationProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** History and time-to-first-fix; without a background thread and without the JavaFX toolkit. */
class GeoPositionHistoryTest {

    private static final Instant START = Instant.parse("2026-10-28T08:00:00Z");

    private GeoPositionService service;

    @BeforeEach
    void setUp() {
        service = new GeoPositionService();
        service.markStarted(START);
    }

    private static Sample sample(int secondsAfterStart, PositionSource source) {
        Instant t = START.plusSeconds(secondsAfterStart);
        Fix fix = TestFixes.full(50, 8, 5, Double.NaN, Double.NaN, t, AltitudeReference.UNSPECIFIED,
                Double.NaN, Double.NaN, source, Double.NaN, Double.NaN, Double.NaN);
        return new Sample(t, fix, 0, Double.NaN, -1, Double.NaN);
    }

    @Test
    void timeToFirstFixUsesAnySourceButSatelliteFixWaitsForSatellite() {
        service.record(sample(3, PositionSource.WIFI));
        assertEquals(Duration.ofSeconds(3), service.timeToFirstFix());
        assertNull(service.timeToFirstSatelliteFix());

        service.record(sample(12, PositionSource.SATELLITE));
        service.record(sample(20, PositionSource.SATELLITE));
        assertEquals(Duration.ofSeconds(3), service.timeToFirstFix());
        assertEquals(Duration.ofSeconds(12), service.timeToFirstSatelliteFix());
    }

    @Test
    void historyIsLimited() {
        for (int i = 0; i < GeoPositionService.MAX_HISTORY + 50; i++) {
            service.record(sample(i, PositionSource.SATELLITE));
        }
        assertEquals(GeoPositionService.MAX_HISTORY, service.history().size());
        assertEquals(START.plusSeconds(50), service.history().get(0).receivedAt(), "oldest points are dropped");
    }

    @Test
    void resetClearsHistoryButKeepsTimeToFirstFix() {
        service.record(sample(5, PositionSource.SATELLITE));
        service.resetTrack();
        assertTrue(service.history().isEmpty());
        assertEquals(Duration.ofSeconds(5), service.timeToFirstSatelliteFix());
        assertEquals(0, service.motion().distanceMeters());
    }

    /** The user types a note after the fix was taken; what happens in between must not move or lose the waypoint. */
    @Test
    void waypointKeepsTheGivenPlaceAndTimeEvenAfterAReset() {
        List<Waypoint> reported = new ArrayList<>();
        service.addTrackListener(new TrackListener() {
            @Override
            public void sample(Sample sample) {
            }

            @Override
            public void waypoint(Waypoint waypoint) {
                reported.add(waypoint);
            }

            @Override
            public void reset() {
            }
        });
        Fix here = TestFixes.at(50, 8, 5, START);
        assertNull(service.currentFix());
        service.record(sample(10, PositionSource.SATELLITE));
        service.resetTrack();

        service.addWaypoint(here, START.plusSeconds(1), " Gate ");

        List<Waypoint> expected = List.of(new Waypoint(START.plusSeconds(1), 50, 8, 5, "Gate"));
        assertEquals(expected, service.waypoints());
        assertEquals(expected, reported);
    }

    @Test
    void trackContinuesAfterRestore() {
        service.restore(List.of(sample(0, PositionSource.SATELLITE), sample(1, PositionSource.SATELLITE)), List.of());
        assertEquals(2, service.history().size());

        // about 70 m further north; the second fix confirms the movement
        service.track(TestFixes.at(50.0006, 8, 5, START.plusSeconds(10)));
        Motion moved = service.track(TestFixes.at(50.00065, 8, 5, START.plusSeconds(11)));
        assertTrue(moved.distanceMeters() > 50, "distance keeps growing after restore");
    }

    @Test
    void reopensTheSourceAfterAnError() throws Exception {
        Fix fix = TestFixes.at(50, 8, 5, START);
        AtomicInteger opened = new AtomicInteger();
        GeoPositionService flaky = new GeoPositionService(() -> {
            if (opened.incrementAndGet() == 1) {
                throw new IllegalStateException("location not ready");
            }
            return new LocationProvider() {
                @Override
                public Fix read() {
                    return fix;
                }

                @Override
                public Text statusText() {
                    return Text.literal("");
                }

                @Override
                public boolean hasError() {
                    return false;
                }

                @Override
                public String name() {
                    return "Test";
                }

                @Override
                public void close() {
                }
            };
        }, 1, 1);
        flaky.start();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (flaky.fix() == null && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
            assertEquals(fix, flaky.fix());
            assertFalse(flaky.error());
        } finally {
            flaky.stop();
        }
    }

    @Test
    void historyCannotBeModifiedFromOutside() {
        service.record(sample(1, PositionSource.WIFI));
        service.history().clear();
        assertEquals(1, service.history().size(), "history() returns a copy");
    }

    @Test
    void sampleTakesSensorSpeedOrCalculatedSpeed() {
        Fix withSpeed = TestFixes.satellite(50, 8, START);
        assertEquals(1.5 * 3.6, GeoPositionService.createSample(withSpeed, TestMotions.of(9, 0, 42), RadioContext.NONE).speedKmh(), 1e-9);
        Fix withoutSpeed = TestFixes.at(50, 8, 5, START);
        Sample s = GeoPositionService.createSample(withoutSpeed, TestMotions.of(9, 0, 42), RadioContext.NONE);
        assertEquals(9, s.speedKmh());
        assertEquals(42, s.distanceMeters());
        assertEquals(-1, s.wifiAccessPoints(), "unknown without a Wi-Fi scan");
    }
}
