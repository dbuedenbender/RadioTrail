package io.github.dbuedenbender.radiotrail.events;

import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.service.HistoryBuffer;
import io.github.dbuedenbender.radiotrail.service.ManagedService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

/**
 * Watches position and Wi-Fi connection and reports {@link Event}s according to the {@link EventSettings}.
 *
 * <p>A lost position is reported late if the source merely stops delivering: the position service keeps the last fix
 * current for up to 60 s, and {@link EventRules#HOLD} is added to that. A source that reports the loss itself is
 * noticed after {@code HOLD} alone.
 */
public final class EventMonitor implements ManagedService {

    static final int MAX_EVENTS = 200;
    private static final long INTERVAL_MS = 1000;

    private final Supplier<Fix> currentFix;
    private final Supplier<WifiSnapshot> wifi;
    private final Preferences preferences;
    private final long intervalMillis;
    private final HistoryBuffer<Event> events = new HistoryBuffer<>(MAX_EVENTS);
    private final List<Consumer<Event>> listeners = new CopyOnWriteArrayList<>();
    /** Guards {@link #rules} and changes of {@link #settings}. */
    private final Object lock = new Object();
    private final EventRules rules = new EventRules();
    private volatile EventSettings settings;
    /** Monitor thread only; the same failure is logged once, not every second. */
    private String loggedFailure;
    private Thread worker;

    /**
     * @param currentFix current position, null while there is none or it is outdated
     * @param wifi       latest Wi-Fi scan, null before the first one
     */
    public EventMonitor(Supplier<Fix> currentFix, Supplier<WifiSnapshot> wifi) {
        this(currentFix, wifi, Preferences.userNodeForPackage(EventMonitor.class), INTERVAL_MS);
    }

    /** For tests: with their own settings storage. */
    EventMonitor(Supplier<Fix> currentFix, Supplier<WifiSnapshot> wifi, Preferences preferences, long intervalMillis) {
        this.currentFix = currentFix;
        this.wifi = wifi;
        this.preferences = preferences;
        this.intervalMillis = intervalMillis;
        this.settings = EventSettings.load(preferences);
    }

    public EventSettings settings() {
        return settings;
    }

    /** The settings are remembered for the next start. An accuracy limit outside the allowed range is adjusted. */
    public void setSettings(EventSettings settings) {
        EventSettings valid = settings.validated();
        synchronized (lock) {
            this.settings = valid;
            rules.resetDisabled(valid);
            valid.save(preferences);
        }
    }

    /** Latest events, oldest first; bounded. */
    public List<Event> events() {
        return events.snapshot();
    }

    /** Called for every new event in the monitor thread. */
    public void addListener(Consumer<Event> listener) {
        listeners.add(listener);
    }

    @Override
    public synchronized void start() {
        if (worker != null) {
            return;
        }
        synchronized (lock) {
            rules.reset();
        }
        worker = new Thread(this::run, "event-monitor");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public synchronized void stop() {
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private void run() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    check(Instant.now(), System.nanoTime());
                    loggedFailure = null;
                } catch (RuntimeException e) {
                    logOnce(e);
                }
                Thread.sleep(intervalMillis);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void logOnce(RuntimeException e) {
        String description = BackgroundService.describe(e);
        if (!description.equals(loggedFailure)) {
            loggedFailure = description;
            Diagnostics.error("Event monitoring failed", e);
        }
    }

    /** One pass: reads the sources, stores new events and notifies the listeners. */
    void check(Instant time, long nowNanos) {
        Fix fix = currentFix.get();
        WifiSnapshot snapshot = wifi.get();
        List<Event> found;
        synchronized (lock) {
            found = rules.check(settings, fix, snapshot, time, nowNanos);
        }
        for (Event event : found) {
            events.add(event);
            notifyListeners(event);
        }
    }

    private void notifyListeners(Event event) {
        for (Consumer<Event> listener : listeners) {
            try {
                listener.accept(event);
            } catch (RuntimeException e) {
                Diagnostics.error("Event listener failed", e);
            }
        }
    }
}
