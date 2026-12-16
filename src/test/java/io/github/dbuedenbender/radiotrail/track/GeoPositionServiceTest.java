package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.LocationProvider;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.location.TestFixes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GeoPositionServiceTest {

    private static final Instant T1 = Instant.parse("2026-10-28T08:00:00Z");
    private static final Instant T2 = T1.plusSeconds(1);

    /** Sightings must not be stored at the last known place once the position is lost. */
    @Test
    void lostPositionIsKeptForDisplayButNotCurrent() throws Exception {
        Fix fix = TestFixes.at(50, 8, 5, T1);
        BlockingQueue<Optional<Fix>> reads = new LinkedBlockingQueue<>();
        BlockingQueue<Optional<Fix>> current = new LinkedBlockingQueue<>();
        GeoPositionService service = new GeoPositionService(() -> new FakeProvider(reads), 1, 1);
        service.addListener(() -> current.add(Optional.ofNullable(service.currentFix())));
        service.start();
        try {
            assertEquals(Optional.empty(), current.poll(5, TimeUnit.SECONDS), "waiting");
            reads.add(Optional.of(fix));
            assertEquals(Optional.of(fix), current.poll(5, TimeUnit.SECONDS));
            reads.add(Optional.empty());
            assertEquals(Optional.empty(), current.poll(5, TimeUnit.SECONDS), "position lost");
            assertSame(fix, service.fix());
        } finally {
            service.stop();
        }
    }

    @Test
    void positionWithoutNewFixExpires() {
        Fix fix = TestFixes.at(50, 8, 5, T1);
        GeoPositionService.Fresh fresh = new GeoPositionService.Fresh(fix, 1_000);
        long limit = 1_000 + GeoPositionService.CURRENT_FOR.toNanos();
        assertSame(fix, GeoPositionService.current(fresh, limit));
        assertNull(GeoPositionService.current(fresh, limit + 1));
        assertNull(GeoPositionService.current(null, 0));
    }

    private record FakeProvider(BlockingQueue<Optional<Fix>> reads) implements LocationProvider {
        @Override
        public Fix read() throws InterruptedException {
            return reads.take().orElse(null);
        }

        @Override
        public Text statusText() {
            return Text.literal("lost");
        }

        @Override
        public boolean hasError() {
            return false;
        }

        @Override
        public String name() {
            return "fake";
        }

        @Override
        public void close() {
        }
    }

    @Test
    void firstFixIsNew() {
        assertTrue(GeoPositionService.isNewFix(null, TestFixes.at(50, 8, 5, T1)));
    }

    @Test
    void sameObjectIsNotNew() {
        Fix fix = TestFixes.at(50, 8, 5, T1);
        assertFalse(GeoPositionService.isNewFix(fix, fix));
    }

    @Test
    void sameTimestampIsNotNew() {
        assertFalse(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, T1)));
    }

    @Test
    void newTimestampIsNew() {
        assertTrue(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, T2)));
    }

    @Test
    void missingTimestampCountsAsNew() {
        assertTrue(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, null)));
    }
}
