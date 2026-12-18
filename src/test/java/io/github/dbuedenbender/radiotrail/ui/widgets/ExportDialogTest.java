package io.github.dbuedenbender.radiotrail.ui.widgets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

    private List<Path> files() throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList();
        }
    }
}
