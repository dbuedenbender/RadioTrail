package io.github.dbuedenbender.radiotrail.service;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.util.ArrayList;
import java.util.List;

/**
 * Central lifecycle registry for the application services: starts each service once, stops the started ones
 * in reverse order, and isolates failures so one broken service does not prevent the others from running.
 */
public final class ServiceHost {

    private static final class Entry {
        private final String name;
        private final Runnable start;
        private final Runnable stop;
        private boolean started;

        private Entry(String name, Runnable start, Runnable stop) {
            this.name = name;
            this.start = start;
            this.stop = stop;
        }
    }

    private final Object lock = new Object();
    private final List<Entry> entries = new ArrayList<>();

    /** Registers a service; stopping a service that never started is allowed and must be harmless. */
    public ServiceHost register(String name, Runnable start, Runnable stop) {
        synchronized (lock) {
            entries.add(new Entry(name, start, stop));
        }
        return this;
    }

    public ServiceHost register(String name, ManagedService service) {
        return register(name, service::start, service::stop);
    }

    /** Starts one named service if it has not been started yet. */
    public void start(String name) {
        synchronized (lock) {
            for (Entry entry : entries) {
                if (entry.name.equals(name)) {
                    startEntry(entry);
                    return;
                }
            }
        }
        throw new IllegalArgumentException("Unknown service: " + name);
    }

    /** Starts all services that are not running yet, in registration order. */
    public void startAll() {
        synchronized (lock) {
            for (Entry entry : entries) {
                startEntry(entry);
            }
        }
    }

    /** Stops all started services in reverse registration order. */
    public void stopAll() {
        synchronized (lock) {
            for (int i = entries.size() - 1; i >= 0; i--) {
                Entry entry = entries.get(i);
                if (!entry.started) {
                    continue;
                }
                entry.started = false;
                try {
                    entry.stop.run();
                } catch (RuntimeException e) {
                    Diagnostics.error("Stopping service " + entry.name + " failed", e);
                }
            }
        }
    }

    private void startEntry(Entry entry) {
        if (entry.started) {
            return;
        }
        entry.started = true;
        try {
            entry.start.run();
        } catch (RuntimeException e) {
            Diagnostics.error("Starting service " + entry.name + " failed", e);
        }
    }
}
