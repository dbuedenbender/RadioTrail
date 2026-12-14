package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot.State;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.time.GnssClock;

import java.time.Instant;
import java.util.function.Supplier;

/**
 * Reads satellite data from a {@link SatelliteSource}. With the Windows driver this only works with admin rights;
 * without them the service reports {@link State#NOT_ELEVATED} and does not open the source.
 */
public final class GnssService extends BackgroundService<GnssSnapshot, GnssService.Sample> {

    /** History value: visible, received and used satellites plus the mean SNR of the best four. */
    public record Sample(Instant time, int visible, int received, int used, double topFourSnr) {
    }

    private static final int READ_TIMEOUT_MS = 3_000;
    private static final long RETRY_MS = 30_000;
    private static final long WAITING_AFTER_NS = 10_000_000_000L;
    /** 1 h of history at about one value per second. */
    private static final int MAX_HISTORY = 3_600;

    private final Supplier<SatelliteSource> sources;
    private final boolean elevated;
    private final SatelliteTracker tracker = new SatelliteTracker();
    private final GnssClock clock = new GnssClock();

    /** @param elevated the app runs with admin rights (otherwise the source is not opened at all) */
    public GnssService(Supplier<SatelliteSource> sources, boolean elevated) {
        super("gnss-driver", MAX_HISTORY);
        this.sources = sources;
        this.elevated = elevated;
    }

    public boolean isElevated() {
        return elevated;
    }

    /** Clock that follows the timestamps of valid fixes; thread-safe. */
    public GnssClock clock() {
        return clock;
    }

    /** History per satellite and obstruction profile; thread-safe. */
    public SatelliteTracker tracker() {
        return tracker;
    }

    @Override
    public synchronized void start() {
        if (!elevated) {
            publish(GnssSnapshot.of(State.NOT_ELEVATED, null));
            return;
        }
        super.start();
    }

    /** Waits until our own measurement session is deregistered; otherwise the GNSS module would keep running. */
    @Override
    protected long stopTimeoutMillis() {
        return READ_TIMEOUT_MS + 2_000;
    }

    @Override
    protected void work() throws InterruptedException {
        while (!Thread.currentThread().isInterrupted()) {
            try (SatelliteSource source = sources.get()) {
                GnssSnapshot start = source.start();
                publish(start);
                switch (start.state()) {
                    case NO_DEVICE, ACCESS_DENIED -> {
                        return;
                    }
                    case WAITING -> read(source);
                    default -> {
                    }
                }
            } catch (RuntimeException | LinkageError e) {
                publish(failure(String.valueOf(e.getMessage())));
            }
            Thread.sleep(RETRY_MS);
        }
    }

    private void read(SatelliteSource source) throws InterruptedException {
        long lastData = System.nanoTime();
        while (!Thread.currentThread().isInterrupted()) {
            GnssSnapshot s = source.next(READ_TIMEOUT_MS);
            if (s != null) {
                lastData = System.nanoTime();
                publish(s);
            } else if (System.nanoTime() - lastData > WAITING_AFTER_NS) {
                publish(GnssSnapshot.of(State.WAITING, null));
            }
        }
    }

    @Override
    protected GnssSnapshot failure(String message) {
        return GnssSnapshot.of(State.ERROR, Text.literal(message));
    }

    @Override
    protected void published(GnssSnapshot s) {
        if (s.state() == State.RUNNING) {
            tracker.add(s.time(), s.satellites());
            if (s.fixValid() && s.details().time() != null) {
                clock.update(s.details().time(), System.nanoTime());
            }
            addHistory(new Sample(s.time(), s.satellites().size(), (int) s.receivedCount(), (int) s.usedCount(),
                    s.topFourSnr()));
        }
    }
}
