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

    private List<Path> files() throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            return list.toList();
        }
    }
}
