package io.github.dbuedenbender.radiotrail.cellular;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class CellularServiceTest {

    private static final ModemInfo MODEM = new ModemInfo("Maker", "Modem", "1.0", "123", ModemInfo.STATUS_READY,
            true, 0x20, "8949", "Telekom");
    private static final Cell SERVING = new Cell(true, Cell.LTE, "26201", 0x1234501L, 4711, 7, 6300, -95.0, -11.0,
            null, null, null, null);
    private static final Cell NEIGHBOR = new Cell(false, Cell.LTE, null, null, null, 8, 6300, -105.0, null, null, null,
            null, null);
    private static final Cell NO_IDENTITY = new Cell(false, Cell.LTE, null, null, null, null, 6300, -110.0, null, null,
            null, null, null);

    private static final class FakeSource implements CellSource {
        final AtomicInteger resets = new AtomicInteger();

        @Override
        public CellularSnapshot scan() {
            return new CellularSnapshot(Instant.now(), MODEM, null, List.of(SERVING, NEIGHBOR, NO_IDENTITY), true, null);
        }

        @Override
        public void resetBackoff() {
            resets.incrementAndGet();
        }

        @Override
        public void close() {
        }
    }

    @Test
    void cellsAreOnlyRecordedWithACurrentPosition() throws Exception {
        AtomicReference<Fix> position = new AtomicReference<>();
        FakeSource source = new FakeSource();
        CellularService service = new CellularService(() -> source, position::get);
        BlockingQueue<CellularSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            assertEquals(0, service.sightings().size(), "no position: no sightings");
            CellularService.Sample sample = service.history().getLast();
            assertEquals(-95.0, sample.servingSignalDbm());
            assertEquals(-11.0, sample.servingQualityDb());
            assertEquals(3, sample.cellCount());

            position.set(TestFixes.at(50, 8, 5, Instant.now()));
            service.refresh();
            assertNotNull(passes.poll(5, TimeUnit.SECONDS));
            assertTrue(source.resets.get() >= 1, "refresh also resumes a paused cell query");
            List<Sighting> sightings = service.sightings().all();
            assertEquals(List.of(SERVING.key(), NEIGHBOR.key()), sightings.stream().map(Sighting::key).toList(),
                    "a cell without identity cannot be recognized again");
            assertTrue(sightings.get(0).flagged(), "serving cell");
        } finally {
            service.stop();
        }
    }

    @Test
    void errorIsPublishedWithoutHistory() throws Exception {
        CellularService service = new CellularService(() -> {
            throw new IllegalStateException("no modem service");
        }, () -> null);
        BlockingQueue<CellularSnapshot> passes = new LinkedBlockingQueue<>();
        service.addListener(passes::add);
        service.start();
        try {
            CellularSnapshot failed = passes.poll(5, TimeUnit.SECONDS);
            assertNotNull(failed.error());
            assertTrue(service.history().isEmpty());
        } finally {
            service.stop();
        }
    }
}
