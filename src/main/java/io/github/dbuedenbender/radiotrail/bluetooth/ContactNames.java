package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Names and follow marks the user has given, by lasting identifier; kept across program starts in a properties file.
 * Not thread-safe: belongs to the {@link ContactTracker}.
 */
final class ContactNames {

    private static final String NAME = "name.";
    private static final String WATCH = "watch.";

    /** null = keep in memory only. */
    private final Path file;
    private final Properties values = new Properties();
    /** The file exists but could not be read: do not overwrite the names in it. */
    private boolean unreadable;

    ContactNames(Path file) {
        this.file = file;
        if (file == null || !Files.exists(file)) {
            return;
        }
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            values.load(in);
        } catch (IOException | IllegalArgumentException e) {
            unreadable = true;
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

    private boolean set(String key, String value) {
        Object old = value == null ? values.remove(key) : values.setProperty(key, value);
        return value == null ? old != null : !value.equals(old);
    }

    private void save() {
        if (file == null || unreadable) {
            return;
        }
        try {
            Path folder = file.toAbsolutePath().getParent();
            if (folder != null) {
                Files.createDirectories(folder);
            }
            Path temp = Path.of(file + ".tmp");
            try (Writer out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                values.store(out, null);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Diagnostics.error("Bluetooth names not saved", e);
        }
    }
}
