package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.service.HistoryBuffer;
import io.github.dbuedenbender.radiotrail.service.ManagedService;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.LocationProvider;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Polls the location in a dedicated thread (COM is thread-bound), maintains the track and samples, and reports every
 * change to the listeners. No JavaFX: the listeners run in the service thread; all getters are thread-safe.
 */
public final class GeoPositionService implements ManagedService {

    /** Maximum number of stored samples (2 h at 1 Hz). */
    static final int MAX_HISTORY = 7200;
    static final int MAX_WAYPOINTS = 1000;
    private static final long RETRY_MS = 10_000;
    /** Without a new fix for this long, the position no longer counts as current. */
    static final Duration CURRENT_FOR = Duration.ofSeconds(60);

    /** A fix and the {@link System#nanoTime()} at which it arrived. */
    record Fresh(Fix fix, long arrivedNanos) {
    }

    private final Supplier<LocationProvider> providers;
    private final long intervalMillis;
    private final long retryMillis;
    /** Service thread only; survives reopening the source. */
    private Fix previousFix;
    /** Service thread only; the same failure is logged once, not on every retry. */
    private String loggedFailure;
    private final TrackCalculator trackCalculator = new TrackCalculator();
    private final HistoryBuffer<Sample> history = new HistoryBuffer<>(MAX_HISTORY);
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final List<TrackListener> trackListeners = new CopyOnWriteArrayList<>();
    private final HistoryBuffer<Waypoint> waypoints = new HistoryBuffer<>(MAX_WAYPOINTS);
    private volatile Fix fix;
    /** Last fix that was new, for {@link #currentFix()}; null as soon as a read fails. */
    private volatile Fresh fresh;
    private volatile Motion motion;
    private volatile Text status = Text.of("svc.notStarted");
    private volatile boolean error;
    private volatile String provider;
    private volatile Duration timeToFirstFix;
    private volatile Duration timeToFirstSatelliteFix;
    /** Supplies the Wi-Fi values for each sample; without a source they stay empty. */
    private volatile Supplier<RadioContext> radioContext = () -> RadioContext.NONE;
    private volatile Instant startedAt;
    private Thread worker;

    /**
     * @param providers      opens the location source (in the service thread)
     * @param intervalMillis interval between polls
     */
    public GeoPositionService(Supplier<LocationProvider> providers, long intervalMillis) {
        this(providers, intervalMillis, RETRY_MS);
    }

    GeoPositionService(Supplier<LocationProvider> providers, long intervalMillis, long retryMillis) {
        this.providers = providers;
        this.intervalMillis = intervalMillis;
        this.retryMillis = retryMillis;
    }

    /** For tests: without a location source. */
    GeoPositionService() {
        this(() -> {
            throw new IllegalStateException("no location source");
        }, 1000);
    }

    /** Called after every change, in the service thread or the caller's thread. */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    /** Receives new samples, waypoints and resets, but not restored data. */
    public void addTrackListener(TrackListener listener) {
        trackListeners.add(listener);
    }

    /** Marks the place of the fix, usually {@link #currentFix()} at the given time. */
    public void addWaypoint(Fix here, Instant time, String note) {
        Waypoint waypoint = new Waypoint(time, here.latitude(), here.longitude(), here.errorRadiusMeters(), note);
        waypoints.add(waypoint);
        notifyTrack(listener -> listener.waypoint(waypoint));
        changed();
    }

    /** Waypoints since start or the last reset, oldest first. */
    public List<Waypoint> waypoints() {
        return waypoints.snapshot();
    }

    private void notifyTrack(Consumer<TrackListener> call) {
        for (TrackListener listener : trackListeners) {
            try {
                call.accept(listener);
            } catch (RuntimeException e) {
                Diagnostics.error("Track listener failed", e);
            }
        }
    }

    /** Source of the Wi-Fi values written into each sample. */
    public void setRadioContext(Supplier<RadioContext> source) {
        radioContext = source;
    }

    /** Latest position, null while none is available. */
    public Fix fix() {
        return fix;
    }

    /**
     * Position for data tied to the current place (sightings). Unlike {@link #fix()}, which keeps the last known
     * position for display, this is null once the source fails or stops delivering new fixes.
     */
    public Fix currentFix() {
        return current(fresh, System.nanoTime());
    }

    static Fix current(Fresh fresh, long nowNanos) {
        return fresh == null || nowNanos - fresh.arrivedNanos() > CURRENT_FOR.toNanos() ? null : fresh.fix();
    }

    public Motion motion() {
        return motion;
    }

    /** Plain-text status of the location. */
    public Text status() {
        return status;
    }

    /** true if the status reports a problem (e.g. access denied). */
    public boolean error() {
        return error;
    }

    /** Name of the location API in use, null while none is open. */
    public String provider() {
        return provider;
    }

    public Instant startedAt() {
        return startedAt;
    }

    /** Time from start to the first position (any source), null while there is none. */
    public Duration timeToFirstFix() {
        return timeToFirstFix;
    }

