package io.github.dbuedenbender.radiotrail.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot.State;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class GnssServiceTest {

    private static final Instant FIX_TIME = Instant.parse("2026-12-16T15:17:56Z");

    private static GnssSnapshot running(boolean fixValid) {
        FixDetails details = new FixDetails(FIX_TIME, 290, 0, Double.NaN, 3, 2, 10);
        return new GnssSnapshot(Instant.now(), State.RUNNING, null,
                List.of(new Satellite(5, Satellite.GPS, true, 60, 140, 44), new Satellite(70, Satellite.GLONASS, false, 10, 300, 0)),
                fixValid, 50, 8, 3, 1.2, 0.8, 0.9, details, null);
    }

    /** Delivers the start state, then the given results once. */
    private static final class FakeSource implements SatelliteSource {
        final AtomicBoolean closed = new AtomicBoolean();
        private final GnssSnapshot start;
        final BlockingQueue<GnssSnapshot> results;

        FakeSource(GnssSnapshot start, GnssSnapshot... results) {
            this.start = start;
            this.results = new LinkedBlockingQueue<>(List.of(results));
        }

        @Override
        public GnssSnapshot start() {
            return start;
        }

        @Override
        public GnssSnapshot next(int timeoutMillis) throws InterruptedException {
            return results.poll(timeoutMillis, TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() {
            closed.set(true);
        }
    }

    private static BlockingQueue<GnssSnapshot> listen(GnssService service) {
        BlockingQueue<GnssSnapshot> published = new LinkedBlockingQueue<>();
        service.addListener(published::add);
        return published;
    }

    @Test
    void withoutAdminRightsTheDriverIsNotOpened() {
        AtomicBoolean opened = new AtomicBoolean();
        GnssService service = new GnssService(() -> {
            opened.set(true);
            return new FakeSource(GnssSnapshot.of(State.WAITING, null));
        }, false);
        service.start();
        service.stop();
        assertEquals(State.NOT_ELEVATED, service.latest().state());
        assertFalse(opened.get());
    }

    @Test
    void validFixesFeedClockAndHistory() throws Exception {
        FakeSource source = new FakeSource(GnssSnapshot.of(State.WAITING, null));
        GnssService service = new GnssService(() -> source, true);
        BlockingQueue<GnssSnapshot> published = listen(service);
        service.start();
        try {
            assertEquals(State.WAITING, published.poll(5, TimeUnit.SECONDS).state());
            source.results.add(running(false));
            published.poll(5, TimeUnit.SECONDS);
            assertEquals(null, service.clock().lastFix(), "no valid fix yet: the clock does not follow it");
            source.results.add(running(true));
            published.poll(5, TimeUnit.SECONDS);
            assertEquals(FIX_TIME, service.clock().lastFix());
            GnssService.Sample sample = service.history().getLast();
            assertEquals(2, sample.visible());
            assertEquals(1, sample.received());
            assertEquals(1, sample.used());
            assertEquals(44, sample.topFourSnr());
        } finally {
            service.stop();
        }
        assertTrue(source.closed.get(), "our own measurement session is ended");
    }

    @Test
    void missingDeviceEndsTheService() throws Exception {
        FakeSource source = new FakeSource(GnssSnapshot.of(State.NO_DEVICE, null));
        GnssService service = new GnssService(() -> source, true);
        BlockingQueue<GnssSnapshot> published = listen(service);
        service.start();
        try {
            assertEquals(State.NO_DEVICE, published.poll(5, TimeUnit.SECONDS).state());
            assertEquals(null, published.poll(300, TimeUnit.MILLISECONDS), "no retry without a device");
            assertTrue(source.closed.get());
        } finally {
            service.stop();
        }
    }

    @Test
    void driverErrorIsShownAsError() throws Exception {
        GnssService service = new GnssService(() -> {
            throw new IllegalStateException("driver crashed");
        }, true);
        BlockingQueue<GnssSnapshot> published = listen(service);
        service.start();
        try {
            GnssSnapshot error = published.poll(5, TimeUnit.SECONDS);
            assertEquals(State.ERROR, error.state());
            assertEquals("driver crashed", io.github.dbuedenbender.radiotrail.i18n.I18n.t(error.message()));
        } finally {
            service.stop();
        }
    }
}
