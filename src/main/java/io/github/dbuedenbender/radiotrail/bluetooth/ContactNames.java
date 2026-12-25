package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Names and follow marks the user has given, by lasting identifier; kept across program starts in a properties file.
 * Several running instances can share the file: only the own changes are written into its current state.
 * Not thread-safe: belongs to the {@link ContactTracker}.
 */
final class ContactNames {

    private static final String NAME = "name.";
    private static final String WATCH = "watch.";

    /** null = keep in memory only. */
    private final Path file;
    private Properties values = new Properties();
    /** Changes not yet on disk; the value null removes the entry. */
    private final Map<String, String> unsaved = new HashMap<>();
    private boolean failing;

    ContactNames(Path file) {
        this.file = file;
        if (file == null) {
            return;
        }
        try {
            values = load();
        } catch (IOException e) {
            Diagnostics.error("Bluetooth names not read", e);
        }
    }

    String name(String key) {
        return values.getProperty(NAME + key);
    }

    boolean watched(String key) {
        return values.containsKey(WATCH + key);
    }

    /** @param name null = remove the name */
    void put(String key, String name, boolean watched) {
        boolean changed = set(NAME + key, name) | set(WATCH + key, watched ? "true" : null);
        if (changed) {
            save();
        }
    }

    /** Tries again to write what could not be written before; call regularly. */
    void retry() {
        if (!unsaved.isEmpty()) {
            save();
        }
    }

    /** All changes are on disk. */
    boolean saved() {
        return unsaved.isEmpty();
    }

    private boolean set(String key, String value) {
        Object old = value == null ? values.remove(key) : values.setProperty(key, value);
        boolean changed = value == null ? old != null : !value.equals(old);
        if (changed && file != null) {
            unsaved.put(key, value);
        }
        return changed;
    }

    /** A damaged file is set aside, so that it neither gets lost nor prevents saving for good. */
    private Properties load() throws IOException {
        Properties loaded = new Properties();
        if (!Files.exists(file)) {
            return loaded;
        }
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            loaded.load(in);
            return loaded;
        } catch (CharacterCodingException | IllegalArgumentException e) {
            Diagnostics.error("Bluetooth names damaged, file set aside", e);
        }
        Files.move(file, Path.of(file + "." + System.currentTimeMillis() + ".damaged"));
        return new Properties();
    }

    private void save() {
        try {
            Path folder = file.toAbsolutePath().getParent();
            if (folder != null) {
                Files.createDirectories(folder);
            }
            try (FileChannel channel = FileChannel.open(Path.of(file + ".lock"), StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE); FileLock lock = channel.lock()) {
                write(lock);
            }
            failing = false;
        } catch (IOException | RuntimeException e) {
            if (!failing) {
                Diagnostics.error("Bluetooth names not saved", e);
            }
            failing = true;
        }
    }

    /** @param lock keeps other instances out; held by the caller */
    private void write(FileLock lock) throws IOException {
        if (!lock.isValid()) {
            throw new IOException("Lock lost");
        }
        Properties current = load();
        unsaved.forEach((key, value) -> {
            if (value == null) {
                current.remove(key);
            } else {
                current.setProperty(key, value);
            }
        });
        Path temp = Path.of(file + ".tmp");
        try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
            current.store(out, null);
        }
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        values = current;
        unsaved.clear();
    }
}
