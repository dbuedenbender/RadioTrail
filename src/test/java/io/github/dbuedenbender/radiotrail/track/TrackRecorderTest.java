package io.github.dbuedenbender.radiotrail.track;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.export.Csv;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.prefs.AbstractPreferences;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TrackRecorderTest {

    private static final Instant START = Instant.parse("2026-10-28T08:00:00Z");
    private static final String NAME = "radiotrail_2026-10-28_0800";

    private final Locale original = I18n.locale();
    private final MovableClock clock = new MovableClock();
    private final MemoryPreferences preferences = new MemoryPreferences();
    private final List<TrackRecorder> started = new ArrayList<>();

    @TempDir
    private Path temp;
    private Path folder;

    @BeforeEach
    void setUp() {
        I18n.use(Locale.ENGLISH);
        folder = temp.resolve("RadioTrail").resolve("recordings");
    }

    @AfterEach
    void tearDown() {
        started.forEach(TrackRecorder::stop);
        I18n.use(original);
    }

    @Test
    void isOffByDefaultAndWritesNothing() throws IOException {
        TrackRecorder recorder = started(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.waypoint(waypoint(2, "Gate"));
        recorder.stop();
        assertFalse(recorder.enabled());
        assertNull(recorder.file());
        assertNull(recorder.error());
        assertFalse(Files.exists(folder));
    }

    /** The language changes while recording; the importer must still understand every row. */
    @Test
    void recordingCanBeOpenedAgain() throws IOException {
        TrackRecorder recorder = started(new RecordingFile(folder));
        recorder.setEnabled(true);
        recorder.sample(sample(1));
        recorder.waypoint(waypoint(2, "Gate; north"));
        recorder.stop();
        I18n.use(Locale.GERMAN);
        TrackRecorder second = started(new RecordingFile(folder));
        second.setEnabled(true);
        second.sample(sample(3));
        second.stop();
        try (Stream<Path> files = Files.list(folder)) {
            List<Recording> recordings = new ArrayList<>();
            for (Path file : files.sorted().toList()) {
                recordings.add(TrackImport.read(file));
            }
            assertEquals(2, recordings.stream().mapToInt(r -> r.samples().size()).sum());
            assertEquals(List.of("Gate; north"),
                    recordings.stream().flatMap(r -> r.waypoints().stream()).map(Waypoint::note).toList());
        }
    }

    @Test
    void choiceIsRemembered() {
        recorder(new RecordingFile(folder)).setEnabled(true);
        assertTrue(recorder(new RecordingFile(folder)).enabled());
        recorder(new RecordingFile(folder)).setEnabled(false);
        assertFalse(recorder(new RecordingFile(folder)).enabled());
    }

    @Test
    void enabledWithoutEntriesCreatesNoFile() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.reset();
        recorder.stop();
        assertEquals(List.of(), files());
    }

    @Test
    void contentEqualsTheExport() throws IOException {
        List<Sample> samples = List.of(sample(1), sample(2), sample(4));
        List<Waypoint> waypoints = List.of(waypoint(3, "Gate; \"north\""), waypoint(5, ""));
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(samples.get(0));
        recorder.sample(samples.get(1));
        recorder.waypoint(waypoints.get(0));
        recorder.sample(samples.get(2));
        recorder.waypoint(waypoints.get(1));
        recorder.stop();

        Path export = temp.resolve("export.csv");
        TrackExport.writeCsv(export, new Recording("export", samples, waypoints));
        assertEquals(List.of(NAME + ".csv"), files());
        assertEquals(Files.readString(export), Files.readString(folder.resolve(NAME + ".csv")));
    }

    @Test
    void onlyEntriesWhileSwitchedOnAreWritten() throws IOException {
        TrackRecorder recorder = started(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.setEnabled(true);
        recorder.sample(sample(2));
        recorder.setEnabled(false);
        recorder.sample(sample(3));
        recorder.setEnabled(true);
        recorder.sample(sample(4));
        recorder.stop();
        assertEquals(List.of(NAME + ".csv", NAME + "_2.csv"), files());
        assertRows(NAME + ".csv", 2);
        assertRows(NAME + "_2.csv", 4);
    }

    @Test
    void switchingOffClosesAndKeepsTheFile() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        await(() -> recorder.file() != null);
        recorder.setEnabled(false);
        await(() -> recorder.file() == null);
        assertRows(NAME + ".csv", 1);
    }

    @Test
    void resetStartsANewFileWithTheNextEntry() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.sample(sample(2));
        recorder.reset();
        recorder.reset();
        recorder.sample(sample(3));
        recorder.stop();
        assertEquals(List.of(NAME + ".csv", NAME + "_2.csv"), files());
        assertRows(NAME + ".csv", 1, 2);
        assertRows(NAME + "_2.csv", 3);
    }

    @Test
    void existingRecordingsAreNeverOverwritten() throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(NAME + ".csv"), "old");
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.stop();
        assertEquals("old", Files.readString(folder.resolve(NAME + ".csv")));
        assertRows(NAME + "_2.csv", 1);
    }

    @Test
    void languageCanChangeWhileRecording() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.waypoint(waypoint(1, ""));
        await(() -> recorder.file() != null);
        String header = lines(NAME + ".csv").get(0);
        I18n.use(Locale.GERMAN);
        recorder.waypoint(waypoint(2, ""));
        recorder.stop();

        List<String> lines = lines(NAME + ".csv");
        assertEquals(3, lines.size());
        assertEquals(header, lines.get(0));
        assertTrue(lines.get(1).endsWith("Waypoint"), lines.get(1));
        assertTrue(lines.get(2).endsWith("Wegpunkt"), lines.get(2));
    }

    @Test
    void entriesBeforeStartWaitAndEntriesAfterStopAreIgnored() throws IOException {
        TrackRecorder recorder = recorder(new RecordingFile(folder));
        recorder.setEnabled(true);
        recorder.sample(sample(1));
        assertFalse(Files.exists(folder));
        recorder.start();
        recorder.start();
        recorder.stop();
        recorder.sample(sample(2));
        recorder.reset();
        recorder.stop();
        assertEquals(List.of(NAME + ".csv"), files());
        assertRows(NAME + ".csv", 1);
    }

    @Test
    void restartBeginsANewFile() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.stop();
        assertNull(recorder.file());
        recorder.start();
        recorder.sample(sample(2));
        recorder.stop();
        assertRows(NAME + ".csv", 1);
        assertRows(NAME + "_2.csv", 2);
    }

    @Test
    void afterACrashTheRowsAreReadable() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.sample(sample(2));
        // No stop(): read what another process would find if this one died now
        Path file = folder.resolve(NAME + ".csv");
        await(() -> Files.exists(file) && lines(NAME + ".csv").size() == 3);
        assertRows(NAME + ".csv", 1, 2);
        await(() -> file.equals(recorder.file()));
    }

    @Test
    void unwritableFolderIsReportedAndRetried() throws IOException {
        Files.createDirectories(folder.getParent());
        Files.writeString(folder, "a file blocks the folder");
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        await(() -> recorder.error() != null);
        assertNull(recorder.file());
        assertTrue(I18n.t(recorder.error()).contains(folder.toString()), I18n.t(recorder.error()));
        recorder.sample(sample(2));

        Files.delete(folder);
        await(() -> recorder.error() == null);
        recorder.stop();
        assertRows(NAME + ".csv", 1, 2);
    }

    @Test
    void fullDiskLeavesOnlyCompleteRows() throws IOException {
        FailingFile target = new FailingFile(folder);
        TrackRecorder recorder = recording(target);
        recorder.sample(sample(1));
        await(() -> recorder.file() != null);
        target.full = true;
        recorder.sample(sample(2));
        await(() -> recorder.error() != null);
        assertTrue(I18n.t(recorder.error()).contains("disk full"));
        recorder.stop();
        assertRows(NAME + ".csv", 1);

        target.full = false;
        recorder.start();
        await(() -> recorder.error() == null);
        recorder.stop();
        assertEquals(List.of(NAME + ".csv"), files());
        assertRows(NAME + ".csv", 1, 2);
    }

    @Test
    void failedFirstWriteLeavesNoFile() throws IOException {
        FailingFile target = new FailingFile(folder);
        target.full = true;
        TrackRecorder recorder = recording(target);
        recorder.sample(sample(1));
        await(() -> recorder.error() != null);
        recorder.stop();
        assertEquals(List.of(), files());
    }

    @Test
    void entriesFromAnOutageKeepTheirRecording() throws IOException {
        FailingFile target = new FailingFile(folder);
        target.full = true;
        TrackRecorder recorder = recording(target);
        recorder.sample(sample(1));
        await(() -> recorder.error() != null);
        recorder.reset();
        recorder.sample(sample(2));
        recorder.setEnabled(false);
        recorder.sample(sample(3));
        assertNotNull(recorder.error());
        target.full = false;
        await(() -> recorder.error() == null);
        recorder.stop();
        assertEquals(List.of(NAME + ".csv", NAME + "_2.csv"), files());
        assertRows(NAME + ".csv", 1);
        assertRows(NAME + "_2.csv", 2);
    }

    @Test
    void hangingDiskNeitherBlocksCallersNorFillsTheMemory() throws Exception {
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TrackRecorder recorder = recording(new RecordingFile(folder) {
            @Override
            void write(FileChannel target, ByteBuffer bytes, long position) throws IOException {
                writing.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                super.write(target, bytes, position);
            }
        });
        recorder.sample(sample(0));
        assertTrue(writing.await(10, TimeUnit.SECONDS));
        for (int i = 1; i <= TrackRecorder.MAX_WAITING; i++) {
            recorder.sample(sample(i));
        }
        assertNull(recorder.error());
        recorder.sample(sample(1));
        recorder.sample(sample(1));
        assertEquals("Entries not recorded: 2", I18n.t(recorder.error()));
        assertNull(recorder.gap(), "the outage is not over yet");

        release.countDown();
        await(() -> recorder.error() == null);
        assertEquals("Entries missing from the recording after a write error: 2", I18n.t(recorder.gap()));
        await(() -> lines(NAME + ".csv").size() == TrackRecorder.MAX_WAITING + 2);
        recorder.sample(sample(1));
        recorder.setEnabled(false);
        await(() -> recorder.file() == null);
        assertNotNull(recorder.gap(), "stays until the next file");
        assertEquals(TrackRecorder.MAX_WAITING + 3, lines(NAME + ".csv").size());

        recorder.setEnabled(true);
        recorder.sample(sample(1));
        await(() -> recorder.file() != null);
        assertNull(recorder.gap());
    }

    /** The first entry after a long outage starts a new file, which must not hide the gap in front of it. */
    @Test
    void gapStaysVisibleInTheFileAfterALongOutage() throws IOException {
        FailingFile target = new FailingFile(folder);
        target.full = true;
        TrackRecorder recorder = recording(target);
        for (int i = 0; i < TrackRecorder.MAX_WAITING + 1000; i++) {
            recorder.sample(sample(i));
        }
        await(() -> recorder.error() != null);
        clock.now = START.plus(Duration.ofHours(60));
        recorder.sample(sample(2));
        target.full = false;
        await(() -> recorder.error() == null);
        Text gap = recorder.gap();
        assertNotNull(gap);
        int written = TrackRecorder.MAX_WAITING + 1001 - (int) gap.args().getFirst();
        await(() -> lines(NAME + ".csv").size() == written + 1);

        recorder.sample(sample(3));
        await(() -> recorder.file() != null
                && recorder.file().getFileName().toString().equals("radiotrail_2026-10-30_2000.csv"));
        assertEquals(gap, recorder.gap());
        recorder.reset();
        recorder.sample(sample(4));
        await(() -> recorder.gap() == null);
        assertEquals(3, files().size());
    }

    @Test
    void newFileStartsAfterADay() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        // Longer ago than a position counts as current, so that no regular entry follows
        clock.now = START.plus(TrackRecorder.MAX_DURATION).minusSeconds(61);
        recorder.sample(sample(2));
        clock.now = START.plus(TrackRecorder.MAX_DURATION);
        recorder.sample(sample(3));
        recorder.sample(sample(4));
        recorder.stop();
        assertEquals(2, files().size());
        assertRows(NAME + ".csv", 1, 2);
        assertRows("radiotrail_2026-10-29_0800.csv", 3, 4);
    }

    @Test
    void newFileStartsBeforeTheLimitOfTheImport() throws IOException {
        assertTrue(TrackRecorder.MAX_ROWS < TrackImport.MAX_POINTS);
        TrackRecorder recorder = started(new TrackRecorder(new RecordingFile(folder), preferences, clock, 5, 2));
        recorder.setEnabled(true);
        recorder.sample(sample(1));
        recorder.reset();
        for (int i = 2; i <= 6; i++) {
            recorder.sample(sample(i));
        }
        recorder.stop();
        assertRows(NAME + ".csv", 1);
        assertRows(NAME + "_2.csv", 2, 3);
        assertRows(NAME + "_3.csv", 4, 5);
        assertRows(NAME + "_4.csv", 6);
    }

    @Test
    void unchangedValuesAreWrittenOnce() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        recorder.sample(sample(1).at(START.plusSeconds(2)));
        recorder.sample(sample(3));
        recorder.waypoint(waypoint(4, "Gate"));
        recorder.sample(sample(3).at(START.plusSeconds(5)));
        recorder.sample(sample(1).at(START.plusSeconds(6)));
        recorder.stop();
        assertRows(NAME + ".csv", 1, 3, 4, 6);
    }

    @Test
    void everySingleValueCountsAsChange() throws IOException {
        Sample s = sample(1);
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(s);
        recorder.sample(new Sample(s.receivedAt(), s.fix(), s.distanceMeters(), s.speedKmh(), 4, -60));
        recorder.sample(new Sample(s.receivedAt(), s.fix(), s.distanceMeters(), s.speedKmh(), 4, -61));
        recorder.sample(new Sample(s.receivedAt(), s.fix(), s.distanceMeters(), 6, 4, -61));
        recorder.stop();
        assertRows(NAME + ".csv", 1, 1, 1, 1);
    }

    @Test
    void unchangedValuesAreWrittenEveryTenMinutesOfTheClock() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        for (int second = 7 * 60; second <= 21 * 60; second += 11) {
            clock.now = START.plusSeconds(second).plusMillis(345);
            recorder.sample(sample(1).at(clock.now));
        }
        recorder.stop();
        List<String> lines = lines(NAME.replace("0800", "0807") + ".csv");
        assertEquals(List.of("2026-10-28T08:07:00.345Z", "2026-10-28T08:10:00.000Z", "2026-10-28T08:20:00.000Z"),
                lines.stream().skip(1).map(line -> line.split(Csv.SEP)[0]).toList());
        assertEquals(1, lines.stream().skip(1).map(line -> line.split(Csv.SEP, 3)[2]).distinct().count());
    }

    /** Between two positions, so the entry has to come from the clock. */
    @Test
    void regularEntryDoesNotWaitForTheNextSample() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        clock.now = START.plusSeconds(590);
        recorder.sample(sample(590));
        await(() -> recorder.file() != null);
        clock.now = START.plusSeconds(601);
        String name = NAME.replace("0800", "0809") + ".csv";
        await(() -> lines(name).size() == 3);
        recorder.stop();
        assertRows(name, 590, 600);
    }

    @Test
    void lostPositionIsNotRepeated() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        clock.now = START.plusSeconds(500);
        recorder.sample(sample(500));
        clock.now = START.plusSeconds(605);
        recorder.waypoint(waypoint(605, "Gate"));
        recorder.sample(sample(500).at(clock.now));
        recorder.stop();
        assertRows(NAME.replace("0800", "0808") + ".csv", 500, 605);
    }

    @Test
    void recordingForThisRunIsOnFromTheStart() throws IOException {
        TrackRecorder recorder = started(TrackRecorder.forThisRun(folder));
        assertTrue(recorder.enabled());
        assertEquals(folder, recorder.folder());
        recorder.sample(sample(1));
        recorder.setEnabled(false);
        recorder.sample(sample(2));
        recorder.stop();
        assertEquals(1, files().size());
        assertRows(files().getFirst(), 1);
    }

    @Test
    void deletedFileIsReplaced() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        await(() -> recorder.file() != null);
        Files.delete(recorder.file());
        recorder.sample(sample(2));
        recorder.stop();
        assertRows(NAME + ".csv", 2);
    }

    @Test
    void fileChangedBySomeoneElseIsLeftAlone() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        recorder.sample(sample(1));
        await(() -> recorder.file() != null);
        Files.writeString(recorder.file(), "edited");
        recorder.sample(sample(2));
        recorder.stop();
        assertEquals("edited", Files.readString(folder.resolve(NAME + ".csv")));
        assertRows(NAME + "_2.csv", 2);
    }

    @Test
    void brokenEntryDoesNotBlockTheOthers() throws IOException {
        TrackRecorder recorder = recording(new RecordingFile(folder));
        assertDoesNotThrow(() -> recorder.sample(null));
        recorder.sample(sample(2));
        recorder.stop();
        assertRows(NAME + ".csv", 2);
    }

    @Test
    void listenersHearAboutEveryChange() {
        TrackRecorder recorder = started(new RecordingFile(folder));
        AtomicInteger calls = new AtomicInteger();
        recorder.addListener(() -> {
            throw new IllegalStateException("faulty listener");
        });
        recorder.addListener(calls::incrementAndGet);
        recorder.setEnabled(true);
        recorder.setEnabled(true);
        assertEquals(1, calls.get());
        recorder.sample(sample(1));
        await(() -> calls.get() == 2);
        assertNotNull(recorder.file());
        recorder.stop();
        assertEquals(3, calls.get());
        assertNull(recorder.file());
    }

    private TrackRecorder recorder(RecordingFile target) {
        return new TrackRecorder(target, preferences, clock, 5, TrackRecorder.MAX_ROWS);
    }

    private TrackRecorder started(RecordingFile target) {
        return started(recorder(target));
    }

    private TrackRecorder started(TrackRecorder recorder) {
        started.add(recorder);
        recorder.start();
        return recorder;
    }

    private TrackRecorder recording(RecordingFile target) {
        TrackRecorder recorder = started(target);
        recorder.setEnabled(true);
        return recorder;
    }

    private static Sample sample(int second) {
        Instant time = START.plusSeconds(second);
        return new Sample(time, TestFixes.satellite(50.0 + second / 1000.0, 8.0, time), second * 10, 5.4, 3, -60);
    }

    private static Waypoint waypoint(int second, String note) {
        return new Waypoint(START.plusSeconds(second), 50.0, 8.0, 4, note);
    }

    private List<String> files() throws IOException {
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(f -> f.getFileName().toString()).sorted().toList();
        }
    }

    private List<String> lines(String name) throws IOException {
        return Files.readAllLines(folder.resolve(name));
    }

    /** Column titles followed by exactly one row for each of the seconds, every line complete. */
    private void assertRows(String name, int... seconds) throws IOException {
        assertTrue(Files.readString(folder.resolve(name)).endsWith("\r\n"));
        List<String> lines = lines(name);
        assertTrue(lines.get(0).startsWith("\uFEFFTime UTC"), lines.get(0));
        assertEquals(seconds.length + 1, lines.size());
        for (int i = 0; i < seconds.length; i++) {
            assertTrue(lines.get(i + 1).startsWith(TrackExport.utcTime(START.plusSeconds(seconds[i])) + Csv.SEP),
                    lines.get(i + 1));
        }
    }

    private interface Condition {
        boolean met() throws IOException;
    }

    private static void await(Condition condition) {
        BooleanSupplier met = () -> {
            try {
                return condition.met();
            } catch (IOException e) {
                return false;
            }
        };
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!met.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "condition not met in time");
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Writes only half of the data while {@link #full} is set, like a disk that runs out of space. */
    private static final class FailingFile extends RecordingFile {

        private volatile boolean full;

        FailingFile(Path folder) {
            super(folder);
        }

        @Override
        void write(FileChannel target, ByteBuffer bytes, long position) throws IOException {
            if (full) {
                target.write(bytes.limit(bytes.limit() / 2), position);
                throw new IOException("disk full");
            }
            super.write(target, bytes, position);
        }
    }

    private static final class MovableClock extends Clock {

        private volatile Instant now = START;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** Keeps the tests away from the settings of the user. */
    private static final class MemoryPreferences extends AbstractPreferences {

        private final Map<String, String> values = new HashMap<>();

        MemoryPreferences() {
            super(null, "");
        }

        @Override
        protected void putSpi(String key, String value) {
            values.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return values.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            values.remove(key);
        }

        @Override
        protected void removeNodeSpi() {
        }

        @Override
        protected String[] keysSpi() {
            return values.keySet().toArray(String[]::new);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return new String[0];
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            throw new UnsupportedOperationException();
        }

        @Override
        protected void syncSpi() {
        }

        @Override
        protected void flushSpi() {
        }
    }
}
