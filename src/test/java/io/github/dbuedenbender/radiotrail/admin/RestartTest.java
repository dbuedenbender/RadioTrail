package io.github.dbuedenbender.radiotrail.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import io.github.dbuedenbender.radiotrail.track.GeoPositionService;
import io.github.dbuedenbender.radiotrail.track.Sample;
import io.github.dbuedenbender.radiotrail.track.Waypoint;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Restart with admin rights: the arguments and the measurement data reach the new instance. */
class RestartTest {

    private static final Instant T = Instant.parse("2026-12-16T10:00:00Z");

    private record Services(GeoPositionService position, BluetoothService bluetooth, CellularService cellular,
            SessionStore store) {
    }

    /** Services that are never started: only their data is saved and restored. */
    private static Services services() {
        GeoPositionService position = new GeoPositionService(() -> {
            throw new IllegalStateException("not started in this test");
        }, 1000);
        BluetoothService bluetooth = new BluetoothService(listener -> {
            throw new IllegalStateException("not started in this test");
        }, (address, random) -> null, () -> null);
        CellularService cellular = new CellularService(() -> {
            throw new IllegalStateException("not started in this test");
        }, () -> null);
        return new Services(position, bluetooth, cellular, new SessionStore(position, bluetooth, cellular));
    }

    @Test
    void argumentsSurviveTheWindowsCommandLine() {
        Path backup = Path.of("C:\\Users\\Max Muster\\AppData\\Local\\Temp\\radiotrail-session-1.bin");
        RestartArguments sent = new RestartArguments("satellites", backup, "ab12",
                Path.of("Max Muster", "recordings").toAbsolutePath(),
                Path.of("Max Muster", "bluetooth").toAbsolutePath(), true);
        List<String> command = Elevation.relaunchCommand(sent.toList());
        assertEquals(sent.toList(), command.subList(command.size() - 6, command.size()));
        assertEquals(sent, RestartArguments.parse(command));
    }

    @Test
    void withoutArgumentsNothingIsRestored() {
        RestartArguments none = RestartArguments.parse(List.of("--unknown", "x"));
        assertNull(none.view());
        assertNull(none.restoreFile());
        assertNull(none.recordings());
        assertEquals(List.of(), none.toList());
    }

    @Test
    void invalidRecordingFolderIsIgnored() {
        for (String folder : List.of("", "recordings", "../recordings", "C:\\a\u0000b")) {
            assertNull(RestartArguments.parse(List.of("--recordings=" + folder)).recordings(), folder);
        }
    }

    @Test
    void measurementDataReachesTheNewInstance() throws IOException {
        Services before = services();
        Fix fix = TestFixes.satellite(50.10, 8.20, T);
        before.position().restore(List.of(new Sample(T, fix, 0, 0, 12, -55),
                new Sample(T.plusSeconds(1), TestFixes.satellite(50.1001, 8.20, T.plusSeconds(1)), 11, 0, 12, -56)),
                List.of(new Waypoint(T, 50.0, 8.0, 4, "Start"), new Waypoint(T.plusSeconds(1), 50.1, 8.1, 6, "")));
        before.bluetooth().sightings().record("AA:BB", Text.literal("Tag"), null, true, -60, fix, T);
        before.cellular().sightings().record("LTE/1", Text.literal("Cell"), null, true, -90, fix, T);
        Path backup = before.store().save();
        RestartArguments arguments = RestartArguments.parse(
                new RestartArguments("satellites", backup, SessionStore.sha256(backup), null, null, false).toList());

        Services after = services();
        assertEquals(2, after.store().restore(arguments.restoreFile(), arguments.restoreSha256()));
        assertEquals(describe(before.position().history()), describe(after.position().history()));
        assertEquals(2, after.position().waypoints().size());
        assertEquals(before.position().waypoints(), after.position().waypoints());
        assertEquals(before.bluetooth().sightings().all(), after.bluetooth().sightings().all());
        assertEquals(before.cellular().sightings().all(), after.cellular().sightings().all());
        assertFalse(Files.exists(backup), "the backup contains positions and must not stay in the temp folder");
    }

    /** Fix has no equals: compare the saved values. */
    private static List<String> describe(List<Sample> samples) {
        return samples.stream().map(s -> s.receivedAt() + " " + s.fix().latitude() + " " + s.fix().longitude() + " "
                + s.distanceMeters() + " " + s.wifiRssi()).toList();
    }

    @Test
    void backupWithoutChecksumIsRejectedAndDeleted() throws IOException {
        Path backup = services().store().save();
        assertThrows(IOException.class, () -> services().store().restore(backup, null));
        assertFalse(Files.exists(backup));
    }
}