    /** Time-to-First-Fix: time from start to the first satellite position, null while there is none. */
    public Duration timeToFirstSatelliteFix() {
        return timeToFirstSatelliteFix;
    }

    /** Samples since start or the last reset, oldest first. */
    public List<Sample> history() {
        return history.snapshot();
    }

    /**
     * Restores saved samples (after the restart with admin rights). The track is recalculated from the
     * fixes. Call before the service is started.
     */
    public void restore(List<Sample> samples, List<Waypoint> savedWaypoints) {
        savedWaypoints.forEach(waypoints::add);
        Motion restored = null;
        if (!samples.isEmpty()) {
            // The poller works with System.nanoTime(); shift the saved times onto the same time base
            // so that the last sample is "now"
            long now = System.nanoTime();
            Instant last = samples.get(samples.size() - 1).receivedAt();
            for (Sample s : samples) {
                restored = trackCalculator.update(s.fix(), now - Duration.between(s.receivedAt(), last).toNanos());
                addSample(s);
            }
        }
        if (restored != null) {
            motion = restored;
            fix = samples.get(samples.size() - 1).fix();
        }
        changed();
    }

    /** Resets distance, track, samples and waypoints. */
    public void resetTrack() {
        motion = trackCalculator.reset();
        history.clear();
        waypoints.clear();
        notifyTrack(TrackListener::reset);
        changed();
    }

    public synchronized void start() {
        if (worker != null) {
            return;
        }
        markStarted(Instant.now());
        worker = new Thread(this::run, "gps-poller");
        worker.setDaemon(true);
        worker.start();
    }

    public synchronized void stop() {
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    /** After an unexpected error the source is reopened after {@code retryMillis}. */
    private void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    poll();
                } catch (RuntimeException | Error e) {
                    // Errors too: otherwise the thread ends silently and the last position looks current
                    reportError(e);
                }
                Thread.sleep(retryMillis);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void poll() throws InterruptedException {
        try (LocationProvider location = providers.get()) {
            provider = location.name();
            Diagnostics.log("Positioning via " + provider);
            setStatus(Text.of("svc.waiting", location.name()), false);
            while (!Thread.currentThread().isInterrupted()) {
                Fix current = location.read();
                if (current != null) {
                    Motion currentMotion = track(current);
                    boolean isNew = isNewFix(previousFix, current);
                    previousFix = current;
                    fix = current;
                    motion = currentMotion;
                    if (isNew) {
                        fresh = new Fresh(current, System.nanoTime());
                        record(createSample(current, currentMotion, radioContext.get()));
                    }
                    setStatus(Text.of("svc.ok", location.name()), false);
                } else {
                    fresh = null;
                    setStatus(Text.of("svc.withProvider", location.statusText(), location.name()), location.hasError());
                }
                Thread.sleep(intervalMillis);
            }
        }
    }

    private void reportError(Throwable e) {
        fresh = null;
        String description = BackgroundService.describe(e);
        if (!description.equals(loggedFailure)) {
            loggedFailure = description;
            Diagnostics.error("Positioning failed", e);
        }
        try {
            setStatus(Text.of("svc.error", description), true);
        } catch (RuntimeException | Error ignored) {
            // a listener throws on the error status as well; the service keeps trying anyway
        }
    }

    /** Continues the track with a fix taken now. */
    Motion track(Fix current) {
        return trackCalculator.update(current, System.nanoTime());
    }

    void markStarted(Instant start) {
        startedAt = start;
    }

    /** Adds a sample to the history and determines the time to the first fix. */
    void record(Sample sample) {
        addSample(sample);
        notifyTrack(listener -> listener.sample(sample));
        if (startedAt != null) {
            Duration sinceStart = Duration.between(startedAt, sample.receivedAt());
            if (timeToFirstFix == null) {
                timeToFirstFix = sinceStart;
            }
            if (timeToFirstSatelliteFix == null && sample.fix().positionSource() == PositionSource.SATELLITE) {
                timeToFirstSatelliteFix = sinceStart;
            }
        }
    }

    private void addSample(Sample sample) {
        history.add(sample);
    }

    static Sample createSample(Fix current, Motion motion, RadioContext radio) {
        return new Sample(Instant.now(), current, motion.distanceMeters(), speedKmh(current, motion),
                radio.wifiAccessPoints(), radio.wifiRssi());
    }

    /** The poller delivers the same fix repeatedly; it only counts as new if its timestamp differs. */
    static boolean isNewFix(Fix previous, Fix current) {
        if (previous == null) {
            return true;
        }
        if (previous == current) {
            return false;
        }
        return current.timestamp() == null || !current.timestamp().equals(previous.timestamp());
    }

    private static double speedKmh(Fix fix, Motion motion) {
        return !Double.isNaN(fix.speedMps()) ? fix.speedMps() * 3.6 : motion.speedKmh();
    }

    private void setStatus(Text text, boolean isError) {
        status = text;
        error = isError;
        if (!isError) {
            loggedFailure = null;
        }
        changed();
    }

    private void changed() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                // One faulty listener must not stop positioning or the other listeners
                Diagnostics.error("Position listener failed", e);
            }
        }
    }
}
