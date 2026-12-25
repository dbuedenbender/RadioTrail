package io.github.dbuedenbender.radiotrail.bluetooth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent.Type;
import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ContactLogTest {

    private static ContactEvent event(long sequence, Type type) {
        Instant time = Instant.parse("2026-01-01T10:00:00Z");
        BleDevice device = new BleDevice("00:1A:7D:DA:71:13", 1, false, Text.literal("-"), "=evil", null, false, null, -60,
                null, 1, true, null, Map.of(), 1, time, time);
        return new ContactEvent(sequence, time, type, false, 7, "Mine", ContactIdentity.ADDRESS, "address:1", device,
                50.5, Double.NaN, null);
    }

    @Test
    void writesOnlyWhileSwitchedOn(@TempDir Path folder) throws Exception {
        ContactLog log = new ContactLog(folder, null);
        log.add(List.of(event(1, Type.APPEARED)));
        assertNull(log.status().file());

        log.setEnabled(true);
        log.add(List.of(event(2, Type.LOST), event(3, Type.SIGNAL)));
        List<String> lines = Files.readAllLines(log.status().file());
        assertEquals(3, lines.size(), "header and two rows");
        assertEquals(lines.get(0).split(Csv.SEP, -1).length, lines.get(1).split(Csv.SEP, -1).length);
        assertTrue(lines.get(1).contains(Csv.SEP + "#7" + Csv.SEP + "Mine" + Csv.SEP + "'=evil"));
        assertEquals(2, log.events().size(), "readings are not listed");

        log.setEnabled(false);
        log.add(List.of(event(4, Type.LOST)));
        assertEquals(1, Files.list(folder).count());
        assertEquals(3, log.events().size());
    }

    @Test
    void rowsAreWrittenLaterAfterAnError(@TempDir Path folder) throws Exception {
        Path blocked = folder.resolve("log");
        Files.writeString(blocked, "a file instead of the folder");
        ContactLog log = new ContactLog(blocked, null);
        log.setEnabled(true);
        log.add(List.of(event(1, Type.APPEARED)));
        assertNotNull(log.status().error());

        Files.delete(blocked);
        log.add(List.of(event(2, Type.LOST)));
        assertNull(log.status().error());
        assertEquals(3, Files.readAllLines(log.status().file()).size());
    }

    @Test
    void withoutFolderNothingCanBeSwitchedOn() {
        ContactLog log = new ContactLog(null, null);
        log.setEnabled(true);
        assertEquals(false, log.enabled());
    }

    @Test
    void deletedFileOrFolderIsCreatedAgainWithHeader(@TempDir Path folder) throws Exception {
        Path logs = folder.resolve("bluetooth");
        ContactLog log = new ContactLog(logs, null);
        log.setEnabled(true);
        log.add(List.of(event(1, Type.APPEARED)));
        Files.delete(log.status().file());
        log.add(List.of(event(2, Type.LOST)));
        assertEquals(2, Files.readAllLines(log.status().file()).size());

        Files.delete(log.status().file());
        Files.delete(logs);
        log.add(List.of(event(3, Type.LOST)));
        assertNull(log.status().error());
        assertEquals(2, Files.readAllLines(log.status().file()).size());
    }

    @Test
    void waitingRowsAreStillWrittenAfterSwitchingOff(@TempDir Path folder) throws Exception {
        Path blocked = folder.resolve("log");
        Files.writeString(blocked, "a file instead of the folder");
        ContactLog log = new ContactLog(blocked, null);
        log.setEnabled(true);
        log.add(List.of(event(1, Type.APPEARED)));
        log.setEnabled(false);
        assertNotNull(log.status().error());

        Files.delete(blocked);
        log.flush();
        assertNull(log.status().error());
        assertNull(log.status().file(), "closed");
        try (var files = Files.list(blocked)) {
            assertEquals(2, Files.readAllLines(files.findFirst().orElseThrow()).size());
        }
    }
}
