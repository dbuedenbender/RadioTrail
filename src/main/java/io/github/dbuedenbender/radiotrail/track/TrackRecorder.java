package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.service.ManagedService;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.prefs.Preferences;

/**
 * Writes the running measurement to disk continuously so that a crash does not lose it. Off by default,
 * because measurements otherwise stay in memory until they are exported.
 *
 * <p>Each measurement gets its own CSV file in the format of {@link TrackExport#writeCsv}, created with its first
 * entry. A long measurement continues in a new file so that each can be opened again. Existing files are never
 * overwritten or deleted. Only entries that arrive while recording is on are written; what was measured before can be
 * exported. After a language change the column titles stay as they are, while new rows use the labels of the new
 * language.
 *
 * <p>All methods return without waiting for the disk, except {@link #stop()}, which waits a limited time. If the disk
 * fails, entries wait in memory and are written later, even if recording was switched off in the meantime.
 */
public final class TrackRecorder implements ManagedService, TrackListener {

    /** Waiting entries, 2 h at 1 Hz. When full, new ones are refused: those are still in the history for an export. */
    static final int MAX_WAITING = GeoPositionService.MAX_HISTORY;
    static final String PREF_ENABLED = "recording";
    /** Below {@link TrackImport#MAX_POINTS}, otherwise the app could not open its own file. */
    static final int MAX_ROWS = 200_000;
    static final Duration MAX_DURATION = Duration.ofHours(24);
    private static final int MAX_BATCH = 500;
    private static final long RETRY_MS = 5_000;
    private static final long STOP_TIMEOUT_MS = 3_000;
    private static final int NONE = -1;

    /** @param recording number of the recording; a different number means a different file */
    private record Entry(int recording, LocalDateTime arrivedAt, Supplier<String[]> row) {
    }

    private final Path folder;
    private final RecordingFile target;
    private final Preferences preferences;
    private final Clock clock;
    private final long retryMillis;
    private final int maxRows;
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /** Guards the fields below; never held during disk access. */
    private final Object lock = new Object();
    private final ArrayDeque<Entry> waiting = new ArrayDeque<>();
    private boolean enabled;
    private int recording;
    /** Accepted entries of {@link #recording} and arrival of the first one, null without entries. */
    private int accepted;
    private Instant firstArrival;
    /** False after {@link #stop()}; entries before the first start are accepted and wait. */
    private boolean accepting = true;
    private boolean running;
    private Thread worker;
    private Path file;
    private Text failure;
    /** Entries refused in the current outage. */
    private int refused;
    /** Entries missing after outages that are over. */
    private int missing;
    /** Recording with the gap; if a reset falls into an outage, its missing entries all count for the later one. */
    private int gapRecording = NONE;
    /** The last entry was refused, so the next one follows a gap. */
    private boolean afterGap;

    /** Writer thread only: entries of one recording that are being written, kept until that succeeds. */
    private final List<Entry> batch = new ArrayList<>();
    /** Writer thread only: recording that the open file belongs to. */
    private int openRecording = NONE;

    public TrackRecorder(Path folder) {
        this(new RecordingFile(folder), Preferences.userNodeForPackage(TrackRecorder.class),
                Clock.systemDefaultZone(), RETRY_MS, MAX_ROWS);
    }

    /**
     * Recorder that is switched on for this run only: neither that nor a later {@link #setEnabled} is saved. For the
     * restart with admin rights, which may run under another account.
     */
    public static TrackRecorder forThisRun(Path folder) {
        return new TrackRecorder(new RecordingFile(folder), null, Clock.systemDefaultZone(), RETRY_MS, MAX_ROWS);
    }

    /** @param preferences for the choice of the user; null to start switched on and save nothing */
    TrackRecorder(RecordingFile target, Preferences preferences, Clock clock, long retryMillis, int maxRows) {
        this.folder = target.folder();
        this.target = target;
        this.preferences = preferences;
        this.clock = clock;
        this.retryMillis = retryMillis;
        this.maxRows = maxRows;
        this.enabled = preferences == null || preferences.getBoolean(PREF_ENABLED, false);
    }

