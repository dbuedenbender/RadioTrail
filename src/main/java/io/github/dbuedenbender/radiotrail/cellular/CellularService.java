package io.github.dbuedenbender.radiotrail.cellular;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.sightings.SightingLog;

import java.time.Instant;
import java.util.Collection;
import java.util.function.Supplier;

/** Queries modem, network and cells in the background every 5 s; cell history and sighting locations for charts and map. */
public final class CellularService extends BackgroundService<CellularSnapshot, CellularService.Sample> {

    /** History value: signal of the serving cell (NaN if none) and number of reported cells. */
    public record Sample(Instant time, double servingSignalDbm, double servingQualityDb, int cellCount) {
    }

    private static final long INTERVAL_MS = 5_000;
    /** 1 h of history at a 5 s interval. */
    private static final int MAX_HISTORY = 720;

    private final Supplier<CellSource> sources;
    private final Supplier<Fix> position;
    private final SightingLog sightings = new SightingLog();

    /** @param position current position for the sighting locations, null if none */
    public CellularService(Supplier<CellSource> sources, Supplier<Fix> position) {
        super("cellular-scanner", MAX_HISTORY);
        this.sources = sources;
        this.position = position;
    }

    /** Sighting locations per cell; thread-safe. */
    public SightingLog sightings() {
        return sightings;
    }

    /** Restore saved sighting locations (after a restart). */
    public void restoreSightings(Collection<Sighting> restored) {
        sightings.restore(restored);
    }

    /** Query again immediately, even if the cell query is currently paused. */
    public void refresh() {
        wake();
    }

    @Override
    protected void work() throws InterruptedException {
        try (CellSource scanner = sources.get()) {
            while (!Thread.currentThread().isInterrupted()) {
                if (takeWake()) {
                    scanner.resetBackoff();
                }
                publish(scanner.scan());
                pause(INTERVAL_MS);
            }
        }
    }

    @Override
    protected CellularSnapshot failure(String message) {
        return CellularSnapshot.error(Text.of("cell.err.unavailable", message));
    }

    @Override
    protected void published(CellularSnapshot result) {
        if (result.error() != null || result.modem() == null) {
            return;
        }
        Cell serving = result.servingCell();
        addHistory(new Sample(result.time(),
                serving != null && serving.signalDbm() != null ? serving.signalDbm() : Double.NaN,
                serving != null && serving.qualityDb() != null ? serving.qualityDb() : Double.NaN,
                result.cells().size()));
        recordSightings(result);
    }

    private void recordSightings(CellularSnapshot result) {
        Fix fix = position.get();
        if (!SightingLog.usable(fix)) {
            return;
        }
        for (Cell c : result.cells()) {
            String key = c.key();
            if (key != null && c.signalDbm() != null) {
                sightings.record(key, label(c), Text.literal(c.technology()), c.serving(), c.signalDbm(), fix, result.time());
            }
        }
    }

    /** Short label, e.g. "LTE B20 (800) · Telekom (DE) · Cell 12345678". */
    public static Text label(Cell c) {
        Text cell = c.cellId() != null ? Text.of("cell.label.cell", Long.toString(c.cellId()))
                : c.physicalId() != null ? Text.literal("PCI " + c.physicalId()) : null;
        return Text.join(" · ", Text.literal(c.band() != null ? c.technology() + " " + c.band() : c.technology()),
                Text.literal(CellMath.operator(c.providerId())), cell);
    }
}
