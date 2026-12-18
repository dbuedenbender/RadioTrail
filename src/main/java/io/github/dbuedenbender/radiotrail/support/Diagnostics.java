package io.github.dbuedenbender.radiotrail.support;

import io.github.dbuedenbender.radiotrail.Version;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Local diagnostic log and support report. Only lifecycle and error messages are written; measurement data never is.
 * Nothing is sent anywhere: the user decides whether to copy the report into an issue.
 */
public final class Diagnostics {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    static final long MAX_LOG_BYTES = 2L * 1024 * 1024;
    private static final int REPORT_LINES = 200;
    private static final Object LOCK = new Object();
    private static final Path LOG_DIR = logDirectory();
    private static final Path LOG_FILE = LOG_DIR.resolve("radiotrail.log");
    private static volatile boolean started;

    private Diagnostics() {
    }

    /** Creates the log directory, rotates an oversized log and installs the uncaught exception handler. */
    public static void start() {
        synchronized (LOCK) {
            if (started) {
                return;
            }
            started = true;
            try {
                Files.createDirectories(LOG_DIR);
                rotate(LOG_FILE);
            } catch (IOException ignored) {
                // diagnostics must never prevent the app from starting
            }
            Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
                    error("Uncaught exception in " + thread.getName(), error));
            log("RadioTrail " + Version.text() + " started");
            log("OS: " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                    + " (" + System.getProperty("os.arch") + ")");
            log("Java: " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")");
            log("Locale: " + Locale.getDefault().toLanguageTag());
        }
    }

    /** Appends a timestamped line to the local log once {@link #start()} has run. */
    public static void log(String message) {
        if (!started) {
            return;
        }
        write(TIME.format(LocalDateTime.now()) + "  " + message);
    }

    /** Appends a timestamped error with stack trace to the local log once {@link #start()} has run. */
    public static void error(String message, Throwable error) {
        if (!started) {
            return;
        }
        StringWriter trace = new StringWriter();
        error.printStackTrace(new PrintWriter(trace));
        write(TIME.format(LocalDateTime.now()) + "  ERROR " + message + System.lineSeparator() + trace);
    }

    /** Absolute path of the log file, for the UI and issue reports. */
    public static Path logFile() {
        return LOG_FILE;
    }

    /** Text for "Copy diagnostics": version, environment, memory and the end of the log. */
    public static String report() {
        StringBuilder report = new StringBuilder();
        report.append("RadioTrail ").append(Version.label()).append(System.lineSeparator());
        report.append("OS: ").append(System.getProperty("os.name")).append(' ')
                .append(System.getProperty("os.version")).append(" (")
                .append(System.getProperty("os.arch")).append(')').append(System.lineSeparator());
        report.append("Java: ").append(System.getProperty("java.version")).append(" (")
                .append(System.getProperty("java.vendor")).append(')').append(System.lineSeparator());
        report.append("Locale: ").append(Locale.getDefault().toLanguageTag()).append(System.lineSeparator());
        Runtime runtime = Runtime.getRuntime();
        report.append("Memory: ").append((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024))
                .append(" MB used of ").append(runtime.maxMemory() / (1024 * 1024)).append(" MB")
                .append(System.lineSeparator());
        report.append("Log: ").append(LOG_FILE).append(System.lineSeparator());
        report.append("--- log ---").append(System.lineSeparator());
        report.append(tail(LOG_FILE, REPORT_LINES));
        return report.toString();
    }

    static String tail(Path logFile, int maxLines) {
        try {
            if (!Files.isRegularFile(logFile)) {
                return "(no log entries yet)";
            }
            List<String> lines = Files.readAllLines(logFile, StandardCharsets.UTF_8);
            int from = Math.max(0, lines.size() - maxLines);
            return String.join(System.lineSeparator(), lines.subList(from, lines.size()));
        } catch (IOException e) {
            return "(log not readable: " + e.getMessage() + ")";
        }
    }

    private static void write(String text) {
        synchronized (LOCK) {
            try {
                rotate(LOG_FILE);
            } catch (IOException ignored) {
                // e.g. open in another program: keep writing to the current file
            }
            try {
                Files.createDirectories(LOG_DIR);
                Files.writeString(LOG_FILE, text + System.lineSeparator(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
                // diagnostics must never break the app
            }
        }
    }

    /** Above 2 MB the log becomes {@code radiotrail.1.log}, replacing the older one. */
    static void rotate(Path logFile) throws IOException {
        if (Files.isRegularFile(logFile) && Files.size(logFile) > MAX_LOG_BYTES) {
            Files.move(logFile, logFile.resolveSibling("radiotrail.1.log"), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path logDirectory() {
        String override = System.getProperty("radiotrail.diagnostics.dir");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            return Path.of(localAppData, "RadioTrail", "logs");
        }
        return Path.of(System.getProperty("user.home"), ".radiotrail", "logs");
    }
}