    /** Folder of the recordings; may not exist yet. */
    public Path folder() {
        return folder;
    }

    public boolean enabled() {
        synchronized (lock) {
            return enabled;
        }
    }

    /** Switches recording on or off; the choice is remembered for the next start, except with {@link #forThisRun}. */
    public void setEnabled(boolean enabled) {
        synchronized (lock) {
            if (this.enabled == enabled) {
                return;
            }
            this.enabled = enabled;
            nextRecording();
        }
        try {
            if (preferences != null) {
                preferences.putBoolean(PREF_ENABLED, enabled);
            }
        } catch (RuntimeException e) {
            Diagnostics.error("Recording setting not saved", e);
        }
        changed();
    }

    /** File being written, null while there is none. */
    public Path file() {
        synchronized (lock) {
            return file;
        }
    }

    /**
     * Why nothing is being written although recording is on, null if there is no problem. Stays after switching off
     * as long as entries are still waiting for the disk. For what an outage left behind see {@link #gap()}.
     */
    public Text error() {
        synchronized (lock) {
            if (refused == 0) {
                return failure;
            }
            return Text.join("\n", failure, Text.of("recorder.refused", refused));
        }
    }

    /**
     * How many entries are missing because of an outage that is over, null if none. Says nothing about the current
     * state: recording may be running again. Stays until the next file starts.
     */
    public Text gap() {
        synchronized (lock) {
            return missing == 0 ? null : Text.of("recorder.missing", missing);
        }
    }

    /** Called after every change of enabled, file, error or gap, in any thread. */
    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    @Override
    public void start() {
        synchronized (lock) {
            accepting = true;
            running = true;
            if (worker == null) {
                worker = new Thread(this::run, "track-recorder");
                worker.setDaemon(true);
                worker.start();
            }
        }
    }

