package io.github.dbuedenbender.radiotrail.ui.widgets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExportDialogTest {

    @TempDir
    Path dir;

    @Test
    void writesTheTarget() throws IOException {
        Path target = dir.resolve("out.csv");
        ExportDialog.write(ExportDialog.Format.csv(file -> Files.writeString(file, "a;b")), target);
        assertEquals("a;b", Files.readString(target));
        assertEquals(List.of(target), files());
    }

    /** A failed export leaves no partial file behind and does not damage an older file of the same name. */
    @Test
    void failedExportKeepsTheOldFileAndLeavesNoPartialFile() throws IOException {
        Path target = dir.resolve("out.csv");
        Files.writeString(target, "old");
        ExportDialog.Format failing = ExportDialog.Format.csv(file -> {
            Files.writeString(file, "half");
            throw new IOException("disk full");
        });
        assertThrows(IOException.class, () -> ExportDialog.write(failing, target));
        assertEquals("old", Files.readString(target));
        assertEquals(List.of(target), files());
    }

    @Test
    void extensionIsAppendedWhenMissing() {
        ExportDialog.Format gpx = ExportDialog.Format.gpx(file -> { });
        assertEquals(new ExportDialog.Target(dir.resolve("track.gpx"), false), ExportDialog.target(dir.resolve("track"), gpx));
        assertEquals(new ExportDialog.Target(dir.resolve("Track.GPX"), false), ExportDialog.target(dir.resolve("Track.GPX"), gpx));
        assertEquals(new ExportDialog.Target(dir.resolve("track.csv.gpx"), false),
                ExportDialog.target(dir.resolve("track.csv"), gpx));
    }

    /** The save dialog only asked about "track"; replacing "track.gpx" needs its own confirmation. */
    @Test
    void appendedNameOfAnExistingFileNeedsConfirmation() throws IOException {
        ExportDialog.Format gpx = ExportDialog.Format.gpx(file -> { });
        Files.writeString(dir.resolve("track.gpx"), "older export");
        assertEquals(new ExportDialog.Target(dir.resolve("track.gpx"), true), ExportDialog.target(dir.resolve("track"), gpx));
        assertEquals(new ExportDialog.Target(dir.resolve("track.gpx"), false),
                ExportDialog.target(dir.resolve("track.gpx"), gpx), "typed in full: the dialog already asked");
    }

    @Test
    void suggestedNameEndsWithTheIsoDate() {
        assertEquals("wifi_2026-01-05_0903",
                ExportDialog.stampedName("wifi", LocalDateTime.of(2026, 1, 5, 9, 3, 7)));
    }

    /** The exception text names the temporary file, which means nothing to the user. */
    @Test
    void lockedTargetIsReportedByItsOwnName() throws IOException {
        Path target = Files.writeString(dir.resolve("out.csv"), "old");
        String part = dir.resolve(".radiotrail-export-1.part").toString();
        IOException locked = new AccessDeniedException(part, target.toString(), null);
        String message = ExportDialog.failure(locked, target);
        assertTrue(message.contains("out.csv"), message);
        assertFalse(message.contains(".part"), message);
        assertFalse(message.equals(ExportDialog.failure(locked, dir.resolve("new.csv")).replace("new.csv", "out.csv")),
                "a file that does not exist cannot be locked");
        assertTrue(ExportDialog.failure(new IOException("disk full"), target).contains("disk full"));
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList();
        }
    }
}
