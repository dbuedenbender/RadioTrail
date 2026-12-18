package io.github.dbuedenbender.radiotrail.admin;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.sightings.Sighting;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.Sample;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminTest {

    @TempDir
    Path dir;

    @Test
    void argumentsAreQuotedForWindows() {
        assertEquals("--view=satellites \"C:\\Program Files\\x\" \"a\\\"b\" \"\"",
                Elevation.joinArguments(List.of("--view=satellites", "C:\\Program Files\\x", "a\"b", "")));
        assertEquals("\"C:\\temp dir\\\\\"", Elevation.joinArguments(List.of("C:\\temp dir\\")));
    }

    @Test
    void relaunchCommandKeepsAppArguments() {
        List<String> command = Elevation.relaunchCommand(List.of("--view=satellites"));
        assertEquals("--view=satellites", command.get(command.size() - 1));
        assertTrue(command.get(0).toLowerCase().endsWith(".exe"), command.get(0));
    }

    @Test
    void sessionRoundTrip() throws Exception {
        Instant t = Instant.parse("2026-11-09T10:00:00Z");
        Sample sample = new Sample(t, TestFixes.satellite(50.88, 7.87, t), 12.5, 3.6, 17, -61);
        Sighting ble = new Sighting("C4:75:A5:EA:60:88", Text.literal("Tag"), Text.literal("Apple Find My"), true, -52, 50.88, 7.87, 30, t, t, t);
        Sighting cell = new Sighting("LTE/26201/4711/123", Text.literal("LTE B20"), Text.literal("LTE"), true, -95, 50.88, 7.87, 30, t, t, t);
        SessionStore.Session original = new SessionStore.Session(new ArrayList<>(List.of(sample)),
                new ArrayList<>(List.of(ble)), new ArrayList<>(List.of(cell)));
        Path file = dir.resolve("s.bin");
        SessionStore.write(original, file);
        SessionStore.Session read = SessionStore.read(file);
        assertEquals(1, read.samples().size());
        assertEquals(50.88, read.samples().get(0).fix().latitude());
        assertEquals(t, read.samples().get(0).receivedAt());
        assertEquals(ble, read.bleSightings().get(0));
        assertEquals(cell, read.cellSightings().get(0));
    }

    /** Old Java-serialized files and other data are not parsed as a session. */
    @Test
    void foreignDataIsRejected() throws IOException {
        Path file = dir.resolve("evil.bin");
        try (ObjectOutputStream oos = new ObjectOutputStream(Files.newOutputStream(file))) {
            oos.writeObject(new java.util.HashMap<>(java.util.Map.of("a", "b")));
        }
        assertThrows(IOException.class, () -> SessionStore.read(file));
    }

    @Test
    void unsupportedFormatVersionIsRejected() throws IOException {
        Path file = dir.resolve("future.bin");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        var out = new java.io.DataOutputStream(bytes);
        out.writeInt(0x52545353);
        out.writeInt(SessionStore.FORMAT_VERSION + 1);
        Files.write(file, bytes.toByteArray());
        assertThrows(IOException.class, () -> SessionStore.read(file));
    }

    @Test
    void hugeArraysAreRejected() throws IOException {
        Path file = dir.resolve("big.bin");
        SessionStore.write(new SessionStore.Session(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()), file);
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer.wrap(bytes).putInt(8, SessionStore.MAX_ARRAY_LENGTH + 1);
        Files.write(file, bytes);
        assertThrows(IOException.class, () -> SessionStore.read(file));
    }

    @Test
    void unreadableBackupIsDeletedAnyway() throws IOException {
        Path file = dir.resolve("broken.bin");
        Files.writeString(file, "kaputt");
        SessionStore store = new SessionStore(null, null, null);
        assertThrows(IOException.class, () -> store.restore(file, SessionStore.sha256(file)));
        assertTrue(Files.notExists(file));
    }

    /** A backup swapped while the UAC prompt is open is not read by the elevated instance. */
    @Test
    void modifiedBackupIsRejected() throws IOException {
        Path file = dir.resolve("swapped.bin");
        SessionStore.write(new SessionStore.Session(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()), file);
        String hash = SessionStore.sha256(file);
        Files.write(file, new byte[] {1}, java.nio.file.StandardOpenOption.APPEND);
        SessionStore store = new SessionStore(null, null, null);
        assertThrows(IOException.class, () -> store.restore(file, hash));
        assertTrue(Files.notExists(file));
    }
}
