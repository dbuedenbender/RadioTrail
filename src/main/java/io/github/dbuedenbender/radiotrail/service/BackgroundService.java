package io.github.dbuedenbender.radiotrail.service;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Skeleton for the radio services: a background thread polls and reports every result to listeners,
 * plus a history with a maximum length. No JavaFX: the listeners run in the service thread; the UI handles the
 * switch to the FX thread. Subclasses only implement the polling ({@link #work}).
 *
 * @param <S> result of one pass (snapshot)
 * @param <H> history value
 */
public abstract class BackgroundService<S, H> {

    private static final long RETRY_MS = 10_000;

    private final String threadName;
    private final int maxHistory;
    private final List<Consumer<S>> listeners = new CopyOnWriteArrayList<>();
    private final Deque<H> history = new ArrayDeque<>();
    /** Guards wakeRequested and lets {@link #pause} sleep until {@link #wake} or the timeout. */
    private final Object wakeLock = new Object();
    private volatile S latest;
    private boolean wakeRequested;
    /** The same failure is logged once, not on every retry; null after a result. */
    private volatile String loggedFailure;
    private Thread worker;

    protected BackgroundService(String threadName, int maxHistory) {
        this.threadName = threadName;
        this.maxHistory = maxHistory;
    }

    /** Called after every result, in the service thread. */
    public void addListener(Consumer<S> listener) {
        listeners.add(listener);
    }

    public void removeListener(Consumer<S> listener) {
        listeners.remove(listener);
    }

    /** Latest result, null before the first one; thread-safe. */
    public S latest() {
        return latest;
    }

    /** Copy of the history, oldest first; thread-safe. */
    public List<H> history() {
        synchronized (history) {
            return new ArrayList<>(history);
        }
    }

    public synchronized void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runSafely, threadName);
        worker.setDaemon(true);
        worker.start();
        Diagnostics.log("Service " + threadName + " started");
    }

    /** Stops the thread; waits at most {@link #stopTimeoutMillis()} for it to end. */
    public synchronized void stop() {
        if (worker != null) {
            worker.interrupt();
            long timeout = stopTimeoutMillis();
            if (timeout > 0) {
                try {
                    worker.join(timeout);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            worker = null;
            Diagnostics.log("Service " + threadName + " stopped");
        }
    }

    /** How long {@link #stop()} waits for cleanup; 0 = do not wait. */
    protected long stopTimeoutMillis() {
        return 0;
    }

    /** The polling loop; runs until the thread is interrupted. */
    protected abstract void work() throws InterruptedException;

    /** Result published on an unexpected error; null = publish nothing. */
    protected abstract S failure(String message);

    /** Called before the listeners, in the service thread, e.g. for history and sightings. */
    protected void published(S result) {
    }

    /** Delay after an unexpected error before {@link #work()} is restarted. */
    protected long retryMillis() {
        return RETRY_MS;
    }

    /** An unexpected error is reported and {@link #work()} restarted afterwards; if work() returns normally, the service ends. */
    private void runSafely() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    work();
                    Diagnostics.log("Service " + threadName + " ended");
                    return;
                } catch (RuntimeException | Error e) {
                    // Errors too (StackOverflowError, OutOfMemoryError from native or parsing code): otherwise the
                    // thread would end silently and the UI would keep showing the last result as if it were live
                    reportFailure(e);
                }
                // a stale "Scan now" would end the delay immediately
                takeWake();
                pause(retryMillis());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Writes a failure to the diagnostics log; called once per distinct failure, not on every retry. */
    protected void logFailure(String message, Throwable e) {
        Diagnostics.error(message, e);
    }

    private void reportFailure(Throwable e) {
        String description = describe(e);
        if (!description.equals(loggedFailure)) {
            logFailure("Service " + threadName + " failed", e);
        }
        try {
            S failed = failure(description);
            if (failed != null) {
                publish(failed);
            }
        } catch (RuntimeException | Error ignored) {
            // a listener throws on the failure result as well; the service keeps trying anyway
        } finally {
            loggedFailure = description;
        }
    }

    /** Message for the UI; errors such as StackOverflowError often have no message of their own. */
    public static String describe(Throwable e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    /** Provides a result and notifies the listeners. */
    protected final void publish(S result) {
        latest = result;
        loggedFailure = null;
        published(result);
        for (Consumer<S> listener : listeners) {
            try {
                listener.accept(result);
            } catch (RuntimeException e) {
                // One faulty listener must not stop the polling loop or the other listeners
                Diagnostics.error("Listener of service " + threadName + " failed", e);
            }
        }
    }

    /** Appends a history value. */
    protected final void addHistory(H value) {
        synchronized (history) {
            history.addLast(value);
            while (history.size() > maxHistory) {
                history.removeFirst();
            }
        }
    }

    /** Wakes the loop early, e.g. for "Scan now". */
    protected final void wake() {
        synchronized (wakeLock) {
            wakeRequested = true;
            wakeLock.notifyAll();
        }
    }

    /** @return true if {@link #wake()} was requested since the last call */
    protected final boolean takeWake() {
        synchronized (wakeLock) {
            boolean requested = wakeRequested;
            wakeRequested = false;
            return requested;
        }
    }

    /** Waits up to {@code millis}; returns earlier if {@link #wake()} is requested. */
    protected final void pause(long millis) throws InterruptedException {
        if (millis <= 0) {
            return;
        }
        long deadline = System.nanoTime() + millis * 1_000_000L;
        synchronized (wakeLock) {
            while (!wakeRequested) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return;
                }
                long millisPart = remaining / 1_000_000L;
                int nanosPart = (int) (remaining % 1_000_000L);
                wakeLock.wait(millisPart, nanosPart);
            }
        }
    }
}
