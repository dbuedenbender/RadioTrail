package io.github.dbuedenbender.radiotrail.ui.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.ui.present.RecordingState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecorderModelTest {

    @TempDir
    Path dir;

    @Test
    void explorerIsOnlyStartedFromTheWindowsFolder() throws IOException {
        assertNull(RecorderModel.explorer(null));
        assertNull(RecorderModel.explorer(dir.toString()), "missing");
        Path program = Files.createFile(dir.resolve("explorer.exe"));
        assertEquals(program, RecorderModel.explorer(dir.toString()));
    }

    /** An empty or relative folder would lead to the working directory again. */
    @Test
    void relativeWindowsFolderIsRejected() throws IOException {
        Path local = Files.createTempDirectory(Path.of("target"), "explorer");
        Path program = Files.createFile(local.resolve("explorer.exe"));
        try {
            assertFalse(local.isAbsolute());
            assertNull(RecorderModel.explorer(local.toString()));
            assertNull(RecorderModel.explorer(""));
        } finally {
            Files.delete(program);
            Files.delete(local);
        }
    }

    @Test
    void folderProblemIsOutdatedOnceTheRecorderWritesAgain() {
        assertTrue(RecorderModel.startedWriting(RecordingState.INTERRUPTED, RecordingState.RECORDING));
        assertTrue(RecorderModel.startedWriting(RecordingState.WAITING, RecordingState.RECORDING));
        assertFalse(RecorderModel.startedWriting(RecordingState.RECORDING, RecordingState.RECORDING));
        assertFalse(RecorderModel.startedWriting(RecordingState.RECORDING, RecordingState.INTERRUPTED));
    }
}
