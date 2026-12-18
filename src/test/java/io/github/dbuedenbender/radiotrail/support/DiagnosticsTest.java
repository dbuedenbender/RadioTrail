package io.github.dbuedenbender.radiotrail.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DiagnosticsTest {

    @TempDir
    Path dir;

    @Test
    void oversizedLogIsMovedAsideReplacingTheOlderOne() throws IOException {
        Path log = dir.resolve("radiotrail.log");
        Path older = dir.resolve("radiotrail.1.log");
        Files.writeString(older, "very old");
        Files.write(log, new byte[(int) Diagnostics.MAX_LOG_BYTES + 1]);
        Diagnostics.rotate(log);
        assertFalse(Files.exists(log));
        assertEquals(Diagnostics.MAX_LOG_BYTES + 1, Files.size(older));
    }

    @Test
    void smallOrMissingLogStays() throws IOException {
        Path log = dir.resolve("radiotrail.log");
        Diagnostics.rotate(log);
        Files.writeString(log, "line");
        Diagnostics.rotate(log);
        assertEquals("line", Files.readString(log));
        assertFalse(Files.exists(dir.resolve("radiotrail.1.log")));
    }

    @Test
    void reportContainsTheLastLines() throws IOException {
        Path log = dir.resolve("radiotrail.log");
        Files.writeString(log, IntStream.rangeClosed(1, 5).mapToObj(i -> "line " + i)
                .collect(Collectors.joining(System.lineSeparator())));
        assertEquals(String.join(System.lineSeparator(), "line 4", "line 5"), Diagnostics.tail(log, 2));
        assertTrue(Diagnostics.tail(dir.resolve("missing.log"), 2).startsWith("("));
    }
}