    /** Writes what is waiting and closes the file; gives up after a few seconds if the disk does not respond. */
    @Override
    public void stop() {
        synchronized (lock) {
            accepting = false;
            running = false;
            lock.notifyAll();
            long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_TIMEOUT_MS);
            try {
                for (long left = end - System.nanoTime(); worker != null && left > 0; left = end - System.nanoTime()) {
                    TimeUnit.NANOSECONDS.timedWait(lock, left);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void sample(Sample sample) {
        add(() -> TrackExport.csvRow(sample));
    }

    @Override
    public void waypoint(Waypoint waypoint) {
        add(() -> TrackExport.csvRow(waypoint));
    }

    @Override
    public void reset() {
        synchronized (lock) {
            nextRecording();
        }
    }

    /** With {@link #lock} held. */
    private void nextRecording() {
        recording++;
        accepted = 0;
        firstArrival = null;
        afterGap = false;
        lock.notifyAll();
    }

    /** With {@link #lock} held: continues in a new file before the current one gets too large to be opened. */
    private void limitFile(Instant now) {
        if (accepted < maxRows && (firstArrival == null || now.isBefore(firstArrival.plus(MAX_DURATION)))) {
            return;
        }
        boolean gapContinues = afterGap;
        nextRecording();
        if (gapContinues) {
            // The gap lies between the two files; otherwise its hint would disappear as soon as the disk is back
            gapRecording = recording;
        }
    }

    private void add(Supplier<String[]> row) {
        synchronized (lock) {
            if (!enabled || !accepting) {
                return;
            }
            if (waiting.size() < MAX_WAITING) {
                Instant now = clock.instant();
                limitFile(now);
                if (firstArrival == null) {
                    firstArrival = now;
                }
                accepted++;
                afterGap = false;
                waiting.add(new Entry(recording, LocalDateTime.ofInstant(now, clock.getZone()), row));
                lock.notifyAll();
                return;
            }
            refused++;
            gapRecording = recording;
            afterGap = true;
        }
        changed();
    }

    private void run() {
        try {
            boolean failed = false;
            while (awaitWork(failed)) {
                failed = false;
                if (batch.isEmpty()) {
                    target.close();
                    openRecording = NONE;
                    publish(null);
                } else {
                    failed = !writeBatch();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            synchronized (lock) {
                worker = null;
                lock.notifyAll();
            }
        }
    }

    /**
     * Waits until there is something to do: write {@link #batch} or, if that is empty, close the file.
     *
     * @param failed the last write failed; it is repeated after a pause, or once immediately when stopping
     * @return false if the thread ends
     */
    private boolean awaitWork(boolean failed) throws InterruptedException {
        synchronized (lock) {
            if (failed && running) {
                long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(retryMillis);
                for (long left = end - System.nanoTime(); running && left > 0; left = end - System.nanoTime()) {
                    TimeUnit.NANOSECONDS.timedWait(lock, left);
                }
                return true;
            }
            while (!failed) {
                if (!batch.isEmpty()) {
                    // left over from before a stop()
                    return true;
                }
                int next = waiting.isEmpty() ? recording : waiting.element().recording();
                if (openRecording != NONE && openRecording != next) {
                    return true;
                }
                if (!waiting.isEmpty()) {
                    while (!waiting.isEmpty() && waiting.element().recording() == next && batch.size() < MAX_BATCH) {
                        batch.add(waiting.remove());
                    }
                    return true;
                }
                if (!running) {
                    if (openRecording != NONE) {
                        return true;
                    }
                    break;
                }
                lock.wait();
            }
            // Together with the check above in one lock, so that a start() at this moment is not lost
            worker = null;
            lock.notifyAll();
            return false;
        }
    }

    private boolean writeBatch() {
        try {
            String rows = rows(batch);
            if (!rows.isEmpty()) {
                target.append(rows, batch.get(0).arrivedAt());
                openRecording = batch.get(0).recording();
            }
            batch.clear();
            publish(null);
            return true;
        } catch (IOException | RuntimeException | Error e) {
            // Errors too: otherwise the thread ends silently and recording only appears to be on
            Text reason = Text.of("recorder.error", reason(e));
            if (!reason.equals(currentFailure())) {
                Diagnostics.error("Recording failed", e);
            }
            publish(reason);
            return false;
        }
    }

    private static String rows(List<Entry> entries) {
        StringBuilder rows = new StringBuilder();
        for (Entry entry : entries) {
            try {
                rows.append(Csv.line(entry.row().get()));
            } catch (RuntimeException e) {
                // Repeating would not help and would block everything behind it
                Diagnostics.error("Entry not recorded", e);
            }
        }
        return rows.toString();
    }

    /** The message of a {@link FileSystemException} without a reason is only the path, e.g. for a denied access. */
    private Text reason(Throwable e) {
        return e instanceof FileSystemException f && f.getReason() == null
                ? Text.of("recorder.noAccess", folder.toString()) : Text.literal(BackgroundService.describe(e));
    }

    private Text currentFailure() {
        synchronized (lock) {
            return failure;
        }
    }

    /** Takes over the result of the writer thread; without a failure the outage is over and its gap final. */
    private void publish(Text newFailure) {
        Path newFile = target.path();
        int lost = 0;
        synchronized (lock) {
            boolean gapDone = missing > 0 && openRecording > gapRecording;
            if (gapDone) {
                missing = 0;
            }
            if (newFailure == null) {
                lost = refused;
                missing += lost;
                refused = 0;
            }
            if (lost == 0 && !gapDone && Objects.equals(file, newFile) && Objects.equals(failure, newFailure)) {
                return;
            }
            file = newFile;
            failure = newFailure;
        }
        if (lost > 0) {
            Diagnostics.log("Recording resumed, " + lost + " entries missing");
        }
        changed();
    }

    private void changed() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                Diagnostics.error("Recording listener failed", e);
            }
        }
    }
}
