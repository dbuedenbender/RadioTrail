package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.BackgroundService;
import io.github.dbuedenbender.radiotrail.service.HistoryBuffer;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.prefs.Preferences;

/**
 * Bluetooth log: the latest entries in memory and, if switched on, all of them in a CSV file per day. If writing
 * fails, e.g. because Excel has the file open, the rows are kept and written with the next ones. Thread-safe.
 */
public final class ContactLog {

    /**
     * @param enabled the log is written to a file
     * @param folder  folder for the files, null if none is possible
     * @param file    file being written, null while there is none
     * @param error   why the file cannot be written at the moment, null if there is no problem
     */
    public record Status(boolean enabled, Path folder, Path file, Text error) {
    }

    static final int MAX_EVENTS = 5_000;
    private static final int MAX_PENDING = 20_000;
    private static final String PREF_ENABLED = "contactLog";
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm", Locale.ROOT);

    /** null = no file possible. */
    private final Path folder;
    private final Preferences preferences;
    private final HistoryBuffer<ContactEvent> events = new HistoryBuffer<>(MAX_EVENTS);
    private final Deque<String> pending = new ArrayDeque<>();
    private boolean enabled;
    private Path file;
    private LocalDate fileDay;
    private Text error;

    /**
     * @param folder      folder for the files, null = keep the log in memory only
     * @param preferences remembers whether the file is written, null = do not remember
     */
    ContactLog(Path folder, Preferences preferences) {
        this.folder = folder;
        this.preferences = preferences;
        this.enabled = folder != null && preferences != null && preferences.getBoolean(PREF_ENABLED, false);
    }

    /** Latest entries, oldest first. */
    List<ContactEvent> events() {
        return events.snapshot();
    }

    synchronized boolean enabled() {
        return enabled;
    }

    /** Switches the file on or off; remembered for the next start. Switching on begins a new file. */
    synchronized void setEnabled(boolean on) {
        if (on == enabled || folder == null) {
            return;
        }
        if (on) {
            file = null;
        }
        enabled = on;
        // when switching off, rows held back by an error still follow as soon as it works again
        flush();
        if (preferences != null) {
            preferences.putBoolean(PREF_ENABLED, on);
        }
    }

    synchronized Status status() {
        return new Status(enabled, folder, file, error);
    }

    /** Regular measured values go to the file only. */
    synchronized void add(List<ContactEvent> added) {
        for (ContactEvent event : added) {
            if (event.type() != ContactEvent.Type.SIGNAL) {
                events.add(event);
            }
            if (enabled) {
                pending.addLast(Csv.line(row(event)));
                if (pending.size() > MAX_PENDING) {
                    pending.removeFirst();
                }
            }
        }
        flush();
    }

    /** Writes what is waiting; call regularly, so that rows held back by an error follow. */
    synchronized void flush() {
        if (pending.isEmpty()) {
            closeIfOff();
            return;
        }
        try {
            LocalDateTime local = LocalDateTime.now();
            if (file == null || !local.toLocalDate().equals(fileDay) || !Files.exists(file)) {
                file = create(local);
                fileDay = local.toLocalDate();
            }
            append(file, String.join("", pending));
            pending.clear();
            error = null;
            closeIfOff();
        } catch (IOException | RuntimeException e) {
            if (error == null) {
                Diagnostics.error("Bluetooth log not written", e);
            }
            error = Text.of("ble.log.error", BackgroundService.describe(e));
        }
    }

    private void closeIfOff() {
        if (!enabled) {
            file = null;
        }
    }

    private Path create(LocalDateTime time) throws IOException {
        Files.createDirectories(folder);
        String base = "bluetooth_" + NAME.format(time);
        Path path = folder.resolve(base + ".csv");
        for (int i = 2; Files.exists(path); i++) {
            path = folder.resolve(base + "_" + i + ".csv");
        }
        Files.createFile(path);
        try {
            Files.writeString(path, Csv.head(I18n.t("csv.ble.log.header")));
        } catch (IOException | RuntimeException e) {
            // otherwise a full disk would leave another empty file with every attempt
            Files.deleteIfExists(path);
            throw e;
        }
        return path;
    }

    /** All rows or none, so that they can be written again after an error. */
    private static void append(Path path, String rows) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            long length = channel.size();
            ByteBuffer bytes = ByteBuffer.wrap(rows.getBytes(StandardCharsets.UTF_8));
            try {
                long position = length;
                while (bytes.hasRemaining()) {
                    position += channel.write(bytes, position);
                }
            } catch (IOException e) {
                channel.truncate(length);
                throw e;
            }
        }
    }

    /** Writes entries to a file chosen by the user. */
    public static void writeCsv(Path target, List<ContactEvent> events) throws IOException {
        Csv.write(target, I18n.t("csv.ble.log.header"), events, ContactLog::row);
    }

    private static String[] row(ContactEvent e) {
        BleDevice d = e.device();
        return new String[] {local(e.time()), e.time().toString(), Csv.text(I18n.t(e.type().label())), e.callsign(),
            Csv.text(e.customName()), Csv.text(d.name()), Csv.text(I18n.t(d.kind())), Csv.text(d.manufacturer()),
            Integer.toString(d.rssi()), Csv.num(d.estimatedDistanceMeters(), 1), d.address(),
            Csv.text(I18n.t(e.identity().label())), Csv.text(e.key()), Csv.num(e.latitude(), 7),
            Csv.num(e.longitude(), 7), Csv.text(I18n.t(e.detail()))};
    }

    private static String local(Instant time) {
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT).withZone(ZoneId.systemDefault())
                .format(time);
    }
}
